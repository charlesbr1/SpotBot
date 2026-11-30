package org.sbot.entities.alerts;

import net.dv8tion.jda.api.EmbedBuilder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.sbot.entities.chart.DatedPrice;
import org.sbot.entities.chart.KLine;
import org.sbot.entities.chart.KLineTest;
import org.sbot.exchanges.Exchange;
import org.sbot.services.matching.MatchingService.MatchingAlert.MatchingStatus;
import org.sbot.utils.Dates;
import org.sbot.utils.MutableDecimal;
import org.sbot.utils.MutableDecimalParser;

import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.sbot.entities.alerts.Alert.*;
import static org.sbot.entities.alerts.Alert.Type.*;
import static org.sbot.entities.alerts.ClientType.DISCORD;
import static org.sbot.entities.alerts.RangeAlertTest.createTestRangeAlert;
import static org.sbot.entities.alerts.RemainderAlertTest.createTestRemainderAlert;
import static org.sbot.entities.alerts.TrendAlertTest.createTestTrendAlert;
import static org.sbot.services.dao.AlertsDaoTest.assertDeepEquals;
import static org.sbot.services.matching.MatchingService.MatchingAlert.MatchingStatus.NOT_MATCHING;
import static org.sbot.utils.Dates.*;
import static org.sbot.utils.DatesTest.nowUtc;
import static org.sbot.utils.MutableDecimal.ImmutableDecimal.ZERO;
import static org.sbot.utils.MutableDecimalTest.ONE;

public class AlertTest {

    public static final Type TEST_TYPE = Type.range;
    public static final ClientType TEST_CLIENT_TYPE = DISCORD;
    public static final long TEST_USER_ID = 1234L;
    public static final long TEST_SERVER_ID = 4321L;
    public static final String TEST_EXCHANGE = Exchange.BINANCE.shortName;
    public static final String TEST_PAIR = "btc/usd";
    public static final String TEST_MESSAGE = "test message";
    public static final long TEST_FROM_PRICE = 10L;
    public static final byte TEST_FROM_PRICE_SCALE = (byte) 0;
    public static final long TEST_TO_PRICE = 20L;
    public static final byte TEST_TO_PRICE_SCALE = (byte) 0;
    public static final long TEST_FROM_DATE = Dates.parse(Locale.US, null, Clock.systemUTC(), "01/01/2000-20:00");
    public static final long TEST_TO_DATE = plusHours(TEST_FROM_DATE, 24L);
    public static final long TEST_LAST_TRIGGER = plusHours(TEST_FROM_DATE, 1L);
    public static final long TEST_MARGIN = 10L;
    public static final byte TEST_MARGIN_SCALE = (byte) 0;


    private static final class TestAlert extends Alert {

        TestAlert(long id, @NotNull Type type, @NotNull ClientType clientType, long userId, long serverId, long creationDate, long listeningDate,
                  @NotNull String exchange, @NotNull String pair, @NotNull String message,
                  long fromPrice, byte fromPriceScale, long toPrice, byte toPriceScale,
                  long fromDate, long toDate, long lastTrigger,
                  long margin, byte marginScale, short repeat, short snooze) {
            super(id, type, clientType, userId, serverId, creationDate, listeningDate, exchange, pair, message, fromPrice, fromPriceScale, toPrice, toPriceScale, fromDate, toDate, lastTrigger, margin, marginScale, repeat, snooze);
        }
        @NotNull
        @Override
        protected TestAlert build(long id, @NotNull ClientType clientType, long userId, long serverId, long creationDate, long listeningDate, @NotNull String exchange, @NotNull String pair, @NotNull String message, long fromPrice, byte fromPriceScale, long toPrice, byte toPriceScale,
                                  long fromDate, long toDate, long lastTrigger,
                                  long margin, byte marginScale, short repeat, short snooze) {
            return new TestAlert(id, type, clientType, userId, serverId, creationDate, listeningDate, exchange, pair, message, fromPrice, fromPriceScale, toPrice, toPriceScale, fromDate, toDate, lastTrigger, margin, marginScale, repeat, snooze);
        }

