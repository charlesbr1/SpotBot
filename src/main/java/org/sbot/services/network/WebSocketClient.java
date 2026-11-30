package org.sbot.services.network;

import io.netty.bootstrap.Bootstrap;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelOption;
import io.netty.channel.ChannelPromise;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.channel.socket.SocketChannel;
import io.netty.channel.socket.nio.NioSocketChannel;
import io.netty.handler.codec.http.DefaultHttpHeaders;
import io.netty.handler.codec.http.FullHttpResponse;
import io.netty.handler.codec.http.HttpClientCodec;
import io.netty.handler.codec.http.HttpObjectAggregator;
import io.netty.handler.codec.http.websocketx.CloseWebSocketFrame;
import io.netty.handler.codec.http.websocketx.PingWebSocketFrame;
import io.netty.handler.codec.http.websocketx.PongWebSocketFrame;
import io.netty.handler.codec.http.websocketx.TextWebSocketFrame;
import io.netty.handler.codec.http.websocketx.WebSocketClientHandshaker;
import io.netty.handler.codec.http.websocketx.WebSocketClientHandshakerFactory;
import io.netty.handler.codec.http.websocketx.WebSocketVersion;
import io.netty.handler.codec.http.websocketx.extensions.compression.WebSocketClientCompressionHandler;
import io.netty.handler.ssl.SslContextBuilder;
import io.netty.handler.timeout.ReadTimeoutHandler;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.net.ssl.SSLException;
import java.net.URI;
import java.time.Duration;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Consumer;

import static java.util.Objects.requireNonNull;
import static org.sbot.utils.ArgumentValidator.requireStrictlyPositive;

public final class WebSocketClient {
    private static final Logger LOGGER = LoggerFactory.getLogger(WebSocketClient.class);
    private static final int CONNECT_TIMEOUT_MS = 10_000;
    private static final int READ_TIMEOUT_SECONDS = 90;

    public record ChannelQueue(@NotNull Channel channel, @NotNull BlockingQueue<String> queue) {}

    private final EventLoopGroup eventLoopGroup;
    private final long nanosBetweenMessages;

    public WebSocketClient(@NotNull EventLoopGroup eventLoopGroup, int maxWSMessageSecond) {
        this.eventLoopGroup = requireNonNull(eventLoopGroup);
        this.nanosBetweenMessages = Duration.ofMillis(1100).toNanos() / requireStrictlyPositive(maxWSMessageSecond);
    }

    public ChannelQueue open(@NotNull String url, @NotNull Consumer<TextWebSocketFrame> messageHandler,
                             @NotNull Consumer<Channel> closeHandler) throws InterruptedException, SSLException {
        URI uri = URI.create(url);
        boolean ssl = "wss".equalsIgnoreCase(uri.getScheme());
        if ((!ssl && !"ws".equalsIgnoreCase(uri.getScheme())) || uri.getHost() == null) {
            throw new IllegalArgumentException("A WebSocket URL with a host is required");
        }

        String host = uri.getHost();
        int port = uri.getPort() == -1 ? (ssl ? 443 : 80) : uri.getPort();
        var sslContext = ssl ? SslContextBuilder.forClient().build() : null;
        var messages = new LinkedBlockingQueue<String>();
        var handler = new WebSocketClientHandler(messageHandler, WebSocketClientHandshakerFactory.newHandshaker(
                uri, WebSocketVersion.V13, null, true, new DefaultHttpHeaders()));

        Channel channel = null;
        boolean opened = false;
        try {
            var connection = new Bootstrap().group(eventLoopGroup)
                    .channel(NioSocketChannel.class)
                    .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, CONNECT_TIMEOUT_MS)
                    .handler(new ChannelInitializer<SocketChannel>() {
                        @Override
                        protected void initChannel(SocketChannel socket) {
                            var pipeline = socket.pipeline();
                            if (sslContext != null) {
                                var sslHandler = sslContext.newHandler(socket.alloc(), host, port);
                                var sslParameters = sslHandler.engine().getSSLParameters();
                                sslParameters.setEndpointIdentificationAlgorithm("HTTPS");
                                sslHandler.engine().setSSLParameters(sslParameters);
                                pipeline.addLast(sslHandler);
                            }
                            pipeline.addLast(new ReadTimeoutHandler(READ_TIMEOUT_SECONDS), new HttpClientCodec(),
                                    new HttpObjectAggregator(65536), WebSocketClientCompressionHandler.INSTANCE, handler);
                        }
                    }).connect(host, port);
            channel = connection.channel();
            connection.sync();
            if (!handler.handshake.await(CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                throw new IllegalStateException("WebSocket handshake timed out for " + host);
            }
            handler.handshake.sync();

            var result = new ChannelQueue(channel, messages);
            var sender = Thread.ofVirtual().name("WebSocket sender " + host).start(() -> sendMessages(result));
            channel.closeFuture().addListener(ignored -> {
                sender.interrupt();
                closeHandler.accept(result.channel());
            });
            opened = true;
            return result;
        } finally {
            if (!opened && channel != null) {
                channel.close();
            }
        }
    }

