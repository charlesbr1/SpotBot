package org.sbot.exchanges;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.sbot.entities.chart.KLine;
import org.sbot.entities.chart.TimeFrame;
import org.sbot.services.matching.KLinesStreamProcessor.KLineConsumer;
import org.sbot.services.matching.StreamingService;

import java.util.List;
import java.util.Map;
import java.util.Set;

public interface Connector {

    void closeConnection();

    @NotNull
    List<KLine> kLinesSince(@NotNull String pair, long startDate);

    @NotNull
    List<KLine> kLinesBetween(@NotNull String pair, long startDate, long endDate);

    void subscribeStreams(@NotNull StreamingService streamingService, @NotNull Map<String, KLineConsumer> streamConsumers);
    void unSubscribeStreams(@NotNull StreamingService streamingService, @NotNull List<String> pairs);

    @Nullable
    String getPair(@NotNull String pair);

    @NotNull
    Set<String> getPairs();
}
