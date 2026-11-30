package org.sbot.services.dao.memory;

import org.jetbrains.annotations.NotNull;
import org.sbot.entities.chart.KLine;
import org.sbot.services.dao.BatchEntry;
import org.sbot.services.dao.LastCandlesticksDao;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

import static java.util.Objects.requireNonNull;
import static org.sbot.utils.ArgumentValidator.requirePairFormat;
import static org.sbot.utils.ArgumentValidator.requireRealExchange;

public final class LastCandlesticksMemory implements LastCandlesticksDao {

    private final Map<String, Map<String, KLine>> lastCandlesticks = new HashMap<>();

    @Override
    public synchronized @NotNull Map<String, Set<String>> getPairsByExchanges() {
        var snapshot = new HashMap<String, Set<String>>();
        lastCandlesticks.forEach((exchange, pairs) -> snapshot.put(exchange, Set.copyOf(pairs.keySet())));
        return snapshot;
    }

    @Override
    public synchronized Optional<Long> getLastCandlestickCloseTime(@NotNull String exchange, @NotNull String pair) {
        KLine candle = lookup(exchange, pair);
        return candle == null ? Optional.empty() : Optional.of(candle.closeTime());
    }

    @Override
    public synchronized Optional<KLine> getLastCandlestick(@NotNull String exchange, @NotNull String pair) {
        KLine candle = lookup(exchange, pair);
        return candle == null ? Optional.empty() : Optional.of(KLine.empty().withValues(candle));
    }

    private KLine lookup(String exchange, String pair) {
        var pairs = lastCandlesticks.get(requireRealExchange(exchange).shortName);
        String key = requirePairFormat(pair);
        return pairs == null ? null : pairs.get(key);
    }

    @Override
    public synchronized void setLastCandlestick(@NotNull String exchange, @NotNull String pair, @NotNull KLine kLine) {
        String exchangeName = requireRealExchange(exchange).shortName;
        String key = requirePairFormat(pair);
        requireNonNull(kLine);
        var pairs = lastCandlesticks.computeIfAbsent(exchangeName, ignored -> new HashMap<>());
        if (pairs.containsKey(key)) {
            throw new IllegalArgumentException("Candlestick already exists for " + exchangeName + " " + key);
        }
        pairs.put(key, KLine.empty().withValues(kLine));
    }

    @Override
    public synchronized void updateLastCandlestick(@NotNull String exchange, @NotNull String pair, @NotNull KLine kLine) {
        KLine candle = lookup(exchange, pair);
        requireNonNull(kLine);
        if (candle != null) {
            candle.withValues(kLine);
        }
    }

    @Override
    public void delete(@NotNull Consumer<BatchEntry> deleter) {
        deleter.accept(ids -> remove((String) ids.get("exchange"), (String) ids.get("pair")));
    }

    private synchronized void remove(String exchange, String pair) {
        String exchangeName = requireRealExchange(exchange).shortName;
        String key = requirePairFormat(pair);
        var pairs = lastCandlesticks.get(exchangeName);
        if (pairs != null) {
            pairs.remove(key);
            if (pairs.isEmpty()) {
                lastCandlesticks.remove(exchangeName);
            }
        }
    }
}
