package org.sbot.entities.alerts;

import net.dv8tion.jda.api.entities.MessageEmbed;
import org.junit.jupiter.api.Test;
import org.sbot.entities.chart.DatedPrice;
import org.sbot.entities.chart.KLineTest;
import org.sbot.utils.Dates;
import org.sbot.utils.MutableDecimal;

import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.sbot.entities.alerts.Alert.*;
import static org.sbot.entities.alerts.Alert.Type.trend;
import static org.sbot.entities.alerts.AlertTest.*;
import static org.sbot.services.matching.MatchingService.MatchingAlert.MatchingStatus.*;
import static org.sbot.utils.Dates.*;
import static org.sbot.utils.MutableDecimal.ImmutableDecimal.ZERO;
import static org.sbot.utils.MutableDecimalTest.ONE;
import static org.sbot.utils.MutableDecimalParser.parse;

class TrendAlertTest {

    static TrendAlert createTestTrendAlert() {
        return new TrendAlert(NEW_ALERT_ID, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), TEST_FROM_DATE, TEST_EXCHANGE, TEST_PAIR, TEST_MESSAGE,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_TO_DATE, TEST_LAST_TRIGGER,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS);
    }

    @Test
    void constructor() {
        TrendAlert alert = createTestTrendAlert();
        assertEquals(trend, alert.type);
    }

    @Test
    void constructorCheck() {
        assertDoesNotThrow(() -> new TrendAlert(NEW_ALERT_ID, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), TEST_FROM_DATE, TEST_EXCHANGE, TEST_PAIR, TEST_MESSAGE,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_TO_DATE, TEST_LAST_TRIGGER,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS));
        assertDoesNotThrow(() -> new TrendAlert(NEW_ALERT_ID, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), NO_DATE, TEST_EXCHANGE, TEST_PAIR, TEST_MESSAGE,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_TO_DATE, TEST_LAST_TRIGGER,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS));
        // clientType not null
        assertThrows(NullPointerException.class, () -> new TrendAlert(NEW_ALERT_ID, null, TEST_USER_ID, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), TEST_FROM_DATE, TEST_EXCHANGE, TEST_PAIR, TEST_MESSAGE,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_TO_DATE, TEST_LAST_TRIGGER,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS));
        // positive prices
        assertThrows(IllegalArgumentException.class, () -> new TrendAlert(NEW_ALERT_ID, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), TEST_FROM_DATE, TEST_EXCHANGE, TEST_PAIR, TEST_MESSAGE,
                -TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_TO_DATE, TEST_LAST_TRIGGER,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS));
        assertThrows(IllegalArgumentException.class, () -> new TrendAlert(NEW_ALERT_ID, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), TEST_FROM_DATE, TEST_EXCHANGE, TEST_PAIR, TEST_MESSAGE,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, -TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_TO_DATE, TEST_LAST_TRIGGER,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS));
        // dates not null
        assertThrows(IllegalArgumentException.class, () -> new TrendAlert(NEW_ALERT_ID, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), TEST_FROM_DATE, TEST_EXCHANGE, TEST_PAIR, TEST_MESSAGE,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, NO_DATE, TEST_TO_DATE, NO_DATE,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS));
        assertThrows(IllegalArgumentException.class, () -> new TrendAlert(NEW_ALERT_ID, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), TEST_FROM_DATE, TEST_EXCHANGE, TEST_PAIR, TEST_MESSAGE,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, NO_DATE, NO_DATE,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS));
        // same dates
        assertThrows(IllegalArgumentException.class, () -> new TrendAlert(NEW_ALERT_ID, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), TEST_FROM_DATE, TEST_EXCHANGE, TEST_PAIR, TEST_MESSAGE,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_FROM_DATE, TEST_LAST_TRIGGER,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS));
        // from date after to date
        assertThrows(IllegalArgumentException.class, () -> new TrendAlert(NEW_ALERT_ID, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), TEST_FROM_DATE, TEST_EXCHANGE, TEST_PAIR, TEST_MESSAGE,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_TO_DATE, TEST_FROM_DATE, TEST_LAST_TRIGGER,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS));
    }

    @Test
    void build() {
        TrendAlert alert = createTestTrendAlert();

        assertNotNull(alert.build(NEW_ALERT_ID, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), TEST_FROM_DATE, TEST_EXCHANGE, TEST_PAIR, TEST_MESSAGE,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_TO_DATE, NO_DATE,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS));
    }

    @Test
    void interpolatesFractionalPricesAtMillisecondResolution() {
        var alert = createTestTrendAlert();
        long start = alert.fromDate;
        alert = (TrendAlert) alert.withToDate(start + 1_000)
                .withFromPrice(parse("0.012")).withToPrice(parse("0.046"));

        assertEquals(parse("0.012"), TrendAlert.trendPriceAt(start, alert));
        assertEquals(parse("0.029"), TrendAlert.trendPriceAt(start + 500, alert));
        assertEquals(parse("0.0375"), TrendAlert.trendPriceAt(start + 750, alert));
        assertEquals(parse("0.046"), TrendAlert.trendPriceAt(start + 1_000, alert));
        assertEquals(parse("0.063"), TrendAlert.trendPriceAt(start + 1_500, alert));
        assertEquals(ZERO, TrendAlert.trendPriceAt(start - 500, alert));
    }

    @Test
    void matchesHorizontalLinesAndDetectsMargin() {
        var alert = (TrendAlert) createTestTrendAlert().withFromPrice(parse("2")).withToPrice(parse("2"));
        long start = alert.fromDate;
        var low = MutableDecimal.empty();
        var high = MutableDecimal.empty();
        var hit = KLineTest.of(start, start + 250, 2, 2, 2, 2);
        var miss = KLineTest.of(start, start + 250, 3, 3, 3, 3);

        assertEquals(MATCHED, alert.match(List.of(hit), null, low, high).status());
        assertEquals(NOT_MATCHING, ((TrendAlert) alert.withMargin(ZERO))
                .match(List.of(miss), null, low, high).status());
        assertEquals(MARGIN, ((TrendAlert) alert.withMargin(ONE))
                .match(List.of(miss), null, low, high).status());
        assertEquals(NOT_MATCHING, ((TrendAlert) alert.withListeningDateRepeat(NO_DATE, alert.repeat))
                .match(List.of(hit), null, low, high).status());
    }

    @Test
    void comparesPricesOnBothSidesOfAStreamingGapAgainstTheirOwnTrend() {
        var alert = createTestTrendAlert();
        long start = alert.fromDate;
        alert = (TrendAlert) alert.withToDate(start + 1_000)
                .withFromPrice(parse("2")).withToPrice(parse("6")).withMargin(ZERO);
        var low = MutableDecimal.empty();
        var high = MutableDecimal.empty();
        var previous = KLineTest.of(start, start + 100, 3, 3, 3, 3);
        var current = KLineTest.of(start + 750, start + 1_000, 3, 3, 3, 3);

        assertEquals(NOT_MATCHING, alert.match(List.of(current), null, low, high).status());
        assertEquals(MATCHED, alert.match(List.of(current), previous, low, high).status());
        assertEquals(NOT_MATCHING, ((TrendAlert) alert.withListeningDateRepeat(start + 500, alert.repeat))
                .match(List.of(current), previous, low, high).status());
    }

    @Test
    void asMessage() {
        var now = TEST_FROM_DATE;
        Alert alert = createTestTrendAlert().withId(() -> 456L);
        long closeTime = Dates.parse(Locale.US, UTC, mock(), "01/01/2000-00:03");
        DatedPrice previousClose = new DatedPrice(ONE, closeTime);

        assertThrows(NullPointerException.class, () -> alert.asMessage(null, null, now));
        assertThrows(IllegalArgumentException.class, () -> alert.asMessage(mock(), null, NO_DATE));

        var embed = alert.asMessage(MATCHED, null, now);
        String message = embed.getDescriptionBuilder().toString();
        assertNotNull(message);
        assertTrue(message.startsWith("<@" + alert.userId + ">"));
        assertTrue(message.contains("trend"));
        assertTrue(message.contains(alert.exchange));
        assertTrue(message.contains(alert.pair));
        assertTrue(message.contains(String.valueOf(alert.id)));
        assertTrue(embed.getFields().stream().map(MessageEmbed.Field::getName).anyMatch("from price"::equals));
        assertTrue(embed.getFields().stream().map(MessageEmbed.Field::getName).anyMatch("to price"::equals));
        assertTrue(embed.getFields().stream().map(MessageEmbed.Field::getName).anyMatch("from date"::equals));
        assertTrue(embed.getFields().stream().map(MessageEmbed.Field::getName).anyMatch("to date"::equals));
        assertTrue(embed.getFields().stream().map(MessageEmbed.Field::getName).anyMatch("created"::equals));
        assertTrue(embed.getFields().stream().map(MessageEmbed.Field::getValue).anyMatch(v -> v.contains(Dates.formatDiscord(alert.fromDate))));
        assertTrue(embed.getFields().stream().map(MessageEmbed.Field::getValue).anyMatch(v -> v.contains(Dates.formatDiscordRelative(alert.fromDate))));
        assertTrue(embed.getFields().stream().map(MessageEmbed.Field::getValue).anyMatch(v -> v.contains(Dates.formatDiscord(alert.toDate))));
        assertTrue(embed.getFields().stream().map(MessageEmbed.Field::getValue).anyMatch(v -> v.contains(Dates.formatDiscordRelative(alert.toDate))));
        assertTrue(embed.getFields().stream().map(MessageEmbed.Field::getValue).anyMatch(Dates.formatDiscordRelative(alert.creationDate)::equals));
        assertFalse(message.contains(alert.message));
        assertFalse(message.contains("threshold"));
        // with candlestick
        assertNotEquals(message, alert.asMessage(MATCHED, previousClose, now).getDescriptionBuilder().toString());
        assertTrue(alert.asMessage(MATCHED, previousClose, now).getDescriptionBuilder().toString().contains("" + closeTime / 1000));
        assertTrue(alert.asMessage(MATCHED, previousClose, now).getDescriptionBuilder().toString().contains("close"));
        // disabled
        assertFalse(message.contains(DISABLED));
        assertFalse(message.contains("SNOOZE"));
        assertFalse(message.contains(Dates.formatDiscordRelative(alert.lastTrigger)));
        assertFalse(alert.withListeningDateRepeat(NO_DATE, (short) -1)
                .asMessage(MATCHED, previousClose, now).getDescriptionBuilder().toString().contains(DISABLED));
        assertFalse(alert.withListeningDateRepeat(NO_DATE, (short) -1)
                .asMessage(MATCHED, previousClose, now).getDescriptionBuilder().toString().contains("SNOOZE until"));

        // MARGIN
        assertNotEquals(message, alert.asMessage(MARGIN, null, now).getDescriptionBuilder().toString());
        embed = alert.asMessage(MARGIN, null, now);
        message = embed.getDescriptionBuilder().toString();
        assertNotNull(message);
        assertTrue(message.startsWith("<@" + alert.userId + ">"));
        assertTrue(message.contains("trend"));
        assertTrue(message.contains(alert.exchange));
        assertTrue(message.contains(alert.pair));
        assertTrue(message.contains(String.valueOf(alert.id)));
        assertTrue(embed.getFields().stream().map(MessageEmbed.Field::getName).anyMatch("from price"::equals));
        assertTrue(embed.getFields().stream().map(MessageEmbed.Field::getName).anyMatch("to price"::equals));
        assertTrue(embed.getFields().stream().map(MessageEmbed.Field::getName).anyMatch("from date"::equals));
        assertTrue(embed.getFields().stream().map(MessageEmbed.Field::getName).anyMatch("to date"::equals));
        assertTrue(embed.getFields().stream().map(MessageEmbed.Field::getName).anyMatch("created"::equals));
        assertTrue(embed.getFields().stream().map(MessageEmbed.Field::getValue).anyMatch(v -> v.contains(Dates.formatDiscord(alert.fromDate))));
        assertTrue(embed.getFields().stream().map(MessageEmbed.Field::getValue).anyMatch(v -> v.contains(Dates.formatDiscordRelative(alert.fromDate))));
        assertTrue(embed.getFields().stream().map(MessageEmbed.Field::getValue).anyMatch(v -> v.contains(Dates.formatDiscord(alert.toDate))));
        assertTrue(embed.getFields().stream().map(MessageEmbed.Field::getValue).anyMatch(v -> v.contains(Dates.formatDiscordRelative(alert.toDate))));
        assertTrue(embed.getFields().stream().map(MessageEmbed.Field::getValue).anyMatch(Dates.formatDiscordRelative(alert.creationDate)::equals));
        assertFalse(message.contains(alert.message));
        assertTrue(message.contains("threshold"));
        // with candlestick
        assertNotEquals(message, alert.asMessage(MARGIN, previousClose, now));
        assertTrue(alert.asMessage(MARGIN, previousClose, now).getDescriptionBuilder().toString().contains("" + closeTime / 1000));
        // disabled
        assertFalse(message.contains(DISABLED));
        assertFalse(message.contains("SNOOZE"));
        assertFalse(message.contains(Dates.formatDiscordRelative(alert.lastTrigger)));
        assertFalse(alert.withListeningDateRepeat(NO_DATE, (short) 0)
                .asMessage(MARGIN, previousClose, now).getDescriptionBuilder().toString().contains(DISABLED));
        assertFalse(alert.withListeningDateRepeat(NO_DATE, (short) 0)
                .asMessage(MARGIN, previousClose, now).getDescriptionBuilder().toString().contains(DISABLED));

        // NOT MATCHING
        embed = alert.asMessage(NOT_MATCHING, null, now);
        message = embed.getDescriptionBuilder().toString();
        assertNotNull(message);
        assertTrue(message.startsWith("Trend Alert set by"));
        assertTrue(message.contains(alert.exchange));
        assertTrue(message.contains(alert.pair));
        assertTrue(message.contains(String.valueOf(alert.id)));
        assertTrue(embed.getFields().stream().map(MessageEmbed.Field::getName).anyMatch("from price"::equals));
        assertTrue(embed.getFields().stream().map(MessageEmbed.Field::getName).anyMatch("to price"::equals));
        assertTrue(embed.getFields().stream().map(MessageEmbed.Field::getName).anyMatch("from date"::equals));
        assertTrue(embed.getFields().stream().map(MessageEmbed.Field::getName).anyMatch("to date"::equals));
        assertTrue(embed.getFields().stream().map(MessageEmbed.Field::getName).anyMatch("created"::equals));
        assertTrue(embed.getFields().stream().map(MessageEmbed.Field::getValue).anyMatch(v -> v.contains(Dates.formatDiscord(alert.fromDate))));
        assertTrue(embed.getFields().stream().map(MessageEmbed.Field::getValue).anyMatch(v -> v.contains(Dates.formatDiscordRelative(alert.fromDate))));
        assertTrue(embed.getFields().stream().map(MessageEmbed.Field::getValue).anyMatch(v -> v.contains(Dates.formatDiscord(alert.toDate))));
        assertTrue(embed.getFields().stream().map(MessageEmbed.Field::getValue).anyMatch(v -> v.contains(Dates.formatDiscordRelative(alert.toDate))));
        assertTrue(embed.getFields().stream().map(MessageEmbed.Field::getValue).anyMatch(Dates.formatDiscordRelative(alert.creationDate)::equals));
        assertFalse(message.contains(alert.message));
        assertFalse(message.contains("threshold"));
        // with candlestick
        assertEquals(message, alert.asMessage(NOT_MATCHING, previousClose, now).getDescriptionBuilder().toString());
        assertFalse(alert.asMessage(NOT_MATCHING, previousClose, now).getDescriptionBuilder().toString().contains("" + closeTime / 1000));
        // disabled
        assertFalse(message.contains(DISABLED));
        assertFalse(message.contains("SNOOZE"));
        assertTrue(message.contains(Dates.formatDiscordRelative(alert.lastTrigger)));
        assertTrue(alert.withListeningDateRepeat(NO_DATE, alert.repeat)
                .asMessage(NOT_MATCHING, previousClose, now).getDescriptionBuilder().toString().contains(DISABLED));
        assertFalse(alert.withListeningDateRepeat(plusMinutes(now, 1L), (short) 1).asMessage(NOT_MATCHING, previousClose, now).getDescriptionBuilder().toString().contains(DISABLED));
        assertFalse(alert.withListeningDateRepeat(plusMinutes(now, 1L), (short) 1).asMessage(NOT_MATCHING, previousClose, TEST_TO_DATE).getDescriptionBuilder().toString().contains("deleted"));
        assertTrue(alert.withListeningDateRepeat(plusMinutes(now, 1L), (short) 1).asMessage(NOT_MATCHING, previousClose, plusMinutes(TEST_TO_DATE, 13L)).getDescriptionBuilder().toString().contains("deleted"));
        assertTrue(alert.withListeningDateRepeat(plusSeconds(plusMinutes(now, 1L), 1L), (short) 1).asMessage(NOT_MATCHING, previousClose, now).getDescriptionBuilder().toString().contains("SNOOZE"));
        assertTrue(alert.withListeningDateRepeat(plusSeconds(plusMinutes(now, 1L), 1L), (short) 1).asMessage(NOT_MATCHING, previousClose, now).getDescriptionBuilder().toString().contains("" + plusSeconds(plusMinutes(now, 1L), 1L) / 1000));
        assertTrue(alert.withListeningDateRepeat(plusSeconds(plusMinutes(now, 1L), 3L), (short) 1).asMessage(NOT_MATCHING, previousClose, now).getDescriptionBuilder().toString().contains("" + plusSeconds(plusMinutes(now, 1L), 3L) / 1000));
        assertTrue(alert.withListeningDateRepeat(plusSeconds(plusMinutes(now, 25L), 1L), (short) 1).asMessage(NOT_MATCHING, previousClose, now).getDescriptionBuilder().toString().contains("" + plusSeconds(plusMinutes(now, 25L), 1L) / 1000));
        assertTrue(alert.withListeningDateRepeat(plusSeconds(plusHours(now, 1L), 1L), (short) 1).asMessage(NOT_MATCHING, previousClose, now).getDescriptionBuilder().toString().contains("" + plusSeconds(plusHours(now, 1L), 1L) / 1000));
    }
}