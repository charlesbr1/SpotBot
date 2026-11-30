package org.sbot.services.dao;

import org.jetbrains.annotations.NotNull;
import org.sbot.entities.chart.KLine;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

public interface LastCandlesticksDao {


    @NotNull
    Map<String, Set<String>> getPairsByExchanges();

    Optional<Long> getLastCandlestickCloseTime(@NotNull String exchange, @NotNull String pair);

    Optional<KLine> getLastCandlestick(@NotNull String exchange, @NotNull String pair);

    void setLastCandlestick(@NotNull String exchange, @NotNull String pair, @NotNull KLine kLine);

    void updateLastCandlestick(@NotNull String exchange, @NotNull String pair, @NotNull KLine kLine);

    void delete(@NotNull Consumer<BatchEntry> deleter);
}
