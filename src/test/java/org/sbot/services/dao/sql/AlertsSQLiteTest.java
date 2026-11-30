package org.sbot.services.dao.sql;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.provider.Arguments;
import org.sbot.services.dao.AlertsDao.SelectionFilter;
import org.sbot.services.dao.AlertsDao.UpdateField;
import org.sbot.services.dao.AlertsDaoTest;
import org.sbot.services.dao.sql.jdbi.AbstractJDBI;
import org.sbot.services.dao.sql.jdbi.JDBIRepository;
import org.sbot.services.dao.sql.jdbi.JDBITransactionHandler;
import org.sbot.utils.DatesTest;
import org.sbot.utils.MutableDecimalParser;

import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static java.util.Collections.emptyList;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.sbot.entities.alerts.Alert.Type.*;
import static org.sbot.entities.alerts.AlertTest.TEST_CLIENT_TYPE;
import static org.sbot.entities.alerts.AlertTest.createTestAlert;
import static org.sbot.services.dao.sql.AlertsSQLite.SQL.Fields.*;
import static org.sbot.services.dao.sql.AlertsSQLite.SQL.TICKER_OR_PAIR_ARGUMENT;
import static org.sbot.services.dao.sql.jdbi.JDBIRepositoryTest.fakeJdbi;
import static org.sbot.services.dao.sql.jdbi.JDBIRepositoryTest.loadTransactionalDao;
import static org.sbot.utils.Dates.*;

class AlertsSQLiteTest extends AlertsDaoTest {

    public static Stream<Arguments> provideDao() {
        return provideDao(null);
    }

