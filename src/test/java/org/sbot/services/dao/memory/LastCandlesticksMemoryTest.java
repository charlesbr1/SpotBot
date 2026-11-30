package org.sbot.services.dao.memory;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.provider.Arguments;
import org.sbot.exchanges.binance.BinanceClient;
import org.sbot.services.dao.LastCandlesticksDaoTest;
import org.sbot.entities.chart.KLine;

import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LastCandlesticksMemoryTest extends LastCandlesticksDaoTest {

    public static Stream<Arguments> provideDao() {
        return Stream.of(Arguments.of(new LastCandlesticksMemory()));
    }

    @Test
    void retainsItsOwnCopyOfAReusableCandlestick() {
        var dao = new LastCandlesticksMemory();
        var source = KLine.empty();
        source.closeTime(10L);
        dao.setLastCandlestick(BinanceClient.NAME, "ETH/USD", source);

        source.closeTime(20L);
        assertEquals(10L, dao.getLastCandlestickCloseTime(BinanceClient.NAME, "ETH/USD").orElseThrow());
        dao.updateLastCandlestick(BinanceClient.NAME, "ETH/USD", source);
        source.closeTime(30L);

        var read = dao.getLastCandlestick(BinanceClient.NAME, "ETH/USD").orElseThrow();
        assertEquals(20L, read.closeTime());
        read.closeTime(40L);
        assertEquals(20L, dao.getLastCandlestickCloseTime(BinanceClient.NAME, "ETH/USD").orElseThrow());
    }
}
