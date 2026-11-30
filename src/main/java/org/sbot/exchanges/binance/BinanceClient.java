package org.sbot.exchanges.binance;

import io.netty.handler.codec.http.websocketx.TextWebSocketFrame;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.sbot.entities.chart.KLine;
import org.sbot.entities.chart.TimeFrame;
import org.sbot.exchanges.ConnectorAdaptor;
import org.sbot.exchanges.Exchange;
import org.sbot.services.matching.KLinesStreamProcessor.KLineConsumer;
import org.sbot.utils.ByteBufferWrapper;
import org.sbot.utils.CharSequenceHolder;
import org.sbot.utils.Dates;
import org.sbot.utils.MutableDecimal;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

import static org.sbot.utils.ArgumentValidator.PAIR_MAX_LENGTH;
import static org.sbot.utils.ArgumentValidator.requirePairFormat;

public class BinanceClient extends ConnectorAdaptor {
    private static final Logger LOGGER = LogManager.getLogger(BinanceClient.class);

    public static final String NAME = "binance";
    public static final String BINANCE_URL = "https://data-api.binance.vision";
    public static final String BINANCE_WS_URL = "wss://data-stream.binance.vision/ws";

    private static final int MAX_WS_MESSAGE_SECOND = 3;
    private static final int MAX_STREAMS_BY_CHANNEL = 512;
    private static final int SUBSCRIPTION_BATCH_SIZE = 128;
    private static final int REST_PAGE_SIZE = 1000;
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration PAIR_REFRESH = Duration.ofHours(12);
    private static final Duration PAIR_REFRESH_RETRY = Duration.ofMinutes(15);

    private final AtomicLong blockedUntilMillis = new AtomicLong();
    private final AtomicLong requestId = new AtomicLong();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(REQUEST_TIMEOUT).build();

    public BinanceClient(@NotNull Exchange exchange) {
        super(BINANCE_WS_URL, exchange, MAX_STREAMS_BY_CHANNEL, MAX_WS_MESSAGE_SECOND);
        Thread.ofVirtual().name("Binance symbol refresh").start(this::refreshPairs);
    }

    @Override
    public List<KLine> kLinesSince(@NotNull String pair, long startDate) {
        long lastClosedTime = Instant.now().truncatedTo(ChronoUnit.MINUTES).toEpochMilli() - 1;
        var result = kLinesBetween(pair, startDate, lastClosedTime);
        if (result.isEmpty() && startDate <= lastClosedTime) {
            return kLinesBetween(pair, Math.max(0, startDate - Dates.ONE_MINUTE_MILLIS), lastClosedTime);
        }
        return result;
    }

    @Override
    public List<KLine> kLinesBetween(@NotNull String pair, long startDate, long endDate) {
        long lastClosedTime = Instant.now().truncatedTo(ChronoUnit.MINUTES).toEpochMilli() - 1;
        endDate = Math.min(endDate, lastClosedTime);
        if (startDate > endDate) {
            return List.of();
        }
        String symbol = requirePairFormat(pair).replace("/", "");
        var output = new ArrayList<KLine>();
        long nextStart = Math.max(0, startDate);
        while (nextStart <= endDate) {
            var result = request("/api/v3/klines?symbol=" + symbol + "&interval=1m&limit=" + REST_PAGE_SIZE
                    + "&startTime=" + nextStart + "&endTime=" + endDate);
            int pageStart = output.size();
            BinanceMapper.historicalCandles(result, output);
            int pageSize = output.size() - pageStart;
            for (int i = pageStart; i < output.size();) {
                var candle = output.get(i);
                if (candle.openTime() < nextStart || candle.closeTime() > endDate || candle.closeTime() < candle.openTime()) {
                    output.remove(i);
                } else {
                    nextStart = candle.closeTime() + 1;
                    i++;
                }
            }
            if (pageSize < REST_PAGE_SIZE || output.size() == pageStart) {
                break;
            }
        }
        return output;
    }