    public void send(@NotNull ChannelQueue channelQueue, @NotNull String message) {
        if (!channelQueue.channel().isActive()) {
            throw new IllegalStateException("WebSocket channel is closed");
        }
        channelQueue.queue().add(message);
    }

    private void sendMessages(ChannelQueue connection) {
        try {
            while (connection.channel().isActive() && !Thread.currentThread().isInterrupted()) {
                var message = connection.queue().take();
                long nextSend = System.nanoTime() + nanosBetweenMessages;
                connection.channel().writeAndFlush(new TextWebSocketFrame(message)).addListener(ChannelFutureListener.CLOSE_ON_FAILURE);
                long remaining;
                while (!Thread.currentThread().isInterrupted() && (remaining = nextSend - System.nanoTime()) > 0) {
                    LockSupport.parkNanos(remaining);
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            connection.queue().clear();
        }
    }

    private static final class WebSocketClientHandler extends SimpleChannelInboundHandler<Object> {
        private final Consumer<TextWebSocketFrame> messageHandler;
        private final WebSocketClientHandshaker handshaker;
        private ChannelPromise handshake;

        private WebSocketClientHandler(Consumer<TextWebSocketFrame> messageHandler, WebSocketClientHandshaker handshaker) {
            this.messageHandler = requireNonNull(messageHandler);
            this.handshaker = requireNonNull(handshaker);
        }

        @Override
        public void handlerAdded(ChannelHandlerContext ctx) {
            handshake = ctx.newPromise();
        }

        @Override
        public void channelActive(ChannelHandlerContext ctx) {
            handshaker.handshake(ctx.channel()).addListener(future -> {
                if (!future.isSuccess()) {
                    handshake.tryFailure(future.cause());
                    ctx.close();
                }
            });
        }

        @Override
        public void channelInactive(ChannelHandlerContext ctx) {
            if (!handshake.isDone()) {
                handshake.tryFailure(new IllegalStateException("WebSocket disconnected during handshake"));
            }
        }

        @Override
        protected void channelRead0(ChannelHandlerContext ctx, Object message) {
            if (!handshaker.isHandshakeComplete()) {
                handshaker.finishHandshake(ctx.channel(), (FullHttpResponse) message);
                handshake.trySuccess();
            } else if (message instanceof TextWebSocketFrame text) {
                messageHandler.accept(text);
            } else if (message instanceof PingWebSocketFrame ping) {
                ctx.writeAndFlush(new PongWebSocketFrame(ping.content().retain()));
            } else if (message instanceof CloseWebSocketFrame close) {
                handshaker.close(ctx.channel(), close.retain());
            }
        }

        @Override
        public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
            LOGGER.debug("WebSocket connection failed", cause);
            handshake.tryFailure(cause);
            ctx.close();
        }
    }
}
