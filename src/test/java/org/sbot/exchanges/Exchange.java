package org.sbot.exchanges;


import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.sbot.entities.chart.KLine;
import org.sbot.exchanges.binance.BinanceClient;
import org.sbot.services.matching.KLinesStreamProcessor;
import org.sbot.services.matching.StreamingService;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static java.util.Collections.emptySet;
import static java.util.Objects.requireNonNull;
import static java.util.function.Predicate.not;
import static org.mockito.Mockito.*;
import static org.sbot.utils.ArgumentValidator.requirePairFormat;

public enum Exchange implements Connector {


    BINANCE(BinanceClient.NAME),
    VIRTUAL("@v");

    private static final Set<String> pairs = Set.of("BTC/USDT", "ETH/BTC", "DOT/XRP", "ADA/BTC");


    public static final List<String> EXCHANGES = Stream.of(values()).filter(not(VIRTUAL::equals)).map(e -> e.shortName).toList();

    public final String shortName;
    public final Connector connector;

    Exchange(@NotNull String name) {
        this.shortName = requireNonNull(name);
        connector = mock();
        resetConnectionMock();
    }

    @NotNull
    public static org.sbot.exchanges.Exchange of(@NotNull String shortName) {
        for (var ex : values()) {
            if(shortName.equalsIgnoreCase(ex.shortName)) {
                return ex;
            }
        }
        throw new IllegalArgumentException("Unknown exchange : " + shortName);
    }

    @Override
    public void closeConnection() {
        connector.closeConnection();
    }

    @NotNull
    @Override
    public List<KLine> kLinesSince(@NotNull String pair, long startDate) {
        return connector.kLinesSince(pair, startDate);
    }

    @NotNull
    @Override
    public List<KLine> kLinesBetween(@NotNull String pair, long startDate, long endDate) {
        return connector.kLinesBetween(pair, startDate, endDate);
    }

    @Override
    public void subscribeStreams(@NotNull StreamingService streamingService, @NotNull Map<String, KLinesStreamProcessor.KLineConsumer> streamConsumers) {
        connector.subscribeStreams(streamingService, streamConsumers);
    }

    @Override
    public void unSubscribeStreams(@NotNull StreamingService streamingService, @NotNull List<String> pairs) {
        connector.unSubscribeStreams(streamingService, pairs);
    }

    @Nullable
    @Override
    public String getPair(@NotNull String pair) {
        return VIRTUAL != this ? connector.getPair(pair) : requirePairFormat(pair);
    }

    @NotNull
    @Override
    public Set<String> getPairs() {
        return VIRTUAL != this ? connector.getPairs() : emptySet();
    }

    @NotNull
    public Connector connectionMock() {
        return connector;
    }

    public void resetConnectionMock() {
        reset(connector);
        when(connector.getPairs()).thenAnswer(a -> VIRTUAL != this ? pairs : emptySet());
        when(connector.getPair(anyString())).thenAnswer(a -> {
            var pair = (String) a.getArgument(0);
            if(VIRTUAL != this) {
                return pairs.contains(pair) ? pair : null;
            }
            return requirePairFormat(pair);
        });
    }
}