        @NotNull
        @Override
        public EmbedBuilder asMessage(@NotNull MatchingStatus matchingStatus, @Nullable DatedPrice previousClose, long now) {
            return new EmbedBuilder().setDescription("TestAlert{" +
                    "id=" + id +
                    ", type=" + type +
                    ", clientType=" + clientType +
                    ", userId=" + userId +
                    ", serverId=" + serverId +
                    ", exchange='" + exchange + '\'' +
                    ", pair='" + pair + '\'' +
                    ", message='" + message + '\'' +
                    ", fromPrice=" + fromPrice +
                    ", toPrice=" + toPrice +
                    ", fromDate=" + fromDate +
                    ", toDate=" + toDate +
                    ", lastTrigger=" + lastTrigger +
                    ", margin=" + margin +
                    ", repeat=" + repeat +
                    ", snooze=" + snooze +
                    ", now=" + now +
                    ", status =" + matchingStatus.name() + '}');
        }
    }

    public static Alert createTestAlert() {
        return new TestAlert(NEW_ALERT_ID, TEST_TYPE, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), TEST_FROM_DATE, TEST_EXCHANGE, TEST_PAIR, TEST_MESSAGE,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_TO_DATE, TEST_LAST_TRIGGER,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS);
    }

    public static Alert createTestAlertWithCreationDate(long creationDate) {
        return new TestAlert(NEW_ALERT_ID, TEST_TYPE, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, creationDate, creationDate, TEST_EXCHANGE, TEST_PAIR, TEST_MESSAGE,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_TO_DATE, creationDate,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS);
    }

    public static Alert createTestAlertWithType(Type type) {
        return new TestAlert(NEW_ALERT_ID, type, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), TEST_FROM_DATE, TEST_EXCHANGE, TEST_PAIR, TEST_MESSAGE,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_TO_DATE, TEST_LAST_TRIGGER,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS);
    }

    public static Alert createTestAlertWithUserId(long userId) {
        return new TestAlert(NEW_ALERT_ID, TEST_TYPE, TEST_CLIENT_TYPE, userId, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), TEST_FROM_DATE, TEST_EXCHANGE, TEST_PAIR, TEST_MESSAGE,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_TO_DATE, TEST_LAST_TRIGGER,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS);
    }

    public static Alert createTestAlertWithUserIdAndPair(long userId, String pair) {
        return new TestAlert(NEW_ALERT_ID, TEST_TYPE, TEST_CLIENT_TYPE, userId, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), TEST_FROM_DATE, TEST_EXCHANGE, pair, TEST_MESSAGE,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_TO_DATE, TEST_LAST_TRIGGER,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS);
    }

    public static Alert createTestAlertWithUserIdAndPairType(long userId, String pair, @NotNull Type type) {
        return new TestAlert(NEW_ALERT_ID, type, TEST_CLIENT_TYPE, userId, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), TEST_FROM_DATE, TEST_EXCHANGE, pair, TEST_MESSAGE,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_TO_DATE, TEST_LAST_TRIGGER,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS);
    }

    public static Alert createTestAlertWithExchangeAndPairAndType(String exchange, String pair, Type type) {
        return new TestAlert(NEW_ALERT_ID, type, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), TEST_FROM_DATE, exchange, pair, TEST_MESSAGE,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_TO_DATE, TEST_LAST_TRIGGER,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS);
    }

    @Test
    void constructor() {
        Alert alert = createTestAlert();

        assertEquals(NEW_ALERT_ID, alert.id);
        assertEquals(NEW_ALERT_ID, alert.getId());
        assertEquals(TEST_TYPE, alert.type);
        assertEquals(TEST_CLIENT_TYPE, alert.clientType);
        assertEquals(TEST_USER_ID, alert.userId);
        assertEquals(TEST_USER_ID, alert.getUserId());
        assertEquals(TEST_SERVER_ID, alert.serverId);
        assertEquals(minusMinutes(TEST_FROM_DATE, 1L), alert.creationDate);
        assertEquals(TEST_FROM_DATE, alert.listeningDate);
        assertEquals(TEST_EXCHANGE, alert.exchange);
        assertEquals(TEST_EXCHANGE, alert.getExchange());
        assertNotEquals(TEST_PAIR, alert.pair);
        assertEquals(TEST_PAIR.toUpperCase(), alert.pair);
        assertEquals(TEST_PAIR.toUpperCase(), alert.getPair());
        assertEquals(TEST_MESSAGE, alert.message);
        assertEquals(TEST_MESSAGE, alert.getMessage());
        assertEquals(TEST_FROM_PRICE, alert.fromPrice);
        assertEquals(TEST_TO_PRICE, alert.toPrice);
        assertEquals(TEST_FROM_DATE, alert.fromDate);
        assertEquals(TEST_TO_DATE, alert.toDate);
        assertEquals(TEST_LAST_TRIGGER, alert.lastTrigger);
        assertEquals(TEST_MARGIN, alert.margin);
        assertEquals(DEFAULT_REPEAT, alert.repeat);
        assertEquals(DEFAULT_SNOOZE_HOURS, alert.snooze);
    }

    @Test
    void constructorCheck() {
        assertDoesNotThrow(() -> new TestAlert(NEW_ALERT_ID, TEST_TYPE, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), TEST_FROM_DATE, TEST_EXCHANGE, TEST_PAIR, TEST_MESSAGE,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_TO_DATE, TEST_LAST_TRIGGER,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS));
        assertDoesNotThrow(() -> new TestAlert(NEW_ALERT_ID, TEST_TYPE, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), 0L, TEST_EXCHANGE, TEST_PAIR, TEST_MESSAGE,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_TO_DATE, TEST_LAST_TRIGGER,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS));
        // type not null
        assertThrows(NullPointerException.class, () -> new TestAlert(NEW_ALERT_ID, null, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), TEST_FROM_DATE, TEST_EXCHANGE, TEST_PAIR, TEST_MESSAGE,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_TO_DATE, TEST_LAST_TRIGGER,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS));
        // client type not null
        assertThrows(NullPointerException.class, () -> new TestAlert(NEW_ALERT_ID, TEST_TYPE, null, TEST_USER_ID, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), TEST_FROM_DATE, TEST_EXCHANGE, TEST_PAIR, TEST_MESSAGE,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_TO_DATE, TEST_LAST_TRIGGER,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS));
        // creation date not null
        assertThrows(IllegalArgumentException.class, () -> new TestAlert(NEW_ALERT_ID, TEST_TYPE, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, 0L, TEST_FROM_DATE, TEST_EXCHANGE, TEST_PAIR, TEST_MESSAGE,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_TO_DATE, TEST_LAST_TRIGGER,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS));
        // known exchange
        assertThrows(IllegalArgumentException.class, () -> new TestAlert(NEW_ALERT_ID, TEST_TYPE, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), TEST_FROM_DATE, "bad exchange", TEST_PAIR, TEST_MESSAGE,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_TO_DATE, TEST_LAST_TRIGGER,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS));
        // well formatted pair
        assertThrows(IllegalArgumentException.class, () -> new TestAlert(NEW_ALERT_ID, TEST_TYPE, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), TEST_FROM_DATE, TEST_EXCHANGE, "bad pair", TEST_MESSAGE,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_TO_DATE, TEST_LAST_TRIGGER,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS));
        // message not null
        assertThrows(NullPointerException.class, () -> new TestAlert(NEW_ALERT_ID, TEST_TYPE, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), TEST_FROM_DATE, TEST_EXCHANGE, TEST_PAIR, null,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_TO_DATE, TEST_LAST_TRIGGER,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS));
        // message too long
        assertThrows(IllegalArgumentException.class, () -> new TestAlert(NEW_ALERT_ID, TEST_TYPE, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), TEST_FROM_DATE, TEST_EXCHANGE, TEST_PAIR, "null".repeat(10000),
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_TO_DATE, TEST_LAST_TRIGGER,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS));
        // negative prices
        assertThrows(IllegalArgumentException.class, () -> new TestAlert(NEW_ALERT_ID, TEST_TYPE, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), TEST_FROM_DATE, TEST_EXCHANGE, TEST_PAIR, TEST_MESSAGE,
                -1L, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_TO_DATE, TEST_LAST_TRIGGER,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS));
        assertThrows(IllegalArgumentException.class, () -> new TestAlert(NEW_ALERT_ID, TEST_TYPE, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), TEST_FROM_DATE, TEST_EXCHANGE, TEST_PAIR, TEST_MESSAGE,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, -2L, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_TO_DATE, TEST_LAST_TRIGGER,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS));
        // creation date not in the future
        assertThrows(IllegalArgumentException.class, () -> new TestAlert(NEW_ALERT_ID, TEST_TYPE, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, plusMinutes(nowUtc(), 1L), TEST_FROM_DATE, TEST_EXCHANGE, TEST_PAIR, TEST_MESSAGE,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_TO_DATE, TEST_LAST_TRIGGER,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS));
        // listening date before creationDate
        assertThrows(IllegalArgumentException.class, () -> new TestAlert(NEW_ALERT_ID, TEST_TYPE, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, TEST_FROM_DATE, plusSeconds(TEST_FROM_DATE, -1L), TEST_EXCHANGE, TEST_PAIR, TEST_MESSAGE,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_TO_DATE, TEST_LAST_TRIGGER,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS));
        // last trigger before creationDate
        assertThrows(IllegalArgumentException.class, () -> new TestAlert(NEW_ALERT_ID, TEST_TYPE, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), TEST_FROM_DATE, TEST_EXCHANGE, TEST_PAIR, TEST_MESSAGE,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_TO_DATE, plusSeconds(minusMinutes(TEST_FROM_DATE, 1L), -1L),
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS));
        // negative margin
        assertThrows(IllegalArgumentException.class, () -> new TestAlert(NEW_ALERT_ID, TEST_TYPE, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), TEST_FROM_DATE, TEST_EXCHANGE, TEST_PAIR, TEST_MESSAGE,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_TO_DATE, TEST_LAST_TRIGGER,
                -1L, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS));

        // snooze strictly positive
        assertThrows(IllegalArgumentException.class, () -> new TestAlert(NEW_ALERT_ID, TEST_TYPE, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), TEST_FROM_DATE, TEST_EXCHANGE, TEST_PAIR, TEST_MESSAGE,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_TO_DATE, TEST_LAST_TRIGGER,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, (short) 0));
        assertThrows(IllegalArgumentException.class, () -> new TestAlert(NEW_ALERT_ID, TEST_TYPE, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), TEST_FROM_DATE, TEST_EXCHANGE, TEST_PAIR, TEST_MESSAGE,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_TO_DATE, TEST_LAST_TRIGGER,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, (short) -1));
    }

    @Test
    void fieldsMap() {
        Alert alert = createTestAlert();
        var fieldsMap = alert.fieldsMap();
        assertEquals(alert.id, fieldsMap.get(Field.ID));
        assertEquals(alert.type, fieldsMap.get(Field.TYPE));
        assertEquals(alert.clientType, fieldsMap.get(Field.CLIENT_TYPE));
        assertEquals(alert.userId, fieldsMap.get(Field.USER_ID));
        assertEquals(alert.serverId, fieldsMap.get(Field.SERVER_ID));
        assertEquals(alert.creationDate, fieldsMap.get(Field.CREATION_DATE));
        assertEquals(alert.listeningDate, fieldsMap.get(Field.LISTENING_DATE));
        assertEquals(alert.lastTrigger, fieldsMap.get(Field.LAST_TRIGGER));
        assertEquals(alert.exchange, fieldsMap.get(Field.EXCHANGE));
        assertEquals(alert.pair, fieldsMap.get(Field.PAIR));
        assertEquals(alert.message, fieldsMap.get(Field.MESSAGE));
        assertEquals(alert.fromPrice, fieldsMap.get(Field.FROM_PRICE));
        assertEquals(alert.fromPriceScale, fieldsMap.get(Field.FROM_PRICE_SCALE));
        assertEquals(alert.toPrice, fieldsMap.get(Field.TO_PRICE));
        assertEquals(alert.toPriceScale, fieldsMap.get(Field.TO_PRICE_SCALE));
        assertEquals(alert.fromDate, fieldsMap.get(Field.FROM_DATE));
        assertEquals(alert.toDate, fieldsMap.get(Field.TO_DATE));
        assertEquals(alert.margin, fieldsMap.get(Field.MARGIN));
        assertEquals(alert.marginScale, fieldsMap.get(Field.MARGIN_SCALE));
        assertEquals(alert.repeat, fieldsMap.get(Field.REPEAT));
        assertEquals(alert.snooze, fieldsMap.get(Field.SNOOZE));
    }

    @Test
    void alertOf() {
        Alert alert = createTestAlert();
        assertDeepEquals(alert, Alert.of(new HashMap<>(alert.fieldsMap())));
        alert = createTestRangeAlert();
        assertDeepEquals(alert, Alert.of(new HashMap<>(alert.fieldsMap())));
        alert = createTestRemainderAlert();
        assertDeepEquals(alert, Alert.of(new HashMap<>(alert.fieldsMap())));
        alert = createTestTrendAlert();
        assertDeepEquals(alert, Alert.of(new HashMap<>(alert.fieldsMap())));
    }

    @Test
    void isPrivate() {
        assertTrue(Alert.isPrivate(Alert.PRIVATE_MESSAGES));
        assertFalse(Alert.isPrivate(1234L));
    }

    @Test
    void hasMargin() {
        assertTrue(createTestAlert().hasMargin());
        assertThrows(IllegalArgumentException.class, () -> createTestAlert().withMargin(MutableDecimalParser.parse("-1")));
        assertThrows(IllegalArgumentException.class, () -> createTestAlert().withMargin(MutableDecimalParser.parse("-0.000001")));
        assertFalse(createTestAlert().withMargin(ZERO).hasMargin());
        assertTrue(createTestAlert().withMargin(MutableDecimalParser.parse("0.000001")).hasMargin());
        assertTrue(createTestAlert().withMargin(ONE).hasMargin());
    }

    @Test
    void isEnabled() {
        var now = nowUtc();
        Alert alert = createTestAlert();
        assertTrue(alert.isEnabled());
        assertFalse(alert.withListeningDateRepeat(NO_DATE, alert.repeat).isEnabled());
        assertTrue(alert.withListeningDateRepeat(plusSeconds(now, 1L), alert.repeat).isEnabled());
        assertTrue(alert.withListeningDateRepeat(now, alert.repeat).isEnabled());
        assertTrue(alert.withListeningDateRepeat(minusMinutes(now, 1L), alert.repeat).isEnabled());
        assertTrue(alert.withListeningDateRepeat(plusMinutes(now, 1L), alert.repeat).isEnabled());
    }

    @Test
    void inSnooze() {
        var now = nowUtc();
        Alert alert = createTestAlertWithType(trend);
        assertFalse(alert.withListeningDateRepeat(NO_DATE, alert.repeat).inSnooze(now));
        assertFalse(alert.withListeningDateRepeat(now, alert.repeat).inSnooze(now));
        assertFalse(alert.withListeningDateRepeat(minusMinutes(now, 13L), alert.repeat).inSnooze(now));
        assertTrue(alert.withListeningDateRepeat(plusSeconds(now, 1L), alert.repeat).inSnooze(now));
        assertTrue(alert.withListeningDateRepeat(plusMinutes(now, 33L), alert.repeat).inSnooze(now));

        for(var type : List.of(remainder, range)) {
            alert = createTestAlertWithType(type).withFromDate(NO_DATE);
            assertFalse(alert.withListeningDateRepeat(NO_DATE, alert.repeat).inSnooze(now));
            assertFalse(alert.withListeningDateRepeat(now, alert.repeat).inSnooze(now));
            assertFalse(alert.withListeningDateRepeat(minusMinutes(now, 13L), alert.repeat).inSnooze(now));
            assertEquals(type == range, alert.withListeningDateRepeat(plusSeconds(now, 1L), alert.repeat).inSnooze(now));
            assertEquals(type == range, alert.withListeningDateRepeat(plusMinutes(now, 33L), alert.repeat).inSnooze(now));

            alert = createTestAlertWithType(type).withFromDate(plusMinutes(now, 44L));
            assertFalse(alert.withListeningDateRepeat(NO_DATE, alert.repeat).inSnooze(now));
            assertFalse(alert.withListeningDateRepeat(now, alert.repeat).inSnooze(now));
            assertFalse(alert.withListeningDateRepeat(minusMinutes(now, 13L), alert.repeat).inSnooze(now));
            assertFalse(alert.withListeningDateRepeat(plusSeconds(now, 1L), alert.repeat).inSnooze(now));
            assertFalse(alert.withListeningDateRepeat(plusMinutes(now, 33L), alert.repeat).inSnooze(now));

            alert = createTestAlertWithType(type).withFromDate(now);
            assertFalse(alert.withListeningDateRepeat(NO_DATE, alert.repeat).inSnooze(now));
            assertFalse(alert.withListeningDateRepeat(now, alert.repeat).inSnooze(now));
            assertFalse(alert.withListeningDateRepeat(minusMinutes(now, 13L), alert.repeat).inSnooze(now));
            assertTrue(alert.withListeningDateRepeat(plusSeconds(now, 1L), alert.repeat).inSnooze(now));
            assertTrue(alert.withListeningDateRepeat(plusMinutes(now, 33L), alert.repeat).inSnooze(now));

            alert = createTestAlertWithType(type).withFromDate(plusSeconds(now, 1L));
            assertFalse(alert.withListeningDateRepeat(NO_DATE, alert.repeat).inSnooze(now));
            assertFalse(alert.withListeningDateRepeat(now, alert.repeat).inSnooze(now));
            assertFalse(alert.withListeningDateRepeat(minusMinutes(now, 13L), alert.repeat).inSnooze(now));
            assertFalse(alert.withListeningDateRepeat(plusSeconds(now, 1L), alert.repeat).inSnooze(now));
            assertTrue(alert.withListeningDateRepeat(plusMinutes(now, 33L), alert.repeat).inSnooze(now));
        }
    }

    @Test
    void isListenableCandleStick() {
        Alert alert = createTestAlert();
        KLine kLine = KLineTest.of(TEST_FROM_DATE, plusHours(TEST_FROM_DATE, 1L),
                2L, 2L, 10L, 1L);
        assertTrue(alert.isListenableKLine(kLine));
        assertFalse(alert.withListeningDateRepeat(NO_DATE, alert.repeat).isListenableKLine(kLine));

        kLine = KLineTest.of(plusSeconds(TEST_FROM_DATE, -1L), plusHours(TEST_FROM_DATE, 1L),
                2L, 2L, 10L, 1L);
        assertFalse(alert.isListenableKLine(kLine));

        kLine = KLineTest.of(plusSeconds(TEST_FROM_DATE, 1L), plusHours(TEST_FROM_DATE, 1L),
                2L, 2L, 10L, 1L);
        assertTrue(alert.isListenableKLine(kLine));

        kLine = KLineTest.of(plusMinutes(TEST_FROM_DATE, 17L), plusHours(TEST_FROM_DATE, 1L),
                2L, 2L, 10L, 1L);
        assertTrue(alert.isListenableKLine(kLine));
    }

    @Test
    void filterListenableCandleStick() {
        Alert alert = createTestAlert();
        assertNull(alert.filterListenableKLine(null));
        assertEquals(3, Stream.of(KLineTest.of(TEST_FROM_DATE, plusHours(TEST_FROM_DATE, 1L),
                                2L, 2L, 10L, 1L),
                        null, null,
                        KLineTest.of(plusSeconds(TEST_FROM_DATE, -1L), plusHours(TEST_FROM_DATE, 1L),
                                2L, 2L, 10L, 1L),
                        KLineTest.of(plusSeconds(TEST_FROM_DATE, 1L), plusHours(TEST_FROM_DATE, 1L),
                                2L, 2L, 10L, 1L),
                        KLineTest.of(plusMinutes(TEST_FROM_DATE, 17L), plusHours(TEST_FROM_DATE, 1L),
                                2L, 2L, 10L, 1L))
                .map(alert::filterListenableKLine)
                .filter(Objects::nonNull).count());
    }

    @Test
    void getTicker2() {
        Alert alert = createTestAlert();
        assertEquals("USD", alert.getTicker2());
        assertEquals("TEST", new TestAlert(NEW_ALERT_ID, TEST_TYPE, TEST_CLIENT_TYPE, TEST_USER_ID, TEST_SERVER_ID, minusMinutes(TEST_FROM_DATE, 1L), TEST_FROM_DATE, TEST_EXCHANGE, "PAIR/TEST", TEST_MESSAGE,
                TEST_FROM_PRICE, TEST_FROM_PRICE_SCALE, TEST_TO_PRICE, TEST_TO_PRICE_SCALE, TEST_FROM_DATE, TEST_TO_DATE, 0L,
                TEST_MARGIN, TEST_MARGIN_SCALE, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS).getTicker2());
    }

    @Test
    void withId() {
        Alert alert = createTestAlert().withId(() -> 333L);
        assertEquals(333L, alert.getId());
        assertThrows(IllegalStateException.class, () -> alert.withId(() -> 123L));
    }

    @Test
    void withServerId() {
        Alert alert = createTestAlert();
        assertEquals(333L, alert.withServerId(333L).serverId);
    }

    @Test
    void withFromPrice() {
        Alert alert = createTestAlert();
        var fromPrice = MutableDecimalParser.parse("1234");
        assertEquals(fromPrice.mantissa(), alert.withFromPrice(fromPrice).fromPrice);
        assertEquals(fromPrice.exp(), alert.withFromPrice(fromPrice).fromPriceScale);
    }

    @Test
    void withToPrice() {
        Alert alert = createTestAlert();
        var toPrice = MutableDecimalParser.parse("1234");
        assertEquals(toPrice.mantissa(), alert.withToPrice(toPrice).toPrice);
        assertEquals(toPrice.exp(), alert.withToPrice(toPrice).toPriceScale);
    }

    @Test
    void withFromDate() {
        Alert alert = createTestAlert();
        long fromDate = nowUtc();
        assertEquals(fromDate, alert.withFromDate(fromDate).fromDate);
        assertEquals(NO_DATE, alert.withFromDate(NO_DATE).fromDate);
    }

    @Test
    void withToDate() {
        Alert alert = createTestAlert();
        long toDate = nowUtc();
        assertEquals(toDate, alert.withToDate(toDate).toDate);
        assertEquals(NO_DATE, alert.withToDate(NO_DATE).toDate);
    }

    @Test
    void withMessage() {
        Alert alert = createTestAlert();
        assertEquals("new message", alert.withMessage("new message").getMessage());
        assertThrows(IllegalArgumentException.class, () -> alert.withMessage("abcd".repeat(10000)));
    }

    @Test
    void withMargin() {
        Alert alert = createTestAlert();
        assertEquals(ZERO.mantissa(), alert.withMargin(ZERO).margin);
        var margin = MutableDecimalParser.parse("1234");
        assertEquals(margin.mantissa(), alert.withMargin(margin).margin);
        assertEquals(margin.exp(), alert.withMargin(margin).marginScale);
        assertThrows(IllegalArgumentException.class, () -> alert.withMargin(MutableDecimal.of(-1L, (byte) 0)));
    }

    @Test
    void withLastTriggerMargin() {
        Alert alert = createTestAlert();
        long now = nowUtc();
        assertEquals(0L, alert.withLastTriggerMargin(now, ZERO).margin);
        assertEquals(now, alert.withLastTriggerMargin(now, ZERO).lastTrigger);
        assertEquals(NO_DATE, alert.withLastTriggerMargin(NO_DATE, ZERO).lastTrigger);
        var margin = MutableDecimal.of(1234L, (byte) 0);
        assertEquals(margin.mantissa(), alert.withLastTriggerMargin(now, margin).margin);
        assertThrows(NullPointerException.class, () -> alert.withLastTriggerMargin(now, null));
        assertThrows(IllegalArgumentException.class, () -> alert.withLastTriggerMargin(now, MutableDecimalParser.parse("-1")));
        assertDoesNotThrow(() -> alert.withLastTriggerMargin(now, ONE));
        assertDoesNotThrow(() -> alert.withLastTriggerMargin(minusMinutes(now, 1L), ONE));
        assertThrows(IllegalArgumentException.class, () -> alert.withLastTriggerMargin(plusSeconds(alert.creationDate, -1L), ONE));
    }

    @Test
    void withSnooze() {
        Alert alert = createTestAlert();
        assertEquals(111, alert.withSnooze((short) 111).snooze);
        short snooze = 2;
        assertEquals(snooze, alert.withSnooze(snooze).snooze);
        assertThrows(IllegalArgumentException.class, () -> alert.withSnooze((short) 0));
        assertThrows(IllegalArgumentException.class, () -> alert.withSnooze((short) -1));
    }

    @Test
    void withRepeat() {
        Alert alert = createTestAlert();
        assertEquals(0, alert.withRepeat((short) 0).repeat);
        short repeat = 3;
        assertEquals(repeat, alert.withRepeat(repeat).repeat);
        repeat = -1;
        assertEquals(repeat, alert.withRepeat(repeat).repeat);
    }

    @Test
    void withListeningDateSnooze() {
        Alert alert = createTestAlert();
        assertEquals(NO_DATE, alert.withListeningDateSnooze(NO_DATE, (short) 1).listeningDate);
        assertEquals(1, alert.withListeningDateSnooze(NO_DATE, (short) 1).snooze);

        long listeningDate = nowUtc();
        short snooze = 17;
        assertEquals(listeningDate, alert.withListeningDateSnooze(listeningDate, snooze).listeningDate);
        assertEquals(snooze, alert.withListeningDateSnooze(listeningDate, snooze).snooze);
    }

    @Test
    void withListeningDateRepeat() {
        Alert alert = createTestAlert();
        assertEquals(NO_DATE, alert.withListeningDateRepeat(NO_DATE, (short) 0).listeningDate);
        assertEquals(0, alert.withListeningDateRepeat(NO_DATE, (short) 0).repeat);

        long listeningDate = nowUtc();
        short repeat = 1;
        assertEquals(listeningDate, alert.withListeningDateRepeat(listeningDate, repeat).listeningDate);
        assertEquals(repeat, alert.withListeningDateRepeat(listeningDate, repeat).repeat);
    }

    @Test
    void withListeningDateFromDate() {
        Alert alert = createTestAlert();
        assertEquals(NO_DATE, alert.withListeningDateFromDate(NO_DATE, NO_DATE).listeningDate);
        assertEquals(NO_DATE, alert.withListeningDateFromDate(NO_DATE, NO_DATE).fromDate);

        long date = nowUtc();
        assertEquals(date, alert.withListeningDateFromDate(date, NO_DATE).listeningDate);
        assertEquals(date, alert.withListeningDateFromDate(NO_DATE, date).fromDate);
    }

    @Test
    void withListeningDateLastTriggerMarginRepeat() {
        Alert alert = createTestAlert();
        long now = nowUtc();
        assertEquals(NO_DATE, alert.withListeningDateLastTriggerMarginRepeat(NO_DATE, now, ZERO, (short) 0).listeningDate);
        assertEquals(NO_DATE, alert.withListeningDateLastTriggerMarginRepeat(now, NO_DATE, ZERO, (short) 0).lastTrigger);
        assertThrows(NullPointerException.class, () -> alert.withListeningDateLastTriggerMarginRepeat(now, 0L, null, (short) 0));
        assertEquals(0, alert.withListeningDateLastTriggerMarginRepeat(now, 0L, ZERO, (short) 0).repeat);

        long lastTrigger = minusMinutes(now, 1L);
        var margin = MutableDecimal.of(120L, (byte) 0);
        short repeat = 1;
        assertEquals(plusHours(now, 3L), alert.withListeningDateLastTriggerMarginRepeat(plusHours(now, 3L), lastTrigger, margin, repeat).listeningDate);
        assertEquals(lastTrigger, alert.withListeningDateLastTriggerMarginRepeat(now, lastTrigger, margin, repeat).lastTrigger);
        assertEquals(margin.mantissa(), alert.withListeningDateLastTriggerMarginRepeat(now, lastTrigger, margin, repeat).margin);
        assertEquals(margin.exp(), alert.withListeningDateLastTriggerMarginRepeat(now, lastTrigger, margin, repeat).marginScale);
        assertEquals(repeat, alert.withListeningDateLastTriggerMarginRepeat(now, lastTrigger, margin, repeat).repeat);
        assertThrows(IllegalArgumentException.class, () -> alert.withListeningDateLastTriggerMarginRepeat(now, plusSeconds(alert.creationDate, -1L), margin, repeat));
        assertThrows(IllegalArgumentException.class, () -> alert.withListeningDateLastTriggerMarginRepeat(now, lastTrigger, MutableDecimal.of(-1L, (byte) 0), repeat));
    }

    @Test
    void isNewerCandleStick() {
        long closeTime = nowUtc();
        var kLine = KLineTest.of(minusMinutes(nowUtc(), 1L), closeTime,
                2L, 2L, 10L, 1L);

        assertThrows(NullPointerException.class, () -> Alert.isNewerKLine(null, kLine));
        assertTrue(Alert.isNewerKLine(kLine, null));
        assertFalse(Alert.isNewerKLine(kLine, kLine));

        var olderKLine = KLineTest.of(minusMinutes(kLine.openTime(), 2L), minusMinutes(closeTime, 1L),
                kLine.openValue(), kLine.closeValue(), kLine.highValue(), kLine.lowValue());
        assertTrue(Alert.isNewerKLine(kLine, olderKLine));

        var newerKLine = KLineTest.of(kLine.openTime(), plusMinutes(closeTime, 1L),
                kLine.openValue(), kLine.closeValue(), kLine.highValue(), kLine.lowValue());
        assertFalse(Alert.isNewerKLine(kLine, newerKLine));
    }

    @Test
    void descriptionMessage() {
        Alert alert = createTestAlert();
        assertTrue(alert.descriptionMessage(nowUtc(), "guildName").getDescriptionBuilder().toString().contains(NOT_MATCHING.name()));
        assertTrue(alert.descriptionMessage(nowUtc(), "guildName").getDescriptionBuilder().toString().contains("guildName"));
    }

    @Test
    void testEquals() {
        Alert alert = createTestAlert();
        Alert otherAlert = alert.withId(() -> 1L);
        assertEquals(alert, alert);
        assertEquals(otherAlert, otherAlert);
        assertNotEquals(alert, otherAlert);
    }

    @Test
    void testHashCode() {
        Alert alert = createTestAlert();
        Alert otherAlert = alert.withId(() -> 1L);
        assertEquals(alert.hashCode(), alert.hashCode());
        assertEquals(otherAlert.hashCode(), otherAlert.hashCode());
        assertNotEquals(alert.hashCode(), otherAlert.hashCode());
    }

    @Test
    void testToString() {
        Alert alert = createTestAlert();
        assertTrue(alert.toString().contains(String.valueOf(alert.id)));
    }
}