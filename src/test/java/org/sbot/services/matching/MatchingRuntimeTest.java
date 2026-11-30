package org.sbot.services.matching;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.sbot.entities.alerts.RangeAlert;
import org.sbot.entities.alerts.RemainderAlert;
import org.sbot.entities.chart.KLine;
import org.sbot.entities.settings.UserSettings;
import org.sbot.exchanges.ExchangePair;
import org.sbot.services.context.Context;
import org.sbot.services.discord.Discord;
import org.sbot.utils.MutableDecimal;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.sbot.entities.alerts.Alert.NEW_ALERT_ID;
import static org.sbot.entities.alerts.Alert.NO_DATE;
import static org.sbot.entities.alerts.Alert.PRIVATE_MESSAGES;
import static org.sbot.entities.alerts.ClientType.DISCORD;
import static org.sbot.exchanges.Exchange.BINANCE;
import static org.sbot.utils.Dates.ONE_MINUTE_MILLIS;

class MatchingRuntimeTest {
    private static final long START = Instant.parse("2024-08-22T18:00:00Z").toEpochMilli();
    private static final long NOW = START + 4 * ONE_MINUTE_MILLIS;
    private static final long USER = 500;
    private static final String PAIR = "BTC/USDT";

    private final Context context = Context.of(Clock.fixed(Instant.ofEpochMilli(NOW), ZoneOffset.UTC),
            Context.Parameters.of(null, "test.token", 15, 3), null, ignored -> mock(Discord.class));

    @AfterEach
    void closeServices() {
        context.streamingService().close();
        context.notificationService().close();
        clearInvocations(BINANCE.connector);
    }

    @Test
    void scheduledCheckDispatchesADueReminderFromTheVirtualExchange() {
        long id = context.transactional(tx -> {
            tx.userSettingsDao().addSettings(user());
            return tx.alertsDao().addAlert(new RemainderAlert(NEW_ALERT_ID, DISCORD, USER, PRIVATE_MESSAGES,
                    START, NOW, PAIR, "Reminder", NOW, NO_DATE, (short) 0, (short) 8));
        });

        context.alertsWatcher().checkAlerts();

        var alert = context.transactional(tx -> tx.alertsDao().getAlert(DISCORD, id)).orElseThrow();
        assertEquals(-1, alert.repeat);
        assertEquals(NOW, alert.lastTrigger);
        assertEquals(1, context.transactional(tx -> tx.notificationsDao().getNewNotifications(10)).size());
    }

    @Test
    void reconnectGapIsReplayedOnceBeforeDuplicateLiveCandlesAdvanceTheCheckpoint() {
        var first = candle(START, 100);
        var missed = candle(START + ONE_MINUTE_MILLIS, 200);
        var live = candle(START + 2 * ONE_MINUTE_MILLIS, 100);
        var exchangePair = ExchangePair.of(BINANCE, PAIR);
        long id = context.transactional(tx -> {
            tx.userSettingsDao().addSettings(user());
            tx.lastCandlesticksDao().setLastCandlestick(BINANCE.shortName, PAIR, first);
            return tx.alertsDao().addAlert(new RangeAlert(NEW_ALERT_ID, DISCORD, USER, PRIVATE_MESSAGES,
                    START, START, BINANCE.shortName, PAIR, "Hit from the missed minute",
                    195, (byte) 0, 205, (byte) 0, NO_DATE, NO_DATE, NO_DATE, 0L, (byte) 0, (short) 0, (short) 8));
        });
        var connector = BINANCE.connector;
        when(connector.kLinesBetween(PAIR, first.closeTime() + 1, live.openTime() - 1))
                .thenReturn(List.of(first, missed, missed, live));

        var firstPriceBuffer = MutableDecimal.empty();
        var secondPriceBuffer = MutableDecimal.empty();
        context.matchingService().processClosedCandles(exchangePair, List.of(live, live), firstPriceBuffer, secondPriceBuffer);
        context.matchingService().processClosedCandles(exchangePair, List.of(live), firstPriceBuffer, secondPriceBuffer);

        assertEquals(live.closeTime(), context.transactional(tx -> tx.lastCandlesticksDao()
                .getLastCandlestickCloseTime(BINANCE.shortName, PAIR)).orElseThrow());
        assertEquals(NOW, context.transactional(tx -> tx.alertsDao().getAlert(DISCORD, id)).orElseThrow().lastTrigger);
        assertEquals(1, context.transactional(tx -> tx.notificationsDao().getNewNotifications(10)).size());
        verify(connector).kLinesBetween(PAIR, first.closeTime() + 1, live.openTime() - 1);
    }

