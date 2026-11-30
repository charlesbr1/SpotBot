package org.sbot.services.dao.sql.jdbi;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sbot.entities.chart.KLine;
import org.sbot.services.dao.sql.LastCandlesticksSQLite;

import java.nio.file.Path;

import static org.jdbi.v3.core.transaction.TransactionIsolationLevel.READ_COMMITTED;
import static org.junit.jupiter.api.Assertions.assertEquals;

class FileStorageTest {

    @Test
    void upgradesLegacyPairWidthAndRetainsTheCheckpoint(@TempDir Path directory) {
        String url = "jdbc:hsqldb:file:" + directory.resolve("spotbot") + ";hsqldb.tx=mvcc";
        var candle = KLine.empty();
        candle.openTime(60_000L);
        candle.closeTime(119_999L);
        candle.closeValue(12345L);
        candle.closeScale((byte) -2);
        try (var repository = new JDBIRepository(url)) {
            var handler = new JDBITransactionHandler(READ_COMMITTED);
            new LastCandlesticksSQLite(repository).withHandler(handler).setLastCandlestick("binance", "BTC/USDT", candle);
            handler.commit();
            repository.jdbi.useHandle(handle ->
                    handle.execute("ALTER TABLE last_candlesticks ALTER COLUMN pair SET DATA TYPE VARCHAR(16)"));
        }
        try (var repository = new JDBIRepository(url)) {
            var handler = new JDBITransactionHandler(READ_COMMITTED);
            var dao = new LastCandlesticksSQLite(repository).withHandler(handler);
            var stored = dao.getLastCandlestick("binance", "BTC/USDT").orElseThrow();
            dao.setLastCandlestick("binance", "12345678/12345678", candle);
            assertEquals(candle, dao.getLastCandlestick("binance", "12345678/12345678").orElseThrow());
            handler.commit();
            assertEquals(candle, stored);
        }
    }
}
