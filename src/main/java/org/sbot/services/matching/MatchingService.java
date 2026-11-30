package org.sbot.services.matching;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.sbot.entities.alerts.Alert;
import org.sbot.entities.alerts.RangeAlert;
import org.sbot.entities.alerts.RemainderAlert;
import org.sbot.entities.alerts.TrendAlert;
import org.sbot.entities.chart.KLine;
import org.sbot.entities.notifications.MatchingNotification;
import org.sbot.exchanges.ExchangePair;
import org.sbot.services.context.Context;
import org.sbot.services.context.TransactionalContext;
import org.sbot.services.dao.AlertsDao;
import org.sbot.services.dao.NotificationsDao;
import org.sbot.services.dao.UserSettingsDao;
import org.sbot.services.matching.KLinesStreamProcessor.StreamProcessor;
import org.sbot.utils.Dates;
import org.sbot.utils.MutableDecimal;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import java.util.stream.LongStream;

import static java.util.Objects.requireNonNull;
import static org.sbot.entities.settings.UserSettings.DEFAULT_LOCALE;
import static org.sbot.services.AlertsWatcher.STREAM_BUFFER_SIZE;

public final class MatchingService {

    private static final Logger LOGGER = LogManager.getLogger(MatchingService.class);

    public record MatchingAlert(@NotNull Alert alert, @NotNull MatchingStatus status, @Nullable KLine matchingKLine) {

        public boolean hasMatch() {
            return !status.notMatching();
        }

        public enum MatchingStatus {
            MATCHED,
            MARGIN,
            NOT_MATCHING;

            public boolean isMatched() {
                return this == MATCHED;
            }

            public boolean isMargin() {
                return this == MARGIN;
            }

            public boolean notMatching() {
                return this == NOT_MATCHING;
            }
        }

        public MatchingAlert withAlert(@NotNull Alert alert) {
            return new MatchingAlert(alert, status, matchingKLine);
        }
    }

    private final Context context;
    final StreamProcessor streamProcessor = this::processClosedCandles;

    public MatchingService(@NotNull Context context) {
        this.context = requireNonNull(context);
    }

    public MatchingAlert match(long now, @NotNull Alert alert, @NotNull List<KLine> kLines, @Nullable KLine previousKLine, @NotNull MutableDecimal priceBuffer1, @NotNull MutableDecimal priceBuffer2) {
        return switch (alert) {
            case RangeAlert a -> a.match(kLines, previousKLine, priceBuffer1, priceBuffer2);
            case TrendAlert a -> a.match(kLines, previousKLine, priceBuffer1, priceBuffer2);
            case RemainderAlert a -> a.match(now, context.parameters().checkPeriodMin());
            default -> throw new IllegalArgumentException("Unexpected alert type : " + alert);
        };
    }

    void processClosedCandles(@NotNull ExchangePair exchangePair, @NotNull List<KLine> kLines,
                              @NotNull MutableDecimal priceBuffer1, @NotNull MutableDecimal priceBuffer2) {
        var exchange = exchangePair.exchange().shortName;
        var pair = exchangePair.pair();
        // Read and close the checkpoint transaction before a potentially slow REST request.
        var previous = context.transactional(tx -> tx.lastCandlesticksService()
                .getLastCandlestick(exchange, pair).orElse(null));
        long firstExpectedTime = previous == null
                ? Math.max(0, kLines.getFirst().openTime() - context.parameters().checkPeriodMin() * Dates.ONE_MINUTE_MILLIS)
                : previous.closeTime() + 1;
        var ordered = chronologicalCandles(exchangePair, kLines, firstExpectedTime, previous != null);
        if (ordered.isEmpty()) {
            return;
        }

        long matching = context.transactional(tx -> {
            long count = processMatchingAlerts(tx, Dates.nowEpoch(context.clock()), exchangePair, ordered,
                    previous, priceBuffer1, priceBuffer2);
            tx.lastCandlesticksService().updateLastCandlestick(exchange, pair, previous, ordered.getLast());
            return count;
        });
        if (matching > 0) {
            context.notificationService().sendNotifications();
        }
    }

    private static List<KLine> chronologicalCandles(ExchangePair exchangePair, List<KLine> received, long firstExpectedTime, boolean checkpointKnown) {
        long expectedTime = firstExpectedTime;
        for (int i = 0; i < received.size(); i++) {
            var candle = received.get(i);
            if (candle.openTime() != expectedTime) {
                return fillGaps(exchangePair, received, firstExpectedTime, checkpointKnown);
            }
            expectedTime = candle.closeTime() + 1;
        }
        return received;
    }

    private static List<KLine> fillGaps(ExchangePair exchangePair, List<KLine> received, long firstExpectedTime, boolean checkpointKnown) {
        var byOpeningTime = new TreeMap<Long, KLine>();
        for (int i = 0; i < received.size(); i++) {
            var candle = received.get(i);
            if (candle.openTime() >= firstExpectedTime) {
                byOpeningTime.put(candle.openTime(), candle);
            }
        }

        var result = new ArrayList<KLine>(byOpeningTime.size());
        long expectedTime = firstExpectedTime;
        for (var candle : byOpeningTime.values()) {
            if (candle.openTime() >= expectedTime) {
                if (candle.openTime() > expectedTime) {
                    var missed = exchangePair.exchange().kLinesBetween(exchangePair.pair(), expectedTime, candle.openTime() - 1);
                    for (var historical : missed) {
                        if (historical.openTime() >= expectedTime && historical.closeTime() < candle.openTime()) {
                            if (checkpointKnown && historical.openTime() != expectedTime) {
                                throw missingCandle(exchangePair, expectedTime);
                            }
                            result.add(historical);
                            expectedTime = historical.closeTime() + 1;
                            checkpointKnown = true;
                        }
                    }
                    if (checkpointKnown && expectedTime != candle.openTime()) {
                        throw missingCandle(exchangePair, expectedTime);
                    }
                }
                result.add(candle);
                expectedTime = candle.closeTime() + 1;
                checkpointKnown = true;
            }
        }
        return result;
    }