    private String request(String path) {
        long now = System.currentTimeMillis();
        if (now < blockedUntilMillis.get()) {
            throw new IllegalStateException("Binance market data requests are temporarily rate limited");
        }
        var request = HttpRequest.newBuilder(URI.create(BINANCE_URL + path)).timeout(REQUEST_TIMEOUT).GET().build();
        try {
            var response = http.send(request, HttpResponse.BodyHandlers.ofString());
            int status = response.statusCode();
            if (status == 418 || status == 429) {
                long defaultDelay = status == 418 ? 300 : 60;
                long delay = response.headers().firstValueAsLong("Retry-After").orElse(defaultDelay);
                long deadline = System.currentTimeMillis() + Duration.ofSeconds(Math.clamp(delay, 1, 604800)).toMillis();
                blockedUntilMillis.accumulateAndGet(deadline, Math::max);
            }
            if (status != 200) {
                throw new IllegalStateException("Binance market data returned HTTP " + status);
            }
            return response.body();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while requesting Binance market data", e);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not request Binance market data", e);
        }
    }

    private void refreshPairs() {
        try {
            while (!Thread.currentThread().isInterrupted()) {
                Duration delay = PAIR_REFRESH;
                try {
                    var refreshed = BinanceMapper.tradingPairs(request("/api/v3/exchangeInfo?permissions=SPOT"));
                    if (refreshed.isEmpty()) {
                        throw new IllegalStateException("Binance returned no trading pairs");
                    }
                    pairs.putAll(refreshed);
                    pairs.keySet().retainAll(refreshed.keySet());
                } catch (RuntimeException e) {
                    LOGGER.warn("Unable to refresh Binance trading pairs", e);
                    delay = PAIR_REFRESH_RETRY;
                }
                Thread.sleep(delay);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    protected List<String> subscribeKLineStreams(@NotNull List<String> pairs, @NotNull TimeFrame timeFrame) {
        return subscriptionMessages(pairs, timeFrame, "SUBSCRIBE");
    }

    @Override
    protected List<String> unSubscribeKLineStreams(@NotNull List<String> pairs, @NotNull TimeFrame timeFrame) {
        return subscriptionMessages(pairs, timeFrame, "UNSUBSCRIBE");
    }

    private List<String> subscriptionMessages(List<String> pairs, TimeFrame timeFrame, String method) {
        var messages = new ArrayList<String>();
        for (int start = 0; start < pairs.size(); start += SUBSCRIPTION_BATCH_SIZE) {
            var output = new StringBuilder();
            output.append("{\"method\":\"").append(method).append("\",\"id\":")
                    .append(requestId.incrementAndGet()).append(",\"params\":[");
            int end = Math.min(start + SUBSCRIPTION_BATCH_SIZE, pairs.size());
            for (int i = start; i < end; i++) {
                if (i != start) {
                    output.append(',');
                }
                output.append('"').append(pairs.get(i)).append("@kline_").append(timeFrame.symbol).append('"');
            }
            messages.add(output.append("]}").toString());
        }
        return messages;
    }

    @Override
    protected Consumer<TextWebSocketFrame> onMessage(@NotNull Map<CharSequenceHolder, KLineConsumer> kLineConsumers) {
        return closedCandleHandler(kLineConsumers);
    }

    static Consumer<TextWebSocketFrame> closedCandleHandler(Map<CharSequenceHolder, KLineConsumer> kLineConsumers) {
        var priceBuffer = MutableDecimal.empty();
        var symbol = new StringBuilder(PAIR_MAX_LENGTH);
        var key = new CharSequenceHolder(symbol);
        var bytes = new ByteBufferWrapper();
        var candle = KLine.empty();
        return frame -> {
            var buffer = frame.content();
            if (BinanceMapper.isClosedCandle(buffer)) {
                try {
                    bytes.setBuffer(buffer);
                    BinanceMapper.readSymbol(bytes, symbol);
                    var consumer = kLineConsumers.get(key);
                    if (consumer != null) {
                        BinanceMapper.readClosedCandle(bytes, candle, priceBuffer);
                        consumer.addKLine(candle);
                    }
                } catch (IllegalArgumentException | IndexOutOfBoundsException e) {
                    LOGGER.warn("Invalid Binance closed candle", e);
                }
            }
        };
    }
}
