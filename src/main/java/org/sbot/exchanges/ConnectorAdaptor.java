package org.sbot.exchanges;

import io.netty.channel.Channel;
import io.netty.channel.ChannelId;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.handler.codec.http.websocketx.CloseWebSocketFrame;
import io.netty.handler.codec.http.websocketx.TextWebSocketFrame;
import io.netty.util.concurrent.DefaultThreadFactory;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.sbot.entities.chart.TimeFrame;
import org.sbot.services.matching.KLinesStreamProcessor.KLineConsumer;
import org.sbot.services.matching.StreamingService;
import org.sbot.services.network.WebSocketClient;
import org.sbot.services.network.WebSocketClient.ChannelQueue;
import org.sbot.utils.CharSequenceHolder;

import javax.net.ssl.SSLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.LockSupport;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;

import static java.util.Objects.requireNonNull;
import static org.sbot.utils.ArgumentValidator.requireStrictlyPositive;

public abstract class ConnectorAdaptor implements Connector {
    private static final Logger LOGGER = LogManager.getLogger(ConnectorAdaptor.class);
    private static final EventLoopGroup EVENT_LOOP_GROUP = new NioEventLoopGroup(2, new DefaultThreadFactory("market-data", true));
    private static final long RECONNECT_DELAY_NANOS = Duration.ofSeconds(15).toNanos();

    private record Connection(ChannelQueue output, Map<CharSequenceHolder, KLineConsumer> consumers,
                              Map<String, CharSequenceHolder> subscriptions) {}

    protected final Map<String, String> pairs = new ConcurrentHashMap<>();

    private final Map<ChannelId, Connection> connections = new HashMap<>();
    private final ReentrantLock lock = new ReentrantLock();
    private final WebSocketClient webSocketClient;
    private final String wsUrl;
    private final Exchange exchange;
    private final int maxStreamsByChannel;

    protected ConnectorAdaptor(@NotNull String wsUrl, @NotNull Exchange exchange, int maxStreamsByChannel, int maxWSMessageSecond) {
        this.wsUrl = requireNonNull(wsUrl);
        this.exchange = requireNonNull(exchange);
        this.maxStreamsByChannel = requireStrictlyPositive(maxStreamsByChannel);
        this.webSocketClient = new WebSocketClient(EVENT_LOOP_GROUP, maxWSMessageSecond);
    }

    protected abstract Consumer<TextWebSocketFrame> onMessage(@NotNull Map<CharSequenceHolder, KLineConsumer> kLineConsumers);
    protected abstract List<String> subscribeKLineStreams(@NotNull List<String> pairs, @NotNull TimeFrame timeFrame);
    protected abstract List<String> unSubscribeKLineStreams(@NotNull List<String> pairs, @NotNull TimeFrame timeFrame);

    @Nullable
    @Override
    public final String getPair(@NotNull String pair) {
        return pairs.get(pair);
    }

    @Override
    public final Set<String> getPairs() {
        return Collections.unmodifiableSet(pairs.keySet());
    }

    private Connection openConnection(StreamingService service) {
        try {
            Map<CharSequenceHolder, KLineConsumer> consumers = new ConcurrentHashMap<>();
            var output = webSocketClient.open(wsUrl, onMessage(consumers),
                    channel -> Thread.startVirtualThread(() -> onClosed(service, channel)));
            var connection = new Connection(output, consumers, new HashMap<>());
            connections.put(output.channel().id(), connection);
            return connection;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while opening " + exchange, e);
        } catch (SSLException e) {
            throw new IllegalStateException("Could not open a secure connection to " + exchange, e);
        }
    }

    private void onClosed(StreamingService service, Channel closed) {
        Set<String> pairsToReconnect;
        lock.lock();
        try {
            var connection = connections.remove(closed.id());
            if (connection == null || connection.subscriptions().isEmpty()) {
                return;
            }
            pairsToReconnect = Set.copyOf(connection.subscriptions().keySet());
        } finally {
            lock.unlock();
        }

        while (!Thread.currentThread().isInterrupted()) {
            try {
                service.renewConnection(exchange, pairsToReconnect);
                return;
            } catch (RuntimeException e) {
                LOGGER.warn("Could not reconnect to {}; retrying in 15 seconds", exchange, e);
                LockSupport.parkNanos(RECONNECT_DELAY_NANOS);
            }
        }
    }

    @Override
    public final void closeConnection() {
        lock.lock();
        try {
            var openConnections = new ArrayList<>(connections.values());
            connections.clear();
            for (var connection : openConnections) {
                close(connection);
            }
        } finally {
            lock.unlock();
        }
    }

    @Override
    public final void subscribeStreams(@NotNull StreamingService service, @NotNull Map<String, KLineConsumer> streamConsumers) {
        lock.lock();
        try {
            var remaining = new LinkedHashMap<>(streamConsumers);
            for (var connection : connections.values()) {
                if (connection.output().channel().isActive()) {
                    connection.subscriptions().keySet().forEach(remaining::remove);
                }
            }
            for (var connection : connections.values()) {
                if (connection.output().channel().isActive()) {
                    subscribe(connection, remaining);
                }
            }
            while (!remaining.isEmpty()) {
                subscribe(openConnection(service), remaining);
            }
        } finally {
            lock.unlock();
        }
    }

    private void subscribe(Connection connection, Map<String, KLineConsumer> remaining) {
        int capacity = maxStreamsByChannel - connection.subscriptions().size();
        var symbols = new ArrayList<String>(Math.min(capacity, remaining.size()));
        var entries = remaining.entrySet().iterator();
        while (symbols.size() < capacity && entries.hasNext()) {
            var entry = entries.next();
            String symbol = entry.getKey().replace("/", "");
            var key = new CharSequenceHolder(symbol);
            connection.consumers().put(key, entry.getValue());
            connection.subscriptions().put(entry.getKey(), key);
            symbols.add(symbol.toLowerCase(Locale.ROOT));
            entries.remove();
        }
        if (!symbols.isEmpty()) {
            subscribeKLineStreams(symbols, TimeFrame.ONE_MINUTE).forEach(query -> webSocketClient.send(connection.output(), query));
        }
    }

    @Override
    public final void unSubscribeStreams(@NotNull StreamingService service, @NotNull List<String> pairs) {
        lock.lock();
        try {
            var iterator = connections.values().iterator();
            while (iterator.hasNext()) {
                var connection = iterator.next();
                var symbols = new ArrayList<String>();
                for (String pair : pairs) {
                    var key = connection.subscriptions().remove(pair);
                    if (key != null) {
                        connection.consumers().remove(key);
                        symbols.add(key.charSequence().toString().toLowerCase(Locale.ROOT));
                    }
                }
                if (connection.subscriptions().isEmpty()) {
                    iterator.remove();
                    close(connection);
                } else if (!symbols.isEmpty() && connection.output().channel().isActive()) {
                    unSubscribeKLineStreams(symbols, TimeFrame.ONE_MINUTE).forEach(query -> webSocketClient.send(connection.output(), query));
                }
            }
        } finally {
            lock.unlock();
        }
    }

    private static void close(Connection connection) {
        var channel = connection.output().channel();
        channel.writeAndFlush(new CloseWebSocketFrame()).addListener(io.netty.channel.ChannelFutureListener.CLOSE);
    }
}
