package org.sbot.exchanges.binance;

import com.sun.management.ThreadMXBean;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.http.websocketx.TextWebSocketFrame;
import org.junit.jupiter.api.Test;
import org.sbot.entities.chart.KLine;
import org.sbot.services.matching.KLinesStreamProcessor.KLineConsumer;
import org.sbot.utils.CharSequenceHolder;
import org.sbot.utils.MutableDecimal;

import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class BinanceMarketDataTest {
    private static final long OPEN = 1_711_980_180_000L;
    private static final long CLOSE = 1_711_980_239_999L;
    private static final String CANDLE = """
            {"e":"kline","s":"ETHUSDT","k":{"t":1711980180000,"T":1711980239999,"s":"ETHUSDT",
            "o":"3556.16000000","c":"3556.20000000","h":"3556.30000000","l":"3556.04000000","n":0,"x":true}}
            """;

    @Test
    void publishedCandleIsCompleteEvenWithNoTradesAndANonzeroReaderIndex() {
        var output = KLine.empty();
        var original = new AtomicReference<KLine>();
        var count = new AtomicInteger();
        var consumer = BinanceClient.closedCandleHandler(Map.of(new CharSequenceHolder("ETHUSDT"), candle -> {
            if (count.getAndIncrement() == 0) {
                original.set(candle);
            } else {
                assertSame(original.get(), candle);
            }
            output.withValues(candle);
        }));

        var incomplete = new TextWebSocketFrame(CANDLE.replace("\"x\":true", "\"x\":false"));
        var reply = new TextWebSocketFrame("{\"result\":null,\"id\":1}");
        var payload = Unpooled.copiedBuffer("ignored" + CANDLE, StandardCharsets.US_ASCII);
        payload.skipBytes("ignored".length());
        var complete = new TextWebSocketFrame(payload);

        try {
            consumer.accept(incomplete);
            consumer.accept(reply);
            assertEquals(0, count.get());

            consumer.accept(complete);
            consumer.accept(complete);
            assertEquals(2, count.get());
            assertEquals("ignored".length(), payload.readerIndex());
            assertCandlePrices(output);
        } finally {
            incomplete.release();
            reply.release();
            complete.release();
        }
    }

    @Test
    void historicalRowsAndCurrentPairsUseTheirJsonStructure() {
        var candles = new ArrayList<KLine>();
        BinanceMapper.historicalCandles("""
                [
                    [1711980180000, "3556.16000000", "3556.30000000", "3556.04000000",
                     "3556.20000000", "0", 1711980239999, "0", 0, "0", "0", "0"]
                ]
                """, candles);
        assertEquals(1, candles.size());
        assertCandlePrices(candles.getFirst());
        assertEquals(Map.of("ETH/USDT", "ETH/USDT"), BinanceMapper.tradingPairs("""
                {"symbols":[
                    {"quoteAsset":"USDT","status":"TRADING","baseAsset":"ETH","symbol":"ETHUSDT"},
                    {"quoteAsset":"USDT","status":"BREAK","baseAsset":"BTC","symbol":"BTCUSDT"}
                ]}
                """));
    }

    @Test
    void steadyStateCandleDecoderUsesNoHeapAllocation() {
        var runtime = ManagementFactory.getThreadMXBean();
        assumeTrue(runtime instanceof ThreadMXBean);
        var allocation = (ThreadMXBean) runtime;
        assumeTrue(allocation.isThreadAllocatedMemorySupported());
        allocation.setThreadAllocatedMemoryEnabled(true);
        // Capture the reusable candle without invoking methods instrumented by the mocking framework.
        KLine[] output = new KLine[1];
        var consumers = new ConcurrentHashMap<CharSequenceHolder, KLineConsumer>();
        consumers.put(new CharSequenceHolder("ETHUSDT"), candle -> output[0] = candle);
        var consumer = BinanceClient.closedCandleHandler(consumers);
        var frame = new TextWebSocketFrame(CANDLE);
        try {
            // Warm the same decoder and lookup path the worker uses before reading the allocation counter.
            decode(consumer, frame, 100_000);
            long minimum = Long.MAX_VALUE;
            for (int run = 0; run < 5; run++) {
                long before = allocation.getCurrentThreadAllocatedBytes();
                decode(consumer, frame, 20_000);
                minimum = Math.min(minimum, allocation.getCurrentThreadAllocatedBytes() - before);
            }
            assertEquals(0, minimum, "allocated heap bytes for 20,000 decoded closed candles");
            assertCandlePrices(output[0]);
        } finally {
            frame.release();
        }
    }

    private static void decode(java.util.function.Consumer<TextWebSocketFrame> consumer, TextWebSocketFrame frame, int repetitions) {
        for (int i = 0; i < repetitions; i++) {
            consumer.accept(frame);
        }
    }

    private static void assertCandlePrices(KLine candle) {
        assertEquals(OPEN, candle.openTime());
        assertEquals(CLOSE, candle.closeTime());
        var price = MutableDecimal.empty();
        assertEquals(0, candle.getOpen(price).compareTo(355_616, (byte) -2));
        assertEquals(0, candle.getClose(price).compareTo(355_620, (byte) -2));
        assertEquals(0, candle.getHigh(price).compareTo(355_630, (byte) -2));
        assertEquals(0, candle.getLow(price).compareTo(355_604, (byte) -2));
    }
}