    public static Stream<Arguments> provideDao(Consumer<JDBIRepository> settingsDaoConstructor) {
        var initConstructors = new ArrayList<Consumer<JDBIRepository>>();
        Optional.ofNullable(settingsDaoConstructor).ifPresent(initConstructors::add);
        initConstructors.add(AlertsSQLite::new);
        UserSettingsSQLite[] userSettingsDao = new UserSettingsSQLite[1];
        ServerSettingsSQLite[] serverSettingsDao = new ServerSettingsSQLite[1];
        return Stream.of(Arguments.of(loadTransactionalDao((dao, handle) -> {
            try {
                var field = AbstractJDBI.class.getDeclaredField("transactionHandler");
                field.setAccessible(true);
                JDBITransactionHandler txHandler = (JDBITransactionHandler) field.get(dao);
                userSettingsDao[0] = new UserSettingsSQLite(dao, txHandler);
                userSettingsDao[0].setupTable(handle);
                serverSettingsDao[0] = new ServerSettingsSQLite(dao, txHandler);
                serverSettingsDao[0].setupTable(handle);
                dao.setupTable(handle);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }, (jdbi, txHandler) -> new AlertsSQLite(jdbi, txHandler, new AtomicLong(1)), initConstructors), userSettingsDao[0], serverSettingsDao[0]));
    }

    @Test
    void withHandler() {
        assertThrows(NullPointerException.class, () -> new AlertsSQLite(null));
        assertThrows(NullPointerException.class, () -> new AlertsSQLite(null, mock(), mock()));
        assertThrows(NullPointerException.class, () -> new AlertsSQLite(mock(), null, null));
        assertThrows(NullPointerException.class, () -> new AlertsSQLite(mock(), mock(), null));
        assertThrows(NullPointerException.class, () -> new AlertsSQLite(fakeJdbi(mock()), mock(), mock()).withHandler(null));
        assertDoesNotThrow(() -> new AlertsSQLite(fakeJdbi(mock()), mock(), mock()).withHandler(mock()));
    }

    @Test
    void parametersOf() {
        assertThrows(NullPointerException.class, () -> AlertsSQLite.parametersOf(null));

        long serverId = 123L;
        long userId = 654L;

        var selection = SelectionFilter.ofServer(TEST_CLIENT_TYPE, serverId, null);
        var map = AlertsSQLite.parametersOf(selection);
        assertEquals(serverId, map.get(SERVER_ID));
        assertNull(map.get(USER_ID));
        assertNull(map.get(TICKER_OR_PAIR_ARGUMENT));
        assertNull(map.get(TYPE));

        selection = SelectionFilter.ofUser(TEST_CLIENT_TYPE, userId, null);
        map = AlertsSQLite.parametersOf(selection);
        assertNull(map.get(SERVER_ID));
        assertEquals(userId, map.get(USER_ID));
        assertNull(map.get(TICKER_OR_PAIR_ARGUMENT));
        assertNull(map.get(TYPE));

        selection = SelectionFilter.of(TEST_CLIENT_TYPE, serverId, userId, null);
        map = AlertsSQLite.parametersOf(selection);
        assertEquals(serverId, map.get(SERVER_ID));
        assertEquals(userId, map.get(USER_ID));
        assertNull(map.get(TICKER_OR_PAIR_ARGUMENT));
        assertNull(map.get(TYPE));

        selection = SelectionFilter.of(TEST_CLIENT_TYPE, serverId, userId, range);
        map = AlertsSQLite.parametersOf(selection);
        assertEquals(serverId, map.get(SERVER_ID));
        assertEquals(userId, map.get(USER_ID));
        assertNull(map.get(TICKER_OR_PAIR_ARGUMENT));
        assertEquals(range.name(), map.get(TYPE));

        selection = SelectionFilter.of(TEST_CLIENT_TYPE, serverId, userId, remainder).withTickerOrPair("DOT/FTT");
        map = AlertsSQLite.parametersOf(selection);
        assertEquals(serverId, map.get(SERVER_ID));
        assertEquals(userId, map.get(USER_ID));
        assertEquals("DOT/FTT", map.get(TICKER_OR_PAIR_ARGUMENT));
        assertEquals(remainder.name(), map.get(TYPE));
    }


    @Test
    void asSearchFilter() {
        assertThrows(NullPointerException.class, () -> AlertsSQLite.asSearchFilter(null));
        assertEquals(CLIENT_TYPE + "=:" + CLIENT_TYPE, AlertsSQLite.asSearchFilter(new SelectionFilter(TEST_CLIENT_TYPE, null, null, null, null)).toString());

        long serverId = 123L;
        long userId = 654L;

        var selection = SelectionFilter.ofServer(TEST_CLIENT_TYPE, serverId, null);
        assertInstanceOf(CharSequence.class, AlertsSQLite.asSearchFilter(selection));
        assertNotEquals(CLIENT_TYPE + "=:" + CLIENT_TYPE + " AND " + SERVER_ID + "=:" + SERVER_ID, AlertsSQLite.asSearchFilter(selection));
        assertEquals(CLIENT_TYPE + "=:" + CLIENT_TYPE + " AND " + SERVER_ID + "=:" + SERVER_ID, AlertsSQLite.asSearchFilter(selection).toString());

        selection = SelectionFilter.ofUser(TEST_CLIENT_TYPE, userId, null);
        assertEquals(CLIENT_TYPE + "=:" + CLIENT_TYPE + " AND " + USER_ID + "=:" + USER_ID, AlertsSQLite.asSearchFilter(selection).toString());

        selection = SelectionFilter.of(TEST_CLIENT_TYPE, serverId, userId, null);
        assertEquals(CLIENT_TYPE + "=:" + CLIENT_TYPE + " AND " + SERVER_ID + "=:" + SERVER_ID + " AND " + USER_ID + "=:" + USER_ID, AlertsSQLite.asSearchFilter(selection).toString());

        selection = SelectionFilter.of(TEST_CLIENT_TYPE, serverId, userId, trend);
        assertEquals(CLIENT_TYPE + "=:" + CLIENT_TYPE + " AND " + SERVER_ID + "=:" + SERVER_ID + " AND " + USER_ID + "=:" + USER_ID + " AND " + TYPE + "=:" + TYPE, AlertsSQLite.asSearchFilter(selection).toString());

        selection = SelectionFilter.of(TEST_CLIENT_TYPE, serverId, userId, remainder).withTickerOrPair("SOL/EUR");
        assertEquals(CLIENT_TYPE + "=:" + CLIENT_TYPE + " AND " + SERVER_ID + "=:" + SERVER_ID + " AND " + USER_ID + "=:" + USER_ID + " AND " + TYPE + "=:" + TYPE + " AND " + PAIR + " LIKE '%'||:" + TICKER_OR_PAIR_ARGUMENT + "||'%'", AlertsSQLite.asSearchFilter(selection).toString());
    }

    @Test
    void updateParametersOf() {
        assertThrows(NullPointerException.class, () -> AlertsSQLite.updateParametersOf(null, null));
        assertThrows(NullPointerException.class, () -> AlertsSQLite.updateParametersOf(null, mock()));
        assertThrows(NullPointerException.class, () -> AlertsSQLite.updateParametersOf(mock(), null));

        long serverId = 1123L;
        var alert = createTestAlert();
        var parameters = AlertsSQLite.updateParametersOf(alert.withServerId(serverId), EnumSet.of(UpdateField.SERVER_ID));
        assertEquals(Map.of(SERVER_ID, serverId), parameters);
        long date = DatesTest.nowUtc();
        parameters = AlertsSQLite.updateParametersOf(alert.withListeningDateRepeat(date, alert.repeat), EnumSet.of(UpdateField.LISTENING_DATE));
        assertEquals(Map.of(LISTENING_DATE, date), parameters);
        parameters = AlertsSQLite.updateParametersOf(alert.withFromPrice(MutableDecimalParser.parse("34.3434")), EnumSet.of(UpdateField.FROM_PRICE));
        var result = MutableDecimalParser.parse("34.3434");
        assertEquals(Map.of(FROM_PRICE, result.mantissa(), FROM_PRICE_SCALE, result.exp()), parameters);
        parameters = AlertsSQLite.updateParametersOf(alert.withToPrice(MutableDecimalParser.parse("134.3434")), Set.of(UpdateField.TO_PRICE));
        result = MutableDecimalParser.parse("134.3434");
        assertEquals(Map.of(TO_PRICE, result.mantissa(), TO_PRICE_SCALE, result.exp()), parameters);
        parameters = AlertsSQLite.updateParametersOf(alert.withFromDate(date), EnumSet.of(UpdateField.FROM_DATE));
        assertEquals(Map.of(FROM_DATE, date), parameters);
        parameters = AlertsSQLite.updateParametersOf(alert.withToDate(plusHours(date, 3L)), Set.of(UpdateField.TO_DATE));
        assertEquals(Map.of(TO_DATE, plusHours(date, 3L)), parameters);
        parameters = AlertsSQLite.updateParametersOf(alert.withMessage("new messs test"), EnumSet.of(UpdateField.MESSAGE));
        assertEquals(Map.of(MESSAGE, "new messs test"), parameters);
        parameters = AlertsSQLite.updateParametersOf(alert.withMargin(MutableDecimalParser.parse("4")), Set.of(UpdateField.MARGIN));
        assertEquals(Map.of(MARGIN, 4L, MARGIN_SCALE, (byte) 0), parameters);
        parameters = AlertsSQLite.updateParametersOf(alert.withListeningDateRepeat(alert.listeningDate, (short) 2), EnumSet.of(UpdateField.REPEAT));
        assertEquals(Map.of(REPEAT, (short) 2), parameters);
        parameters = AlertsSQLite.updateParametersOf(alert.withSnooze((short) 23), Set.of(UpdateField.SNOOZE));
        assertEquals(Map.of(SNOOZE, (short) 23), parameters);

        parameters = AlertsSQLite.updateParametersOf(alert
                        .withSnooze((short) 223)
                        .withFromPrice(MutableDecimalParser.parse("99"))
                        .withToPrice(MutableDecimalParser.parse("199"))
                        .withMessage("updated")
                        .withServerId(999L)
                        .withToDate(plusHours(date, 31L))
                        .withFromDate(minusMinutes(date, 7L)),
                EnumSet.of(
                        UpdateField.SNOOZE,
                        UpdateField.FROM_PRICE,
                        UpdateField.TO_PRICE,
                        UpdateField.MESSAGE,
                        UpdateField.SERVER_ID,
                        UpdateField.TO_DATE,
                        UpdateField.FROM_DATE));
        assertEquals(Map.of(SNOOZE, (short) 223,
                FROM_PRICE, MutableDecimalParser.parse("99").mantissa(),
                FROM_PRICE_SCALE, MutableDecimalParser.parse("99").exp(),
                TO_PRICE, MutableDecimalParser.parse("199").mantissa(),
                TO_PRICE_SCALE, MutableDecimalParser.parse("199").exp(),
                MESSAGE, "updated",
                SERVER_ID, 999L,
                TO_DATE, plusHours(date, 31L),
                FROM_DATE, minusMinutes(date, 7L)), parameters);

        parameters = AlertsSQLite.updateParametersOf(alert
                        .withListeningDateRepeat(plusMinutes(date, 666L), (short) 3)
                        .withSnooze((short) 54)
                        .withFromPrice(MutableDecimalParser.parse("1.2"))
                        .withMessage("updated again"),
                Set.of(
                        UpdateField.LISTENING_DATE,
                        UpdateField.REPEAT,
                        UpdateField.SNOOZE,
                        UpdateField.FROM_PRICE,
                        UpdateField.MESSAGE));
        assertEquals(Map.of(LISTENING_DATE, plusMinutes(date, 666L),
                REPEAT, (short) 3,
                SNOOZE, (short) 54,
                FROM_PRICE, MutableDecimalParser.parse("1.2").mantissa(),
                FROM_PRICE_SCALE, MutableDecimalParser.parse("1.2").exp(),
                MESSAGE, "updated again"), parameters);
    }

    @Test
    void asUpdateQuery() {
        assertThrows(NullPointerException.class, () -> AlertsSQLite.asUpdateQuery(null));
        assertThrows(IllegalArgumentException.class, () -> AlertsSQLite.asUpdateQuery(emptyList()));

        assertInstanceOf(CharSequence.class, AlertsSQLite.asUpdateQuery(List.of("field")));
        assertNotEquals("field=:field", AlertsSQLite.asUpdateQuery(List.of("field")));
        assertEquals("field=:field", AlertsSQLite.asUpdateQuery(List.of("field")).toString());
        assertEquals("field=:field,other=:other", AlertsSQLite.asUpdateQuery(List.of("field", "other")).toString());
    }
}