    @Test
    void candleClosedInsideRangeStillTriggersWhenDeliveredAfterRangeEnd() {
        var previous = candle(START, 100);
        var finalCandle = candle(START + ONE_MINUTE_MILLIS, 200);
        var exchangePair = ExchangePair.of(BINANCE, PAIR);
        long id = context.transactional(tx -> {
            tx.userSettingsDao().addSettings(user());
            tx.lastCandlesticksDao().setLastCandlestick(BINANCE.shortName, PAIR, previous);
            return tx.alertsDao().addAlert(new RangeAlert(NEW_ALERT_ID, DISCORD, USER, PRIVATE_MESSAGES,
                    START, START, BINANCE.shortName, PAIR, "Closed before the deadline",
                    195, (byte) 0, 205, (byte) 0, START, finalCandle.closeTime() + 1,
                    NO_DATE, 0L, (byte) 0, (short) 0, (short) 8));
        });

        context.matchingService().processClosedCandles(exchangePair, List.of(finalCandle),
                MutableDecimal.empty(), MutableDecimal.empty());

        assertEquals(NOW, context.transactional(tx -> tx.alertsDao().getAlert(DISCORD, id)).orElseThrow().lastTrigger);
        assertEquals(1, context.transactional(tx -> tx.notificationsDao().getNewNotifications(10)).size());
    }

    @Test
    void incompleteBackfillKeepsTheCheckpointForRetry() {
        var first = candle(START, 100);
        var missed = candle(START + ONE_MINUTE_MILLIS, 200);
        var live = candle(START + 3 * ONE_MINUTE_MILLIS, 100);
        var exchangePair = ExchangePair.of(BINANCE, PAIR);
        context.transaction(tx -> tx.lastCandlesticksDao().setLastCandlestick(BINANCE.shortName, PAIR, first));
        when(BINANCE.connector.kLinesBetween(PAIR, first.closeTime() + 1, live.openTime() - 1))
                .thenReturn(List.of(missed));

        var firstBuffer = MutableDecimal.empty();
        var secondBuffer = MutableDecimal.empty();
        assertThrows(IllegalStateException.class, () -> context.matchingService()
                .processClosedCandles(exchangePair, List.of(live), firstBuffer, secondBuffer));
        assertEquals(first.closeTime(), context.transactional(tx -> tx.lastCandlesticksDao()
                .getLastCandlestickCloseTime(BINANCE.shortName, PAIR)).orElseThrow());
    }

    @Test
    void failedSubscriptionCanBeRetriedAndAnInactivePairIsUnsubscribed() {
        var service = context.streamingService();
        var pair = ExchangePair.of(BINANCE, PAIR);
        var connector = BINANCE.connector;
        doThrow(new IllegalStateException("offline")).doNothing()
                .when(connector).subscribeStreams(eq(service), anyMap());

        service.subscribeStreams(List.of(pair));
        service.subscribeStreams(List.of(pair));
        service.subscribeStreams(List.of(pair));

        verify(connector, times(2)).subscribeStreams(eq(service), anyMap());
        verify(connector).unSubscribeStreams(service, List.of(PAIR));

        service.synchronizeStreams(Set::of);
        verify(connector, times(2)).unSubscribeStreams(service, List.of(PAIR));
        service.renewConnection(BINANCE, Set.of(PAIR));
        verify(connector, times(2)).subscribeStreams(eq(service), anyMap());
    }

    private static KLine candle(long openTime, long value) {
        var candle = KLine.empty();
        candle.openTime(openTime);
        candle.closeTime(openTime + ONE_MINUTE_MILLIS - 1);
        candle.openValue(value);
        candle.highValue(value);
        candle.lowValue(value);
        candle.closeValue(value);
        return candle;
    }

    private static UserSettings user() {
        return UserSettings.ofDiscordUser(USER, UserSettings.DEFAULT_LOCALE, UserSettings.DEFAULT_TIMEZONE, NOW);
    }
}
