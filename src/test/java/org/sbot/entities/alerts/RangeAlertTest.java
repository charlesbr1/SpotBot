package org.sbot.entities.alerts;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.MessageEmbed.Field;
import org.junit.jupiter.api.Test;
import org.sbot.entities.chart.DatedPrice;
import org.sbot.entities.chart.KLine;
import org.sbot.entities.chart.KLineTest;
import org.sbot.utils.Dates;
import org.sbot.utils.MutableDecimal;

import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.sbot.entities.alerts.Alert.*;
import static org.sbot.entities.alerts.Alert.Type.range;
import static org.sbot.entities.alerts.AlertTest.*;
import static org.sbot.entities.alerts.RemainderAlert.REMAINDER_DEFAULT_REPEAT;
import static org.sbot.services.matching.MatchingService.MatchingAlert.MatchingStatus.*;
import static org.sbot.utils.Dates.*;
import static org.sbot.utils.DatesTest.nowUtc;
import static org.sbot.utils.MutableDecimal.ImmutableDecimal.ZERO;
import static org.sbot.utils.MutableDecimalTest.ONE;
import static org.sbot.utils.MutableDecimalTest.TWO;

public class RangeAlertTest {

    public static RangeAlert createTestRangeAlert() {
        return new RangeAlert(NEW_ALERT_ID, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), TEST_FROM_DATE, TEST_EXCHANGE, TEST_PAIR, TEST_MESSAGE,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_TO_DATE, TEST_LAST_TRIGGER,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS);
    }

    @Test
    void constructor() {
        RangeAlert alert = createTestRangeAlert();
        assertEquals(range, alert.type);
    }

    @Test
    void constructorCheck() {
        assertDoesNotThrow(() -> new RangeAlert(NEW_ALERT_ID, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), TEST_FROM_DATE, TEST_EXCHANGE, TEST_PAIR, TEST_MESSAGE,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_TO_DATE, TEST_LAST_TRIGGER,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS));
        assertDoesNotThrow(() -> new RangeAlert(NEW_ALERT_ID, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), NO_DATE, TEST_EXCHANGE, TEST_PAIR, TEST_MESSAGE,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_TO_DATE, TEST_LAST_TRIGGER,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS));
        // clientType not null
        assertThrows(NullPointerException.class, () -> new RangeAlert(NEW_ALERT_ID, null, TEST_USER_ID, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), TEST_FROM_DATE, TEST_EXCHANGE, TEST_PAIR, TEST_MESSAGE,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_TO_DATE, TEST_LAST_TRIGGER,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS));
        // null dates ok
        assertDoesNotThrow(() -> new RangeAlert(NEW_ALERT_ID, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), TEST_FROM_DATE, TEST_EXCHANGE, TEST_PAIR, TEST_MESSAGE,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, NO_DATE, NO_DATE, NO_DATE,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS));
        // from date after to date
        assertThrows(IllegalArgumentException.class, () -> new RangeAlert(NEW_ALERT_ID, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), TEST_FROM_DATE, TEST_EXCHANGE, TEST_PAIR, TEST_MESSAGE,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_TO_DATE, TEST_FROM_DATE, TEST_LAST_TRIGGER,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS));
        // same dates
        assertThrows(IllegalArgumentException.class, () -> new RangeAlert(NEW_ALERT_ID, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), TEST_FROM_DATE, TEST_EXCHANGE, TEST_PAIR, TEST_MESSAGE,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_FROM_DATE, TEST_LAST_TRIGGER,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS));
        // same from and to price
        assertDoesNotThrow(() -> new RangeAlert(NEW_ALERT_ID, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), TEST_FROM_DATE, TEST_EXCHANGE, TEST_PAIR, TEST_MESSAGE,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_TO_DATE, TEST_LAST_TRIGGER,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS));
        // from price above to price
        assertThrows(IllegalArgumentException.class, () -> new RangeAlert(NEW_ALERT_ID, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), TEST_FROM_DATE, TEST_EXCHANGE, TEST_PAIR, TEST_MESSAGE,
                TEST_FROM_PRICE + 1, TEST_FROM_PRICE_SCALE, TEST_FROM_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_TO_DATE, TEST_LAST_TRIGGER,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS));
        // positive prices
        assertThrows(IllegalArgumentException.class, () -> new RangeAlert(NEW_ALERT_ID, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), TEST_FROM_DATE, TEST_EXCHANGE, TEST_PAIR, TEST_MESSAGE,
                -TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_TO_DATE, TEST_LAST_TRIGGER,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS));
        assertThrows(IllegalArgumentException.class, () -> new RangeAlert(NEW_ALERT_ID, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), TEST_FROM_DATE, TEST_EXCHANGE, TEST_PAIR, TEST_MESSAGE,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, -TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_TO_DATE, TEST_LAST_TRIGGER,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS));
    }

    @Test
    void build() {
        RangeAlert alert = createTestRangeAlert();

        assertNotNull(alert.build(NEW_ALERT_ID, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), TEST_FROM_DATE, TEST_EXCHANGE, TEST_PAIR, TEST_MESSAGE,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_TO_DATE, NO_DATE,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS));

        assertThrows(IllegalArgumentException.class, () -> alert.build(NEW_ALERT_ID, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), TEST_FROM_DATE, TEST_EXCHANGE, TEST_PAIR, TEST_MESSAGE,
                -1L, TEST_FROM_PRICE_SCALE, 0L, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_TO_DATE, TEST_LAST_TRIGGER,
                MARGIN_DISABLED, TEST_MARGIN_SCALE, REMAINDER_DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS));
    }

    @Test
    void match() {
        var pb1 = MutableDecimal.empty();
        var pb2 = MutableDecimal.empty();
        assertThrows(NullPointerException.class, () -> createTestRangeAlert().match(null, mock(), pb1, pb2));
        assertThrows(NullPointerException.class, () -> createTestRangeAlert().match(mock(), mock(), pb1, null));
        assertThrows(NullPointerException.class, () -> createTestRangeAlert().match(mock(), mock(), null, pb2));

        RangeAlert alert = createTestRangeAlert();
        assertEquals(alert, alert.match(Collections.emptyList(), null, pb1, pb2).alert());
        assertEquals(NOT_MATCHING, alert.match(Collections.emptyList(), null, pb1, pb2).status());

        // previousCandlestick null
        // datesInLimits true, priceInRange true -> MATCHED
        alert = (RangeAlert) alert.withFromDate(NO_DATE).withToDate(NO_DATE); // ensure datesInLimits true
        alert = (RangeAlert) alert.withFromPrice(ONE).withToPrice(TWO).withMargin(ZERO);
        long now = nowUtc();

        var kLine = KLineTest.of(now, now, 1L, 1L, 2L, 1L);
        assertEquals(MATCHED, alert.match(List.of(kLine), null, pb1, pb2).status());
        assertNotNull(alert.match(List.of(kLine), null, pb1, pb2).matchingKLine());

        var kLine2 = KLineTest.of(now, plusMinutes(now, 1L), 2L, 2L, 10L, 2L);
        assertEquals(MATCHED, alert.match(List.of(kLine2), null, pb1, pb2).status());
        assertNotNull(alert.match(List.of(kLine2), null, pb1, pb2).matchingKLine());

        var kLine3 = KLineTest.of(minusMinutes(now, 2L), minusMinutes(now, 1L), 10L, 10L, 10L, 3L);
        assertEquals(NOT_MATCHING, alert.match(List.of(kLine3), null, pb1, pb2).status());
        assertNull(alert.match(List.of(kLine3), null, pb1, pb2).matchingKLine());

        assertEquals(kLine, alert.match(List.of(kLine, kLine3, kLine2), null, pb1, pb2).matchingKLine());
        assertEquals(kLine, alert.match(List.of(kLine3, kLine, kLine2), null, pb1, pb2).matchingKLine());
        assertEquals(kLine2, alert.match(List.of(kLine3, kLine2), null, pb1, pb2).matchingKLine());

        // test newer candlestick, should ignore candlestick with same closeTime
        kLine3 = KLineTest.of(now, now, 10L, 10L, 10L, 3L);
        assertEquals(kLine2, alert.match(List.of(kLine3, kLine, kLine2), null, pb1, pb2).matchingKLine());
        kLine2 = KLineTest.of(now, now, 2L, 2L, 10L, 2L);
        assertEquals(NOT_MATCHING, alert.match(List.of(kLine3, kLine, kLine2), null, pb1, pb2).status());
        assertNull(alert.match(List.of(kLine3, kLine, kLine2), null, pb1, pb2).matchingKLine());

        // previousCandlestick null
        // datesInLimits true, priceInRange true, listeningDate < openTime -> NOT_MATCHED
        kLine = KLineTest.of(alert.listeningDate, now, 1L, 1L, 2L, 1L);
        assertEquals(MATCHED, alert.match(List.of(kLine), null, pb1, pb2).status());
        kLine = KLineTest.of(plusMinutes(alert.listeningDate, 3L), now, 1L, 1L, 2L, 1L);
        assertEquals(MATCHED, alert.match(List.of(kLine), null, pb1, pb2).status());
        kLine = KLineTest.of(plusSeconds(alert.listeningDate, -1L), now, 1L, 1L, 2L, 1L);
        assertEquals(NOT_MATCHING, alert.match(List.of(kLine), null, pb1, pb2).status());
        kLine = KLineTest.of(minusMinutes(alert.listeningDate, 3L), now, 1L, 1L, 2L, 1L);
        assertEquals(NOT_MATCHING, alert.match(List.of(kLine), null, pb1, pb2).status());

        // datesInLimits true, priceInRange false, priceCrossedRange true -> MATCHED
        alert = (RangeAlert) alert.withFromDate(NO_DATE).withToDate(NO_DATE); // ensure datesInLimits true
        alert = (RangeAlert) alert.withToPrice(MutableDecimal.of(6L, (byte) 0)).withFromPrice(MutableDecimal.of(5L, (byte) 0)).withMargin(ZERO);

        kLine = KLineTest.of(now, now, 7L, 7L, 8L, 7L);
        kLine2 = KLineTest.of(now, plusMinutes(now, 1L), 3L, 4L, 4L, 3L);
        assertEquals(NOT_MATCHING, alert.match(List.of(kLine), null, pb1, pb2).status());
        assertEquals(NOT_MATCHING, alert.match(List.of(kLine2), null, pb1, pb2).status());
        assertNull(alert.match(List.of(kLine), null, pb1, pb2).matchingKLine());
        assertNull(alert.match(List.of(kLine2), null, pb1, pb2).matchingKLine());
        assertEquals(MATCHED, alert.match(List.of(kLine, kLine2), null, pb1, pb2).status());
        assertNotNull(alert.match(List.of(kLine, kLine2), null, pb1, pb2).matchingKLine());

        assertEquals(NOT_MATCHING, alert.match(List.of(kLine2, kLine), null, pb1, pb2).status());
        assertNull(alert.match(List.of(kLine2, kLine), null, pb1, pb2).matchingKLine());
        kLine2 = KLineTest.of(minusMinutes(now, 2L), minusMinutes(now, 1L), 3L, 4L, 4L, 3L);
        assertEquals(MATCHED, alert.match(List.of(kLine2, kLine), null, pb1, pb2).status());
        assertNotNull(alert.match(List.of(kLine2, kLine), null, pb1, pb2).matchingKLine());


        // datesInLimits true, priceInRange false, priceCrossedRange false  margin false -> NOT_MATCHED
        alert = (RangeAlert) alert.withFromDate(NO_DATE).withToDate(NO_DATE); // ensure datesInLimits true
        alert = (RangeAlert) alert.withFromPrice(MutableDecimal.of(3L, (byte) 0)).withToPrice(MutableDecimal.of(4L, (byte) 0)).withMargin(ZERO);
        kLine = KLineTest.of(now, now, 7L, 7L, 8L, 7L);
        assertEquals(NOT_MATCHING, alert.match(List.of(kLine), null, pb1, pb2).status());
        assertNull(alert.match(List.of(kLine), null, pb1, pb2).matchingKLine());
        alert = (RangeAlert) alert.withMargin(TWO);
        assertEquals(NOT_MATCHING, alert.match(List.of(kLine), null, pb1, pb2).status());
        assertNull(alert.match(List.of(kLine), null, pb1, pb2).matchingKLine());

        // datesInLimits true, priceInRange false, priceCrossedRange false  margin true -> MARGIN
        alert = (RangeAlert) alert.withMargin(MutableDecimal.of(3L, (byte) 0));
        assertEquals(MARGIN, alert.match(List.of(kLine), null, pb1, pb2).status());
        assertNotNull(alert.match(List.of(kLine), null, pb1, pb2).matchingKLine());

        alert = (RangeAlert) alert.withMargin(ZERO);
        kLine = KLineTest.of(now, now, 1L, 1L, 2L, 1L);
        assertEquals(NOT_MATCHING, alert.match(List.of(kLine), null, pb1, pb2).status());
        assertNull(alert.match(List.of(kLine), null, pb1, pb2).matchingKLine());
        alert = (RangeAlert) alert.withMargin(TWO);
        assertEquals(MARGIN, alert.match(List.of(kLine), null, pb1, pb2).status());
        assertNotNull(alert.match(List.of(kLine), null, pb1, pb2).matchingKLine());

        // datesInLimits false, priceInRange true -> NOT_MATCHED
        alert = (RangeAlert) alert.withFromDate(NO_DATE).withToDate(NO_DATE); // ensure datesInLimits true
        alert = (RangeAlert) alert.withFromPrice(ONE).withToPrice(TWO).withMargin(ZERO);
        kLine = KLineTest.of(now, now, 1L, 1L, 2L, 1L);
        assertEquals(MATCHED, alert.match(List.of(kLine), null, pb1, pb2).status());
        assertNotNull(alert.match(List.of(kLine), null, pb1, pb2).matchingKLine());
        alert = (RangeAlert) alert.withFromDate(minusMinutes(now, 1L));
        assertEquals(MATCHED, alert.match(List.of(kLine), null, pb1, pb2).status());
        assertNotNull(alert.match(List.of(kLine), null, pb1, pb2).matchingKLine());
        alert = (RangeAlert) alert.withFromDate(plusMinutes(now, 1L)); // ensure datesInLimits false
        assertEquals(NOT_MATCHING, alert.match(List.of(kLine), null, pb1, pb2).status());
        assertNull(alert.match(List.of(kLine), null, pb1, pb2).matchingKLine());
        alert = (RangeAlert) alert.withFromDate(plusHours(now, 1L));
        assertEquals(NOT_MATCHING, alert.match(List.of(kLine), null, pb1, pb2).status());
        assertNull(alert.match(List.of(kLine), null, pb1, pb2).matchingKLine());
        alert = (RangeAlert) alert.withFromDate(NO_DATE).withToDate(now);
        assertEquals(NOT_MATCHING, alert.match(List.of(kLine), null, pb1, pb2).status());
        alert = (RangeAlert) alert.withToDate(plusSeconds(now, 1L));
        assertEquals(MATCHED, alert.match(List.of(kLine), null, pb1, pb2).status());
        assertNotNull(alert.match(List.of(kLine), null, pb1, pb2).matchingKLine());
        alert = (RangeAlert) alert.withToDate(plusMinutes(now, 1L));
        assertEquals(MATCHED, alert.match(List.of(kLine), null, pb1, pb2).status());
        assertNotNull(alert.match(List.of(kLine), null, pb1, pb2).matchingKLine());
        alert = (RangeAlert) alert.withToDate(minusMinutes(now, 1L));
        assertEquals(NOT_MATCHING, alert.match(List.of(kLine), null, pb1, pb2).status());
        assertNull(alert.match(List.of(kLine), null, pb1, pb2).matchingKLine());
        alert = (RangeAlert) alert.withToDate(plusHours(now, -1L));
        assertEquals(NOT_MATCHING, alert.match(List.of(kLine), null, pb1, pb2).status());
        assertNull(alert.match(List.of(kLine), null, pb1, pb2).matchingKLine());

        // datesInLimits false, priceInRange false, priceCrossedRange true -> NOT_MATCHED
        alert = (RangeAlert) alert.withFromDate(NO_DATE).withToDate(NO_DATE); // ensure datesInLimits true
        alert = (RangeAlert) alert.withToPrice(MutableDecimal.of(6L, (byte) 0)).withFromPrice(MutableDecimal.of(5L, (byte) 0)).withMargin(ZERO);
        kLine = KLineTest.of(now, now, 7L, 7L, 8L, 7L);
        kLine2 = KLineTest.of(now, plusMinutes(now, 1L), 3L, 4L, 4L, 3L);
        assertEquals(MATCHED, alert.match(List.of(kLine, kLine2), null, pb1, pb2).status());
        assertNotNull(alert.match(List.of(kLine, kLine2), null, pb1, pb2).matchingKLine());
        alert = (RangeAlert) alert.withFromDate(plusMinutes(now, 2L)); // ensure datesInLimits false
        assertEquals(NOT_MATCHING, alert.match(List.of(kLine, kLine2), null, pb1, pb2).status());
        assertNull(alert.match(List.of(kLine, kLine2), null, pb1, pb2).matchingKLine());
        alert = (RangeAlert) alert.withFromDate(NO_DATE).withToDate(plusSeconds(plusMinutes(now, 1L), 1L));
        assertEquals(MATCHED, alert.match(List.of(kLine, kLine2), null, pb1, pb2).status());
        assertNotNull(alert.match(List.of(kLine, kLine2), null, pb1, pb2).matchingKLine());
        alert = (RangeAlert) alert.withToDate(now);
        assertEquals(NOT_MATCHING, alert.match(List.of(kLine, kLine2), null, pb1, pb2).status());
        assertNull(alert.match(List.of(kLine, kLine2), null, pb1, pb2).matchingKLine());

        // datesInLimits false, priceInRange false, priceCrossedRange false  margin true -> NOT_MATCHED
        alert = (RangeAlert) alert.withFromDate(NO_DATE).withToDate(NO_DATE); // ensure datesInLimits true
        alert = (RangeAlert) alert.withFromPrice(MutableDecimal.of(3L, (byte) 0)).withToPrice(MutableDecimal.of(4L, (byte) 0));
        kLine = KLineTest.of(now, now, 7L, 7L, 8L, 7L);
        alert = (RangeAlert) alert.withMargin(MutableDecimal.of(3L, (byte) 0));
        assertEquals(MARGIN, alert.match(List.of(kLine), null, pb1, pb2).status());
        assertNotNull(alert.match(List.of(kLine), null, pb1, pb2).matchingKLine());
        alert = (RangeAlert) alert.withFromDate(plusMinutes(now, 1L));
        assertEquals(NOT_MATCHING, alert.match(List.of(kLine), null, pb1, pb2).status());
        assertNull(alert.match(List.of(kLine), null, pb1, pb2).matchingKLine());
        alert = (RangeAlert) alert.withFromDate(NO_DATE).withToDate(minusMinutes(now, 1L));
        assertEquals(NOT_MATCHING, alert.match(List.of(kLine), null, pb1, pb2).status());
        assertNull(alert.match(List.of(kLine), null, pb1, pb2).matchingKLine());

        // previousCandlestick provided
        // datesInLimits true, priceInRange true -> MATCHED
        alert = (RangeAlert) alert.withFromDate(NO_DATE).withToDate(NO_DATE); // ensure datesInLimits true
        alert = (RangeAlert) alert.withFromPrice(ONE).withToPrice(TWO).withMargin(ZERO);
        kLine = KLineTest.of(now, now, 1L, 1L, 2L, 1L);
        assertEquals(MATCHED, alert.match(List.of(kLine), null, pb1, pb2).status());
        KLine previousKLine = KLineTest.of(now, now, 1L, 1L, 2L, 1L);
        assertEquals(NOT_MATCHING, alert.match(List.of(kLine), previousKLine, pb1, pb2).status());
        previousKLine = KLineTest.of(minusMinutes(now, 2L), minusMinutes(now, 1L), 1L, 1L, 2L, 1L);
        assertEquals(MATCHED, alert.match(List.of(kLine), previousKLine, pb1, pb2).status());

        // previousCandlestick provided
        // datesInLimits true, priceInRange false, priceCrossedRange true -> MATCHED
        alert = (RangeAlert) alert.withFromDate(NO_DATE).withToDate(NO_DATE); // ensure datesInLimits true
        alert = (RangeAlert) alert.withToPrice(MutableDecimal.of(6L, (byte) 0)).withFromPrice(MutableDecimal.of(5L, (byte) 0)).withMargin(ZERO);

        kLine = KLineTest.of(now, now, 7L, 7L, 8L, 7L);
        kLine2 = KLineTest.of(now, plusMinutes(now, 1L), 3L, 4L, 4L, 3L);
        assertEquals(MATCHED, alert.match(List.of(kLine, kLine2), null, pb1, pb2).status());
        previousKLine = KLineTest.of(now, plusMinutes(now, 3L), 1L, 1L, 2L, 1L);
        assertEquals(NOT_MATCHING, alert.match(List.of(kLine, kLine2), previousKLine, pb1, pb2).status());
        previousKLine = KLineTest.of(minusMinutes(now, 2L), minusMinutes(now, 1L), 1L, 1L, 2L, 1L);
        assertEquals(MATCHED, alert.match(List.of(kLine, kLine2), previousKLine, pb1, pb2).status());

        // previousCandlestick with openTime before listeningDate
        // datesInLimits true, priceInRange false, priceCrossedRange true -> MATCHED
        kLine2 = kLine;
        previousKLine = KLineTest.of(alert.listeningDate, minusMinutes(now, 1L), 1L, 1L, 2L, 1L);
        assertEquals(MATCHED, alert.match(List.of(kLine, kLine2), previousKLine, pb1, pb2).status());
        assertEquals(MATCHED, alert.match(List.of(kLine), previousKLine, pb1, pb2).status());
        previousKLine = KLineTest.of(plusSeconds(alert.listeningDate, -1L), minusMinutes(now, 1L), 1L, 1L, 2L, 1L);
        assertEquals(NOT_MATCHING, alert.match(List.of(kLine, kLine2), previousKLine, pb1, pb2).status());
        assertEquals(NOT_MATCHING, alert.match(List.of(kLine), previousKLine, pb1, pb2).status());
        previousKLine = KLineTest.of(minusMinutes(alert.listeningDate, 1L), minusMinutes(now, 1L), 1L, 1L, 2L, 1L);
        assertEquals(NOT_MATCHING, alert.match(List.of(kLine, kLine2), previousKLine, pb1, pb2).status());
        assertEquals(NOT_MATCHING, alert.match(List.of(kLine), previousKLine, pb1, pb2).status());
        previousKLine = KLineTest.of(plusMinutes(alert.listeningDate, 1L), minusMinutes(now, 1L), 1L, 1L, 2L, 1L);
        assertEquals(MATCHED, alert.match(List.of(kLine, kLine2), previousKLine, pb1, pb2).status());
        assertEquals(MATCHED, alert.match(List.of(kLine), previousKLine, pb1, pb2).status());

        // previousCandlestick provided
        // datesInLimits true, priceInRange false, priceCrossedRange false  margin true -> MARGIN
        alert = (RangeAlert) alert.withFromPrice(MutableDecimal.of(3L, (byte) 0)).withToPrice(MutableDecimal.of(4L, (byte) 0));
        alert = (RangeAlert) alert.withMargin(MutableDecimal.of(3L, (byte) 0));
        kLine = KLineTest.of(now, now, 1L, 1L, 1L, 1L);
        assertEquals(MARGIN, alert.match(List.of(kLine), null, pb1, pb2).status());
        previousKLine = KLineTest.of(now, plusMinutes(now, 1L), 1L, 1L, 2L, 1L);
        assertEquals(NOT_MATCHING, alert.match(List.of(kLine), previousKLine, pb1, pb2).status());
        previousKLine = KLineTest.of(minusMinutes(now, 2L), minusMinutes(now, 1L), 1L, 1L, 2L, 1L);
        assertEquals(MARGIN, alert.match(List.of(kLine), previousKLine, pb1, pb2).status());

        // datesInLimits true, priceInRange false, margin true, listeningDate < openTime -> NOT_MATCHED
        kLine = KLineTest.of(alert.listeningDate, now, 1L, 1L, 1L, 1L);
        assertEquals(MARGIN, alert.match(List.of(kLine), previousKLine, pb1, pb2).status());
        assertEquals(MARGIN, alert.match(List.of(kLine), null, pb1, pb2).status());
        kLine = KLineTest.of(plusMinutes(alert.listeningDate, 3L), now, 1L, 1L, 1L, 1L);
        assertEquals(MARGIN, alert.match(List.of(kLine), previousKLine, pb1, pb2).status());
        kLine = KLineTest.of(plusSeconds(alert.listeningDate, -1L), now, 1L, 1L, 1L, 1L);
        assertEquals(NOT_MATCHING, alert.match(List.of(kLine), previousKLine, pb1, pb2).status());
        assertEquals(NOT_MATCHING, alert.match(List.of(kLine), null, pb1, pb2).status());
        kLine = KLineTest.of(minusMinutes(alert.listeningDate, 3L), now, 1L, 1L, 1L, 1L);
        assertEquals(NOT_MATCHING, alert.match(List.of(kLine), previousKLine, pb1, pb2).status());
    }

    @Test
    void datesInLimits() {
        long closeTime = nowUtc();
        var kLine = KLineTest.of(minusMinutes(nowUtc(), 1L), closeTime, 2L, 2L, 10L, 1L);

        assertTrue(RangeAlert.datesInLimits(kLine, NO_DATE, NO_DATE));

        // close is before from date
        assertTrue(RangeAlert.datesInLimits(kLine, closeTime, NO_DATE));
        assertTrue(RangeAlert.datesInLimits(kLine, minusMinutes(closeTime, 1L), NO_DATE));
        assertFalse(RangeAlert.datesInLimits(kLine, plusMinutes(closeTime, 1L), NO_DATE));

        // close is strictly after to date
        assertFalse(RangeAlert.datesInLimits(kLine, NO_DATE, closeTime));
        assertTrue(RangeAlert.datesInLimits(kLine, NO_DATE, plusSeconds(closeTime, 1L)));
        assertTrue(RangeAlert.datesInLimits(kLine, NO_DATE, plusMinutes(closeTime, 1L)));
        assertFalse(RangeAlert.datesInLimits(kLine, NO_DATE, minusMinutes(nowUtc(), 1)));

        // close is between from and to date
        assertFalse(RangeAlert.datesInLimits(kLine, closeTime, closeTime));
        assertTrue(RangeAlert.datesInLimits(kLine, closeTime, plusSeconds(closeTime, 1L)));
        assertTrue(RangeAlert.datesInLimits(kLine, minusMinutes(closeTime, 1L), plusMinutes(closeTime, 1L)));
    }

    @Test
    void priceInRange() {
        var low = MutableDecimal.of(30L, (byte) 0);
        var high = MutableDecimal.of(40L, (byte) 0);
        var openClose = MutableDecimal.of(35L, (byte) 0);

        var kLine = KLineTest.of(
                nowUtc(), plusHours(nowUtc(), 1L),
                openClose.mantissa(), openClose.mantissa(),
                high.mantissa(), low.mantissa());

        assertThrows(IllegalArgumentException.class, () -> RangeAlert.priceInRange(null, null, null, 0L, (byte) 0));
        assertThrows(NullPointerException.class, () -> RangeAlert.priceInRange(kLine, low, null, 0L, (byte) 0));
        assertThrows(NullPointerException.class, () -> RangeAlert.priceInRange(kLine, null, high, 0L, (byte) 0));
        assertThrows(NullPointerException.class, () -> RangeAlert.priceInRange(null, low, high, 0L, (byte) 0));
        assertThrows(IllegalArgumentException.class, () -> RangeAlert.priceInRange(kLine, high, high, 0L, (byte) 0));
        assertThrows(IllegalArgumentException.class, () -> RangeAlert.priceInRange(kLine, low, low, 0L, (byte) 0));

        // prices in range
        var fromPrice = MutableDecimal.of(low.mantissa(), low.exp());
        var toPrice = MutableDecimal.of(high.mantissa(), high.exp());
        assertTrue(RangeAlert.priceInRange(kLine, fromPrice, toPrice, 0L, (byte) 0));
        assertTrue(RangeAlert.priceInRange(kLine, fromPrice, toPrice, 1000L, (byte) 0));

        // prices inner range
        fromPrice.subtractRounded(1L, (byte) 0);
        toPrice.addExact(1L, (byte) 0);
        assertTrue(RangeAlert.priceInRange(kLine, fromPrice, toPrice, 0L, (byte) 0));
        assertTrue(RangeAlert.priceInRange(kLine, fromPrice, toPrice, 1000L, (byte) 0));

        // prices over range
        fromPrice = MutableDecimal.of(low.mantissa(), low.exp());
        fromPrice.addExact(1L, (byte) 0);
        toPrice = MutableDecimal.of(high.mantissa(), high.exp());
        toPrice.subtractRounded(1L, (byte) 0);
        assertTrue(RangeAlert.priceInRange(kLine, fromPrice, toPrice, 0L, (byte) 0));
        assertTrue(RangeAlert.priceInRange(kLine, fromPrice, toPrice, 1000L, (byte) 0));

        // low price out of range
        fromPrice = MutableDecimal.of(low.mantissa(), low.exp());
        fromPrice.addExact(1L, (byte) 0);
        toPrice = MutableDecimal.of(high.mantissa(), high.exp());
        toPrice.addExact(1L, (byte) 0);
        assertTrue(RangeAlert.priceInRange(kLine, fromPrice, toPrice, 0L, (byte) 0));
        assertTrue(RangeAlert.priceInRange(kLine, fromPrice, toPrice, 1000L, (byte) 0));

        // high price out of range
        fromPrice = MutableDecimal.of(low.mantissa(), low.exp());
        fromPrice.subtractRounded(1L, (byte) 0);
        toPrice = MutableDecimal.of(high.mantissa(), high.exp());
        toPrice.subtractRounded(1L, (byte) 0);
        assertTrue(RangeAlert.priceInRange(kLine, fromPrice, toPrice, 0L, (byte) 0));
        assertTrue(RangeAlert.priceInRange(kLine, fromPrice, toPrice, 1000L, (byte) 0));

        // low and high price below range
        fromPrice = MutableDecimal.of(high.mantissa(), high.exp());
        fromPrice.addExact(10L, (byte) 0);
        toPrice = MutableDecimal.of(fromPrice.mantissa(), fromPrice.exp());
        toPrice.addExact(10L, (byte) 0);
        assertFalse(RangeAlert.priceInRange(kLine, fromPrice, toPrice, 0L, (byte) 0));
        assertFalse(RangeAlert.priceInRange(kLine, fromPrice, toPrice, 9L, (byte) 0));
        // low and high price below range with enough margin
        assertTrue(RangeAlert.priceInRange(kLine, fromPrice, toPrice, 10L, (byte) 0));
        assertTrue(RangeAlert.priceInRange(kLine, fromPrice, toPrice, 1000L, (byte) 0));

        // low and high price above range
        toPrice = MutableDecimal.of(low.mantissa(), low.exp());
        toPrice.subtractRounded(10L, (byte) 0);
        fromPrice = MutableDecimal.of(toPrice.mantissa(), toPrice.exp());
        fromPrice.subtractRounded(10L, (byte) 0);
        assertFalse(RangeAlert.priceInRange(kLine, fromPrice, toPrice, 0L, (byte) 0));
        assertFalse(RangeAlert.priceInRange(kLine, fromPrice, toPrice, 9L, (byte) 0));
        // low and high price above range with enough margin
        assertTrue(RangeAlert.priceInRange(kLine, fromPrice, toPrice, 10L, (byte) 0));
        assertTrue(RangeAlert.priceInRange(kLine, fromPrice, toPrice, 1000L, (byte) 0));

        // line range
        fromPrice.set(low.mantissa(), low.exp());
        toPrice.set(low.mantissa(), low.exp());
        assertTrue(RangeAlert.priceInRange(kLine, fromPrice, toPrice, 0L, (byte) 0));
        fromPrice = MutableDecimal.of(low.mantissa(), low.exp());
        fromPrice.addExact(1L, (byte) 0); // in range
        toPrice.set(fromPrice.mantissa(), fromPrice.exp());
        assertTrue(RangeAlert.priceInRange(kLine, fromPrice, toPrice, 0L, (byte) 0));
        fromPrice = MutableDecimal.of(low.mantissa(), low.exp());
        fromPrice.subtractRounded(1L, (byte) 0); // above range
        toPrice.set(fromPrice.mantissa(), fromPrice.exp());
        assertFalse(RangeAlert.priceInRange(kLine, fromPrice, toPrice, 0L, (byte) 0));
        assertTrue(RangeAlert.priceInRange(kLine, fromPrice, toPrice, 1L, (byte) 0));

        toPrice.set(high.mantissa(), high.exp());
        fromPrice.set(toPrice.mantissa(), toPrice.exp());
        assertTrue(RangeAlert.priceInRange(kLine, fromPrice, toPrice, 0L, (byte) 0));
        toPrice = MutableDecimal.of(high.mantissa(), high.exp());
        toPrice.subtractRounded(1L, (byte) 0); // in range
        fromPrice.set(toPrice.mantissa(), toPrice.exp());
        assertTrue(RangeAlert.priceInRange(kLine, fromPrice, toPrice, 0L, (byte) 0));
        toPrice = MutableDecimal.of(high.mantissa(), high.exp());
        toPrice.addExact(1L, (byte) 0); // below range
        fromPrice.set(toPrice.mantissa(), toPrice.exp());
        assertFalse(RangeAlert.priceInRange(kLine, fromPrice, toPrice, 0L, (byte) 0));
        assertTrue(RangeAlert.priceInRange(kLine, fromPrice, toPrice, 1L, (byte) 0));
    }

    @Test
    void priceCrossedRange() {

        var fromPrice = MutableDecimal.of(30L, (byte) 0);
        var fromPriceCopy = MutableDecimal.of(30L, (byte) 0);
        var toPrice = MutableDecimal.of(35L, (byte) 0);
        var toPriceCopy = MutableDecimal.of(35L, (byte) 0);

        Function<Long, KLine> newKLine = price -> KLineTest.of(
                nowUtc(), plusHours(nowUtc(), 1L),
                price + 1L, price + 1L,
                price + 10L, price);

        assertFalse(RangeAlert.priceCrossedRange(null, null, null, null));

        // prices are above the range
        KLine current = newKLine.apply(toPrice.mantissa() + 10L);
        KLine previous = newKLine.apply(toPrice.mantissa() + 2L);
        assertFalse(RangeAlert.priceCrossedRange(current, fromPrice, toPrice, previous));
        assertFalse(RangeAlert.priceCrossedRange(current, toPrice, toPriceCopy, previous));

        // prices are above the range since previous candlestick
        current = newKLine.apply(toPrice.mantissa() + 10L);
        previous = newKLine.apply(toPrice.mantissa());
        assertFalse(RangeAlert.priceCrossedRange(current, fromPrice, toPrice, previous));
        assertFalse(RangeAlert.priceCrossedRange(current, toPrice, toPriceCopy, previous));

        // prices crossed up the range since previous candlestick
        current = newKLine.apply(toPrice.mantissa() + 10L);
        previous = newKLine.apply(toPrice.mantissa() - 1L);
        assertTrue(RangeAlert.priceCrossedRange(current, fromPrice, toPrice, previous));
        assertTrue(RangeAlert.priceCrossedRange(current, toPrice, toPriceCopy, previous));
        assertFalse(RangeAlert.priceCrossedRange(current, fromPrice, toPrice, null));
        assertFalse(RangeAlert.priceCrossedRange(current, toPrice, toPriceCopy, null));

        newKLine = price -> KLineTest.of(
                nowUtc(), plusHours(nowUtc(), 1L),
                price + 1, price + 1,
                price, price - 10);

        // prices are below the range
        current = newKLine.apply(fromPrice.mantissa() - 10L);
        previous = newKLine.apply(fromPrice.mantissa() - 2L);
        assertFalse(RangeAlert.priceCrossedRange(current, fromPrice, toPrice, previous));
        assertFalse(RangeAlert.priceCrossedRange(current, fromPrice, fromPriceCopy, previous));

        // prices are below the range since previous candlestick
        current = newKLine.apply(fromPrice.mantissa() - 10L);
        previous = newKLine.apply(fromPrice.mantissa());
        assertFalse(RangeAlert.priceCrossedRange(current, fromPrice, toPrice, previous));
        assertFalse(RangeAlert.priceCrossedRange(current, fromPrice, fromPriceCopy, previous));

        // prices crossed down the range since previous candlestick
        current = newKLine.apply(fromPrice.mantissa() - 10L);
        previous = newKLine.apply(fromPrice.mantissa() + 1L);
        assertTrue(RangeAlert.priceCrossedRange(current, fromPrice, toPrice, previous));
        assertTrue(RangeAlert.priceCrossedRange(current, fromPrice, fromPriceCopy, previous));
        assertFalse(RangeAlert.priceCrossedRange(current, fromPrice, toPrice, null));
        assertFalse(RangeAlert.priceCrossedRange(current, fromPrice, fromPriceCopy, null));
    }

    @Test
    void asMessage() {
        var now = TEST_FROM_DATE;
        Alert alert = createTestRangeAlert().withId(() -> 456L);
        long closeTime = Dates.parse(Locale.US, null, mock(), "01/01/2000-00:03");
        DatedPrice previousClose = new DatedPrice(ONE, closeTime);

        assertThrows(NullPointerException.class, () -> alert.asMessage(null, null, now));
        assertThrows(IllegalArgumentException.class, () -> alert.asMessage(mock(), null, NO_DATE));

        EmbedBuilder embed = alert.asMessage(MATCHED, null, now);
        assertNotNull(embed);
        String message = embed.getDescriptionBuilder().toString();
        assertTrue(message.startsWith("<@" + alert.userId + ">"));
        assertTrue(message.contains("range"));
        assertTrue(message.contains(alert.exchange));
        assertTrue(message.contains(alert.pair));
        assertTrue(message.contains(String.valueOf(alert.id)));
        assertTrue(embed.getFields().stream().map(Field::getName).anyMatch("low"::equals));
        assertTrue(embed.getFields().stream().map(Field::getName).anyMatch("high"::equals));
        assertTrue(embed.getFields().stream().map(Field::getName).anyMatch("created"::equals));
        assertTrue(embed.getFields().stream().map(Field::getValue).anyMatch(Dates.formatDiscordRelative(alert.creationDate)::equals));
        assertFalse(message.contains(alert.message));
        assertFalse(message.contains("threshold"));
        // with candlestick
        assertNotEquals(message, alert.asMessage(MATCHED, previousClose, now).getDescriptionBuilder().toString());
        assertTrue(alert.asMessage(MATCHED, previousClose, now).getDescriptionBuilder().toString().contains("close"));
        assertTrue(alert.asMessage(MATCHED, previousClose, now).getDescriptionBuilder().toString().contains("" + closeTime / 1000));
        // disabled
        assertFalse(message.contains(DISABLED));
        assertFalse(message.contains(Dates.formatDiscordRelative(alert.lastTrigger)));
        assertFalse(alert.withListeningDateRepeat(NO_DATE, (short) 0)
                .asMessage(MATCHED, previousClose, now).getDescriptionBuilder().toString().contains(DISABLED));
        assertFalse(message.contains("SNOOZE until"));
        assertFalse(alert.withListeningDateRepeat(nowUtc(), (short) 2).asMessage(MATCHED, previousClose, now).getDescriptionBuilder().toString().contains(DISABLED));
        assertFalse(alert.withListeningDateRepeat(nowUtc(), (short) 2).asMessage(MATCHED, previousClose, now).getDescriptionBuilder().toString().contains("SNOOZE until"));
        // with dates
        assertTrue(embed.getFields().stream().map(Field::getName).anyMatch("from date"::equals));
        assertTrue(embed.getFields().stream().map(Field::getValue).anyMatch(v -> v.contains(Dates.formatDiscord(alert.fromDate))));
        assertTrue(embed.getFields().stream().map(Field::getValue).anyMatch(v -> v.contains(Dates.formatDiscordRelative(alert.fromDate))));
        assertTrue(alert.withFromDate(NO_DATE).asMessage(MATCHED, null, now)
                .getFields().stream().map(Field::getName).noneMatch("from date"::equals));

        assertTrue(embed.getFields().stream().map(Field::getName).anyMatch("to date"::equals));
        assertTrue(embed.getFields().stream().map(Field::getValue).anyMatch(v -> v.contains(Dates.formatDiscord(alert.toDate))));
        assertTrue(embed.getFields().stream().map(Field::getValue).anyMatch(v -> v.contains(Dates.formatDiscordRelative(alert.toDate))));
        assertTrue(alert.withToDate(NO_DATE).asMessage(MATCHED, null, now)
                .getFields().stream().map(Field::getName).noneMatch("to date"::equals));

        // MARGIN
        assertNotEquals(message, alert.asMessage(MARGIN, null, now));
        embed = alert.asMessage(MARGIN, null, now);
        message = embed.getDescriptionBuilder().toString();
        assertNotNull(message);
        assertTrue(message.startsWith("<@" + alert.userId + ">"));
        assertTrue(message.contains("range"));
        assertTrue(message.contains(alert.exchange));
        assertTrue(message.contains(alert.pair));
        assertTrue(message.contains(String.valueOf(alert.id)));
        assertTrue(embed.getFields().stream().map(Field::getName).anyMatch("from date"::equals));
        assertTrue(embed.getFields().stream().map(Field::getName).anyMatch("to date"::equals));
        assertTrue(embed.getFields().stream().map(Field::getName).anyMatch("created"::equals));
        assertTrue(embed.getFields().stream().map(MessageEmbed.Field::getValue).anyMatch(v -> v.contains(Dates.formatDiscord(alert.fromDate))));
        assertTrue(embed.getFields().stream().map(MessageEmbed.Field::getValue).anyMatch(v -> v.contains(Dates.formatDiscordRelative(alert.fromDate))));
        assertTrue(embed.getFields().stream().map(MessageEmbed.Field::getValue).anyMatch(v -> v.contains(Dates.formatDiscord(alert.toDate))));
        assertTrue(embed.getFields().stream().map(MessageEmbed.Field::getValue).anyMatch(v -> v.contains(Dates.formatDiscordRelative(alert.toDate))));
        assertTrue(embed.getFields().stream().map(MessageEmbed.Field::getValue).anyMatch(Dates.formatDiscordRelative(alert.creationDate)::equals));
        assertFalse(message.contains(alert.message));
        assertTrue(message.contains("threshold"));
        // with candlestick
        assertNotEquals(message, alert.asMessage(MARGIN, previousClose, now).getDescriptionBuilder().toString());
        assertTrue(alert.asMessage(MARGIN, previousClose, now).getDescriptionBuilder().toString().contains("" + closeTime / 1000));
        // disabled
        assertFalse(message.contains(DISABLED));
        assertFalse(message.contains(Dates.formatDiscordRelative(alert.lastTrigger)));
        assertFalse(alert.withListeningDateRepeat(NO_DATE, (short) -1)
                .asMessage(MARGIN, previousClose, now).getDescriptionBuilder().toString().contains(DISABLED));
        assertFalse(message.contains("SNOOZE until"));
        assertFalse(alert.withListeningDateRepeat(nowUtc(), (short) 2).asMessage(MARGIN, previousClose, now).getDescriptionBuilder().toString().contains(DISABLED));
        assertFalse(alert.withListeningDateRepeat(nowUtc(), (short) 2).asMessage(MARGIN, previousClose, now).getDescriptionBuilder().toString().contains("SNOOZE until"));
        // with dates
        assertTrue(embed.getFields().stream().map(Field::getName).anyMatch("from date"::equals));
        assertTrue(alert.withFromDate(NO_DATE).asMessage(MARGIN, null, now)
                .getFields().stream().map(Field::getName).noneMatch("from date"::equals));
        assertTrue(embed.getFields().stream().map(Field::getName).anyMatch("to date"::equals));
        assertTrue(alert.withToDate(NO_DATE).asMessage(MARGIN, null, now)
                .getFields().stream().map(Field::getName).noneMatch("to date"::equals));

        // NOT MATCHING
        embed = alert.asMessage(NOT_MATCHING, null, TEST_FROM_DATE);
        message = embed.getDescriptionBuilder().toString();
        assertNotNull(message);
        assertTrue(message.startsWith("Range Alert set by"));
        assertTrue(message.contains(alert.exchange));
        assertTrue(message.contains(alert.pair));
        assertTrue(message.contains(String.valueOf(alert.id)));
        assertTrue(embed.getFields().stream().map(Field::getName).anyMatch("from date"::equals));
        assertTrue(embed.getFields().stream().map(Field::getName).anyMatch("to date"::equals));
        assertTrue(embed.getFields().stream().map(MessageEmbed.Field::getName).anyMatch("created"::equals));
        assertTrue(embed.getFields().stream().map(MessageEmbed.Field::getValue).anyMatch(v -> v.contains(Dates.formatDiscord(alert.fromDate))));
        assertTrue(embed.getFields().stream().map(MessageEmbed.Field::getValue).anyMatch(v -> v.contains(Dates.formatDiscordRelative(alert.fromDate))));
        assertTrue(embed.getFields().stream().map(MessageEmbed.Field::getValue).anyMatch(v -> v.contains(Dates.formatDiscord(alert.toDate))));
        assertTrue(embed.getFields().stream().map(MessageEmbed.Field::getValue).anyMatch(v -> v.contains(Dates.formatDiscordRelative(alert.toDate))));
        assertTrue(embed.getFields().stream().map(MessageEmbed.Field::getValue).anyMatch(Dates.formatDiscordRelative(alert.creationDate)::equals));
        assertFalse(message.contains(alert.message));
        assertFalse(message.contains("threshold"));
        // with candlestick
        assertEquals(message, alert.asMessage(NOT_MATCHING, previousClose, TEST_FROM_DATE).getDescriptionBuilder().toString());
        assertFalse(alert.asMessage(NOT_MATCHING, previousClose, now).getDescriptionBuilder().toString().contains("" + closeTime / 1000));
        // disabled
        assertFalse(message.contains(DISABLED));
        assertTrue(message.contains(Dates.formatDiscordRelative(alert.lastTrigger)));
        assertTrue(alert.withListeningDateRepeat(NO_DATE, alert.repeat)
                .asMessage(NOT_MATCHING, previousClose, now).getDescriptionBuilder().toString().contains(DISABLED));
        assertTrue(alert.withListeningDateRepeat(NO_DATE, (short) 0)
                .asMessage(NOT_MATCHING, previousClose, now).getDescriptionBuilder().toString().contains(DISABLED));
        assertFalse(message.contains("SNOOZE"));

        assertFalse(alert.withListeningDateRepeat(plusMinutes(now, 1L), (short) 1).asMessage(NOT_MATCHING, previousClose, now).getDescriptionBuilder().toString().contains(DISABLED));
        assertFalse(alert.withListeningDateRepeat(plusMinutes(now, 1L), (short) 1).asMessage(NOT_MATCHING, previousClose, TEST_TO_DATE).getDescriptionBuilder().toString().contains("delete"));
        assertTrue(alert.withListeningDateRepeat(plusMinutes(now, 1L), (short) 1).asMessage(NOT_MATCHING, previousClose, plusMinutes(TEST_TO_DATE, 11L)).getDescriptionBuilder().toString().contains("delete"));
        assertTrue(alert.withListeningDateRepeat(plusSeconds(plusMinutes(now, 1L), 1L), (short) 1).asMessage(NOT_MATCHING, previousClose, now).getDescriptionBuilder().toString().contains("SNOOZE"));
        assertTrue(alert.withListeningDateRepeat(plusSeconds(plusMinutes(now, 1L), 1L), (short) 1).asMessage(NOT_MATCHING, previousClose, now).getDescriptionBuilder().toString().contains("" + plusSeconds(plusMinutes(now, 1L), 1L) / 1000));
        assertTrue(alert.withListeningDateRepeat(plusSeconds(plusMinutes(now, 1L), 3L), (short) 1).asMessage(NOT_MATCHING, previousClose, now).getDescriptionBuilder().toString().contains("" + plusSeconds(plusMinutes(now, 1L), 3L) / 1000));
        assertTrue(alert.withListeningDateRepeat(plusSeconds(plusMinutes(now, 25L), 1L), (short) 1).asMessage(NOT_MATCHING, previousClose, now).getDescriptionBuilder().toString().contains("" + plusSeconds(plusMinutes(now, 25L), 1L) / 1000));
        assertTrue(alert.withListeningDateRepeat(plusSeconds(plusHours(now, 1L), 1L), (short) 1).asMessage(NOT_MATCHING, previousClose, now).getDescriptionBuilder().toString().contains("" + plusSeconds(plusHours(now, 1L), 1L) / 1000));
        assertTrue(alert.withListeningDateRepeat(plusSeconds(plusMinutes(plusHours(now, 1L), 1L), 1L), (short) 1).asMessage(NOT_MATCHING, previousClose, now).getDescriptionBuilder().toString().contains("" + plusSeconds(plusMinutes(plusHours(now, 1L), 1L), 1L) / 1000));
        assertTrue(alert.withListeningDateRepeat(plusSeconds(plusMinutes(plusHours(now, 1L), 59L), 1L), (short) 1).asMessage(NOT_MATCHING, previousClose, now).getDescriptionBuilder().toString().contains("" + plusSeconds(plusMinutes(plusHours(now, 1L), 59L), 1L) / 1000));
        assertTrue(alert.withListeningDateRepeat(plusSeconds(plusHours(now, 3L), 1L), (short) 1).asMessage(NOT_MATCHING, previousClose, now).getDescriptionBuilder().toString().contains("" + plusSeconds(plusHours(now, 3L), 1L) / 1000));
        // with dates
        assertTrue(embed.getFields().stream().map(Field::getName).anyMatch("from date"::equals));
        assertTrue(alert.withFromDate(NO_DATE).asMessage(MARGIN, null, now)
                .getFields().stream().map(Field::getName).noneMatch("from date"::equals));
        assertTrue(embed.getFields().stream().map(Field::getName).anyMatch("to date"::equals));
        assertTrue(alert.withToDate(NO_DATE).asMessage(MARGIN, null, now)
                .getFields().stream().map(Field::getName).noneMatch("to date"::equals));
    }
}