    private static IllegalStateException missingCandle(ExchangePair exchangePair, long openTime) {
        return new IllegalStateException("Missing historical candle for " + exchangePair + " at " + openTime);
    }

    @Nullable
    private MatchingAlert findMatch(long now, Alert alert, List<KLine> kLines, KLine previousKLine, MutableDecimal price1, MutableDecimal price2) {
        return switch (alert) {
            case RangeAlert a -> a.findMatch(kLines, previousKLine, price1, price2);
            case TrendAlert a -> a.findMatch(kLines, previousKLine, price1, price2);
            case RemainderAlert a -> a.findMatch(now, context.parameters().checkPeriodMin());
            default -> throw new IllegalArgumentException("Unexpected alert type : " + alert);
        };
    }

    public long processMatchingAlerts(@NotNull TransactionalContext context, long now, @NotNull ExchangePair exchangePair, @NotNull List<KLine> prices, @Nullable KLine previousPrice, @NotNull MutableDecimal priceBuffer1, @NotNull MutableDecimal priceBuffer2) {
        var alertsDao = context.alertsDao();
        long[] matching = {0};
        // Each candidate is checked against each candle's own timestamp by the alert matcher.
        long rangeEndAfter = prices.isEmpty() ? now : prices.getFirst().closeTime();
        long read = alertsDao.fetchAlertsWithoutMessageByExchangeAndPairHavingPastListeningDateWithActiveRange(
                exchangePair.exchange().shortName, exchangePair.pair(), now, rangeEndAfter, context.parameters().checkPeriodMin(), alerts -> {
                    ArrayList<MatchingAlert> batch = null;
                    var candidates = alerts.iterator();
                    while (candidates.hasNext()) {
                        var found = findMatch(now, candidates.next(), prices, previousPrice, priceBuffer1, priceBuffer2);
                        if (found != null) {
                            if (batch == null) {
                                batch = new ArrayList<>();
                            }
                            batch.add(found);
                            matching[0]++;
                            if (batch.size() == STREAM_BUFFER_SIZE) {
                                persistMatches(context, alertsDao, now, batch);
                                batch.clear();
                            }
                        }
                    }
                    if (batch != null && !batch.isEmpty()) {
                        persistMatches(context, alertsDao, now, batch);
                    }
                });
        LOGGER.debug("Processed {} alerts on {}, found {} matching", read, exchangePair, matching[0]);
        return matching[0];
    }

    private void persistMatches(TransactionalContext transaction, AlertsDao alertsDao, long now, List<MatchingAlert> batch) {
        storeNotifications(now, transaction.notificationsDao(), transaction.userSettingsDao(), fetchAlertsMessage(alertsDao, batch));
        alertsDao.matchedAlertBatchUpdates(now, matchedUpdater ->
                alertsDao.marginAlertBatchUpdates(now, marginUpdater ->
                        batch.forEach(matchingAlert -> {
                            long id = matchingAlert.alert().id;
                            switch (matchingAlert.status()) {
                                case MATCHED -> matchedUpdater.batchId(id);
                                case MARGIN -> marginUpdater.batchId(id);
                                case NOT_MATCHING -> throw new IllegalStateException("Unexpected non-matching alert");
                            }
                        })));
    }

    private List<MatchingAlert> fetchAlertsMessage(@NotNull AlertsDao alertsDao, @NotNull List<MatchingAlert> matchingAlerts) {
        LongStream alertIds = matchingAlerts.stream().mapToLong(matchingAlert -> matchingAlert.alert().id);
        var alertIdMessages = alertsDao.getAlertMessages(alertIds);
        return matchingAlerts.stream().map(matchingAlert ->
                        matchingAlert.withAlert(matchingAlert.alert()
                                .withMessage(alertIdMessages.getOrDefault(matchingAlert.alert().id, matchingAlert.alert().message))))
                .toList();
    }

    private void storeNotifications(long now, @NotNull NotificationsDao notificationsDao, @NotNull UserSettingsDao userSettingsDao, @NotNull List<MatchingAlert> matchingAlerts) {
        var userIds = matchingAlerts.stream().map(MatchingAlert::alert).map(a -> UserSettingsDao.ClientTypeUserId.of(a.clientType, a.userId)).toList();
        var userLocales = userSettingsDao.getLocales(userIds);
        for (var matchingAlert : matchingAlerts) {
            var alert = matchingAlert.alert();
            var locale = userLocales.getOrDefault(UserSettingsDao.ClientTypeUserId.of(alert.clientType, alert.userId), DEFAULT_LOCALE);
            var candle = matchingAlert.matchingKLine();
            notificationsDao.addNotification(MatchingNotification.of(now, locale, matchingAlert.status(),
                    alert, candle == null ? null : candle.datedClose()));
        }
    }
}
