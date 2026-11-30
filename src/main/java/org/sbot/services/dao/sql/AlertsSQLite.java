package org.sbot.services.dao.sql;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jdbi.v3.core.Handle;
import org.jdbi.v3.core.generic.GenericType;
import org.jdbi.v3.core.mapper.RowMapper;
import org.jdbi.v3.core.statement.SqlStatement;
import org.jdbi.v3.core.statement.StatementContext;
import org.jetbrains.annotations.NotNull;
import org.sbot.entities.alerts.*;
import org.sbot.entities.alerts.Alert.Type;
import org.sbot.services.dao.AlertsDao;
import org.sbot.services.dao.BatchEntry;
import org.sbot.services.dao.sql.jdbi.AbstractJDBI;
import org.sbot.services.dao.sql.jdbi.JDBIRepository;
import org.sbot.services.dao.sql.jdbi.JDBITransactionHandler;
import org.sbot.utils.Dates;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.LongStream;
import java.util.stream.Stream;

import static java.util.Collections.emptyMap;
import static java.util.Objects.requireNonNull;
import static java.util.stream.Collectors.*;
import static org.sbot.entities.alerts.Alert.NEW_ALERT_ID;
import static org.sbot.entities.alerts.Alert.NO_DATE;
import static org.sbot.entities.alerts.Alert.Type.range;
import static org.sbot.entities.alerts.Alert.Type.remainder;
import static org.sbot.services.dao.sql.AlertsSQLite.SQL.*;
import static org.sbot.services.dao.sql.AlertsSQLite.SQL.Fields.*;
import static org.sbot.utils.ArgumentValidator.*;

public final class AlertsSQLite extends AbstractJDBI implements AlertsDao {

    private static final Logger LOGGER = LogManager.getLogger(AlertsSQLite.class);

    interface SQL {

        interface Fields {
            String ID = "id";
            String CREATION_DATE = "creation_date";
            String LISTENING_DATE = "listening_date";
            String TYPE = "type";
            String CLIENT_TYPE = "client_type";
            String USER_ID = "user_id";
            String SERVER_ID = "server_id";
            String EXCHANGE = "exchange";
            String PAIR = "pair";
            String LAST_TRIGGER = "last_trigger";
            String MARGIN = "margin";
            String MARGIN_SCALE = "margin_scale";
            String REPEAT = "repeat";
            String SNOOZE = "snooze";
            String FROM_DATE = "from_date";
            String TO_DATE = "to_date";
            String FROM_PRICE = "from_price";
            String FROM_PRICE_SCALE = "from_price_scale";
            String TO_PRICE = "to_price";
            String TO_PRICE_SCALE = "to_price_scale";
            String MESSAGE = "message";
        }

        String NOW_MS_ARGUMENT = "nowMs";
        String RANGE_END_AFTER_ARGUMENT = "rangeEndAfter";
        String NOW_PLUS_ONE_SECOND_ARGUMENT = "nowPlusOneSecond";
        String NOW_PLUS_DELTA_ARGUMENT = "nowPlusDelta";
        String PERIOD_MS_ARGUMENT = "periodMs";
        String EXPIRATION_DATE_ARGUMENT = "expirationDate";
        String TICKER_OR_PAIR_ARGUMENT = "tickerOrPair";
        String NEW_SERVER_ID_ARGUMENT = "newServerId";
        String OFFSET_ARGUMENT = "offset";
        String LIMIT_ARGUMENT = "limit";

        String CREATE_TABLE = """
                CREATE TABLE IF NOT EXISTS alerts (
                id BIGINT PRIMARY KEY,
                creation_date BIGINT NOT NULL,
                listening_date BIGINT NOT NULL,
                type VARCHAR(10) NOT NULL,
                client_type VARCHAR(10) NOT NULL,
                user_id BIGINT NOT NULL,
                server_id BIGINT NOT NULL,
                exchange VARCHAR(32) NOT NULL,
                pair VARCHAR(%d) NOT NULL,
                last_trigger BIGINT NOT NULL,
                margin BIGINT NOT NULL,
                margin_scale TINYINT NOT NULL,
                repeat SMALLINT NOT NULL,
                snooze SMALLINT NOT NULL,
                from_date BIGINT NOT NULL,
                to_date BIGINT NOT NULL,
                from_price BIGINT NOT NULL,
                from_price_scale TINYINT NOT NULL,
                to_price BIGINT NOT NULL,
                to_price_scale TINYINT NOT NULL,
                message VARCHAR(210) NOT NULL,
                FOREIGN KEY(user_id) REFERENCES user_settings(discord_user_id),
                FOREIGN KEY(server_id) REFERENCES server_settings(discord_server_id))
                """.formatted(PAIR_MAX_LENGTH);

        String CREATE_ID_CLIENT_TYPE_INDEX = "CREATE UNIQUE INDEX IF NOT EXISTS alerts_id_client_type_index ON alerts (id, client_type)";
        String CREATE_USER_ID_CLIENT_TYPE_INDEX = "CREATE INDEX IF NOT EXISTS alerts_user_id_client_type_index ON alerts (user_id, client_type)";
        String CREATE_SERVER_ID_CLIENT_TYPE_INDEX = "CREATE INDEX IF NOT EXISTS alerts_server_id_client_type_index ON alerts (server_id, client_type)";
        String CREATE_EXCHANGE_PAIR_INDEX = "CREATE INDEX IF NOT EXISTS alerts_exchange_pair_index ON alerts (exchange, pair)";
        String CREATE_TYPE_TO_DATE_INDEX = "CREATE INDEX IF NOT EXISTS alerts_type_to_date_index ON alerts (type, to_date)";
        String CREATE_TYPE_CLIENT_TYPE_INDEX = "CREATE INDEX IF NOT EXISTS alerts_type_client_type_index ON alerts (type, client_type)";
        String CREATE_REPEAT_INDEX = "CREATE INDEX IF NOT EXISTS alerts_repeat_index ON alerts (repeat)";
        String CREATE_LISTENING_DATE_INDEX = "CREATE INDEX IF NOT EXISTS alerts_listening_date_index ON alerts (listening_date)";

        String SELECT_MAX_ID = "SELECT MAX(id) FROM alerts";
        String SELECT_BY_ID_AND_CLIENT_TYPE = "SELECT * FROM alerts WHERE id=:id AND client_type=:client_type";
        String SELECT_WITHOUT_MESSAGE = "SELECT id,creation_date,listening_date,type,client_type,user_id,server_id,exchange,pair,last_trigger,margin,margin_scale,repeat,snooze,from_date,to_date,from_price,from_price_scale,to_price,to_price_scale,''AS message FROM alerts ";
        String SELECT_WITHOUT_MESSAGE_BY_ID_AND_CLIENT_TYPE = SELECT_WITHOUT_MESSAGE + "WHERE id=:id AND client_type=:client_type";
        String SELECT_ID_MESSAGE_HAVING_ID_IN = "SELECT id,message FROM alerts WHERE id IN (<ids>)";
        String SELECT_USER_ID_BY_SERVER_ID_AND_CLIENT_TYPE = "SELECT user_id FROM alerts WHERE server_id=:server_id AND client_type=:client_type";

        String PAST_LISTENING_DATE_WITH_ACTIVE_RANGE =
                "listening_date!=" + NO_DATE + " AND listening_date<=:nowPlusOneSecond AND " +
                "(type!='remainder' OR (from_date<(:nowPlusDelta))) AND " +
                "(type!='range' OR (to_date=" + NO_DATE + " OR (to_date>:rangeEndAfter)))";
        String SELECT_WITHOUT_MESSAGE_BY_EXCHANGE_AND_PAIR_HAVING_PAST_LISTENING_DATE_WITH_ACTIVE_RANGE =
                "SELECT id,creation_date,listening_date,type,client_type,user_id,server_id,exchange,pair,''AS message,last_trigger,margin,margin_scale,repeat,snooze,from_price,from_price_scale,to_price,to_price_scale,from_date,to_date FROM alerts " +
                "WHERE exchange=:exchange AND pair=:pair AND " + PAST_LISTENING_DATE_WITH_ACTIVE_RANGE;

        String SELECT_WITHOUT_MESSAGE_HAVING_REPEAT_NEGATIVE_AND_LAST_TRIGGER_BEFORE_OR_NULL_AND_CREATION_BEFORE = SELECT_WITHOUT_MESSAGE + "WHERE repeat<0 AND ((last_trigger!="+ NO_DATE + " AND last_trigger<:expirationDate) OR (last_trigger=" + NO_DATE + " AND creation_date<:expirationDate))";
        String SELECT_WITHOUT_MESSAGE_BY_TYPE_HAVING_TO_DATE_BEFORE = SELECT_WITHOUT_MESSAGE + "WHERE type=:type AND to_date!=" + NO_DATE + " AND to_date<:expirationDate";
        String SELECT_PAIRS_EXCHANGES_HAVING_PAST_LISTENING_DATE_WITH_ACTIVE_RANGE =
                "SELECT DISTINCT exchange,pair FROM alerts WHERE " + PAST_LISTENING_DATE_WITH_ACTIVE_RANGE;
        String COUNT_ALERTS_OF_SELECTION = "SELECT COUNT(*) FROM alerts WHERE ";
        String ALERTS_OF_SELECTION = "SELECT * FROM alerts WHERE ";
        String ORDER_BY_PAIR_USER_ID_ID_WITH_OFFSET_LIMIT = " ORDER BY pair,user_id,id LIMIT :limit OFFSET :offset";
        String ORDER_BY_PAIR_ID_WITH_OFFSET_LIMIT = " ORDER BY pair,id LIMIT :limit OFFSET :offset";
        String DELETE_BY_ID = "DELETE FROM alerts WHERE id=:id";
        String DELETE_BY_ID_AND_CLIENT_TYPE = DELETE_BY_ID + " AND client_type=:client_type";
        String DELETE_BY_SELECTION = "DELETE FROM alerts WHERE ";
        String INSERT_ALERT_FIELDS_MAPPING = "INSERT INTO alerts (id,creation_date,listening_date,type,client_type,user_id,server_id,exchange,pair,last_trigger,margin,margin_scale,repeat,snooze,from_date,to_date,from_price,from_price_scale,to_price,to_price_scale,message) " +
                // using class field names arguments (like userId and not user_id), for direct alert mapping using query.bindFields, except for client_type
                "VALUES (:id,:creationDate,:listeningDate,:type,:client_type,:userId,:serverId,:exchange,:pair,:lastTrigger,:margin,:margin_scale,:repeat,:snooze,:fromDate,:toDate,:fromPrice,:from_price_scale,:toPrice,:to_price_scale,:message)";
        String UPDATE_ALERT_FIELDS_BY_ID = "UPDATE alerts SET {} WHERE id=:id";
        String UPDATE_ALERTS_SERVER_ID_OF_SELECTION = "UPDATE alerts SET server_id=:newServerId WHERE ";
        String UPDATE_ALERT_SET_LAST_TRIGGER_MARGIN_ZERO = "UPDATE alerts SET last_trigger=:last_trigger,margin=0,margin_scale=0 WHERE id=:id";
        String UPDATE_ALERT_SET_LISTENING_DATE_LAST_TRIGGER_NOW_MARGIN_ZERO_DECREMENT_REPEAT = "UPDATE alerts SET margin=0,margin_scale=0,last_trigger=:nowMs,listening_date=CASE WHEN repeat>0 THEN (" + Dates.ONE_HOUR_MILLIS + "*snooze)+:nowMs ELSE " + NO_DATE + " END,repeat=repeat-1 WHERE id=:id";
    }

    // from jdbi SQL to Alert
    public static final class AlertMapper implements RowMapper<Alert> {
        @Override
        public Alert map(ResultSet rs, StatementContext ctx) throws SQLException {
            long id = rs.getLong(ID);
            var type = Type.valueOf(rs.getString(TYPE));
            var clientType = ClientType.SHORTNAMES.get(rs.getString(CLIENT_TYPE));
            long userId = rs.getLong(USER_ID);
            long serverId = rs.getLong(SERVER_ID);
            var creationDate = rs.getLong(CREATION_DATE);
            var listeningDate = rs.getLong(LISTENING_DATE);
            var exchange = rs.getString(EXCHANGE);
            var pair = rs.getString(PAIR);
            var message = rs.getString(MESSAGE);
            var fromDate = rs.getLong(FROM_DATE);
            var lastTrigger = rs.getLong(LAST_TRIGGER);
            short repeat = rs.getShort(REPEAT);
            short snooze = rs.getShort(SNOOZE);

            if(remainder == type) {
                return new RemainderAlert(id, clientType, userId, serverId, creationDate, listeningDate, pair, message, fromDate, lastTrigger, repeat, snooze);
            }
            var fromPrice = rs.getLong(FROM_PRICE);
            var fromPriceScale = rs.getByte(FROM_PRICE_SCALE);
            var toPrice = rs.getLong(TO_PRICE);
            var toPriceScale = rs.getByte(TO_PRICE_SCALE);
            var toDate = rs.getLong(TO_DATE);
            var margin = rs.getLong(MARGIN);
            var marginScale = rs.getByte(MARGIN_SCALE);

            return range == type ?
                    new RangeAlert(id, clientType, userId, serverId, creationDate, listeningDate, exchange, pair, message, fromPrice, fromPriceScale, toPrice, toPriceScale, fromDate, toDate, lastTrigger, margin, marginScale, repeat, snooze) :
                    new TrendAlert(id, clientType, userId, serverId, creationDate, listeningDate, exchange, pair, message, fromPrice, fromPriceScale, toPrice, toPriceScale, fromDate, toDate, lastTrigger, margin, marginScale, repeat, snooze);
        }
    }

    // from Alert to jdbi SQL
    private static void bindAlertFields(@NotNull Alert alert, @NotNull SqlStatement<?> query) {
        query.bindFields(requireNonNull(alert)); // this bind common public fields from class Alert
        query.bind(CLIENT_TYPE, alert.clientType.shortName);
        query.bind(MARGIN_SCALE, alert.marginScale);
        query.bind(FROM_PRICE_SCALE, alert.fromPriceScale);
        query.bind(TO_PRICE_SCALE, alert.toPriceScale);
    }

    private final AtomicLong idGenerator;

    public AlertsSQLite(@NotNull JDBIRepository repository) {
        super(repository, new AlertMapper());
        LOGGER.debug("Loading SQLite storage for alerts");
        this.idGenerator = new AtomicLong(inTransaction(this::getMaxId) + 1); // id starts from 1
    }

    AlertsSQLite(@NotNull AbstractJDBI abstractJDBI, @NotNull JDBITransactionHandler transactionHandler, @NotNull AtomicLong idGenerator) {
        super(abstractJDBI, transactionHandler);
        this.idGenerator = requireNonNull(idGenerator);
    }

    @Override
    public AlertsSQLite withHandler(@NotNull JDBITransactionHandler transactionHandler) {
        return new AlertsSQLite(this, transactionHandler, idGenerator);
    }

    @Override
    protected void setupTable(@NotNull Handle handle) {
        handle.execute(SQL.CREATE_TABLE);
        ensureVarcharLength(handle, "alerts", PAIR, PAIR_MAX_LENGTH);
        handle.execute(SQL.CREATE_ID_CLIENT_TYPE_INDEX);
        handle.execute(SQL.CREATE_USER_ID_CLIENT_TYPE_INDEX);
        handle.execute(SQL.CREATE_SERVER_ID_CLIENT_TYPE_INDEX);
        handle.execute(SQL.CREATE_EXCHANGE_PAIR_INDEX);
        handle.execute(SQL.CREATE_TYPE_TO_DATE_INDEX);
        handle.execute(SQL.CREATE_TYPE_CLIENT_TYPE_INDEX);
        handle.execute(SQL.CREATE_REPEAT_INDEX);
        handle.execute(SQL.CREATE_LISTENING_DATE_INDEX);
    }

    long getMaxId(@NotNull Handle handle) {
        LOGGER.debug("getMaxId");
        return findOneLong(handle, SQL.SELECT_MAX_ID, emptyMap()).orElse(0L);
    }

    @NotNull
    static Map<String, Object> parametersOf(@NotNull SelectionFilter filter) {
        var parameters = new HashMap<String, Object>();
        parameters.put(CLIENT_TYPE, filter.clientType().shortName);
        if(null != filter.serverId()) parameters.put(SERVER_ID, filter.serverId());
        if(null != filter.userId()) parameters.put(USER_ID, filter.userId());
        if(null != filter.type()) parameters.put(TYPE, filter.type().name());
        if(null != filter.tickerOrPair()) parameters.put(TICKER_OR_PAIR_ARGUMENT, filter.tickerOrPair());
        return parameters;
    }

    @NotNull
    static CharSequence asSearchFilter(@NotNull SelectionFilter filter) {
        var and = " AND ";
        var builder = new StringBuilder(64)
                .append(CLIENT_TYPE).append("=:").append(CLIENT_TYPE);
        if(null != filter.serverId())
            builder.append(and).append(SERVER_ID).append("=:").append(SERVER_ID);
        if(null != filter.userId())
            builder.append(and).append(USER_ID).append("=:").append(USER_ID);
        if(null != filter.type())
            builder.append(and).append(TYPE).append("=:").append(TYPE);
        if(null != filter.tickerOrPair())
            builder.append(and).append(PAIR).append(" LIKE '%'||:").append(TICKER_OR_PAIR_ARGUMENT).append("||'%'");
        return builder;
    }

    @NotNull
    static Map<String, Object> updateParametersOf(@NotNull Alert alert, @NotNull Set<UpdateField> fields) {
        requireNonNull(alert);
        var parameters = new HashMap<String, Object>();
        fields.forEach(field -> {
            switch (field) {
                case SERVER_ID ->       parameters.put(SERVER_ID, alert.serverId);
                case LISTENING_DATE ->  parameters.put(LISTENING_DATE, alert.listeningDate);
                case FROM_PRICE ->      Objects.equals(parameters.put(FROM_PRICE, alert.fromPrice), parameters.put(FROM_PRICE_SCALE, alert.fromPriceScale));
                case TO_PRICE ->        Objects.equals(parameters.put(TO_PRICE, alert.toPrice), parameters.put(TO_PRICE_SCALE, alert.toPriceScale));
                case FROM_DATE ->       parameters.put(FROM_DATE, alert.fromDate);
                case TO_DATE ->         parameters.put(TO_DATE, alert.toDate);
                case MESSAGE ->         parameters.put(MESSAGE, alert.message);
                case MARGIN ->          Objects.equals(parameters.put(MARGIN, alert.margin), parameters.put(MARGIN_SCALE, alert.marginScale));
                case REPEAT ->          parameters.put(REPEAT, alert.repeat);
                case SNOOZE ->          parameters.put(SNOOZE, alert.snooze);
            }
        });
        return parameters;
    }

    @NotNull
    static CharSequence asUpdateQuery(@NotNull Collection<String> fields) {
        if(fields.isEmpty()) {
            throw new IllegalArgumentException("Empty update parameters values");
        }
        var builder = new StringBuilder(fields.size() * 24);
        Supplier<StringBuilder> separator = () -> builder.append(builder.isEmpty() ? "" : ",");
        fields.forEach(field -> separator.get().append(field).append("=:").append(field));
        return builder;
    }

    @Override
    public long fetchAlertsWithoutMessageByExchangeAndPairHavingPastListeningDateWithActiveRange(@NotNull String exchange, @NotNull String pair, long now, long rangeEndAfter, int checkPeriodMin, @NotNull Consumer<Stream<Alert>> alertsConsumer) {
        LOGGER.debug("fetchAlertsWithoutMessageByExchangeAndPairHavingPastListeningDateWithActiveRange {} {} {} {}", exchange, pair, now, checkPeriodMin);
        return fetch(SQL.SELECT_WITHOUT_MESSAGE_BY_EXCHANGE_AND_PAIR_HAVING_PAST_LISTENING_DATE_WITH_ACTIVE_RANGE,
                Alert.class, Map.of(EXCHANGE, exchange, PAIR, pair, RANGE_END_AFTER_ARGUMENT, requireEpoch(rangeEndAfter), NOW_PLUS_ONE_SECOND_ARGUMENT, requireEpoch(now) + Dates.ONE_SECOND_MILLIS, NOW_PLUS_DELTA_ARGUMENT, now + (60_000L * Math.ceilDiv(requirePositive(checkPeriodMin), 2))), alertsConsumer);
    }

    @Override
    public long fetchAlertsWithoutMessageHavingRepeatNegativeAndLastTriggerBeforeOrNullAndCreationBefore(long expirationDate, @NotNull Consumer<Stream<Alert>> alertsConsumer) {
        LOGGER.debug("fetchAlertsWithoutMessageHavingRepeatNegativeAndLastTriggerBeforeOrNullAndCreationBefore {}", expirationDate);
        return fetch(SQL.SELECT_WITHOUT_MESSAGE_HAVING_REPEAT_NEGATIVE_AND_LAST_TRIGGER_BEFORE_OR_NULL_AND_CREATION_BEFORE, Alert.class,
                Map.of(EXPIRATION_DATE_ARGUMENT, requireEpoch(expirationDate)), alertsConsumer);
    }

    @Override
    public long fetchAlertsWithoutMessageByTypeHavingToDateBefore(@NotNull Type type, long expirationDate, @NotNull Consumer<Stream<Alert>> alertsConsumer) {
        LOGGER.debug("fetchAlertsWithoutMessageByTypeHavingToDateBefore {} {}", type, expirationDate);
        return fetch(SQL.SELECT_WITHOUT_MESSAGE_BY_TYPE_HAVING_TO_DATE_BEFORE, Alert.class,
                Map.of(TYPE, type, EXPIRATION_DATE_ARGUMENT, requireEpoch(expirationDate)), alertsConsumer);
    }

    @Override
    @NotNull
    public Map<String, Set<String>> getPairsByExchangesHavingPastListeningDateWithActiveRange(long now, int checkPeriodMin) {
        LOGGER.debug("getPairsByExchangesHavingPastListeningDateWithActiveRange {} {}", now, checkPeriodMin);
        return queryCollect(SQL.SELECT_PAIRS_EXCHANGES_HAVING_PAST_LISTENING_DATE_WITH_ACTIVE_RANGE,
                Map.of(RANGE_END_AFTER_ARGUMENT, requireEpoch(now), NOW_PLUS_ONE_SECOND_ARGUMENT, now + Dates.ONE_SECOND_MILLIS, NOW_PLUS_DELTA_ARGUMENT, now + (60_000L * Math.ceilDiv(requirePositive(checkPeriodMin), 2))),
                groupingBy(
                        rowView -> rowView.getColumn(EXCHANGE, String.class),
                        mapping(rowView -> rowView.getColumn(PAIR, String.class), toSet())));
    }

    @Override
    @NotNull
    public List<Long> getUserIdsByServerId(@NotNull ClientType clientType, long serverId) {
        LOGGER.debug("getUserIdsByServerId {} {}", clientType, serverId);
        return query(SELECT_USER_ID_BY_SERVER_ID_AND_CLIENT_TYPE, Long.class, Map.of(CLIENT_TYPE, clientType.shortName, SERVER_ID, serverId));
    }

    @Override
    public Optional<Alert> getAlert(@NotNull ClientType clientType, long alertId) {
        LOGGER.debug("getAlert {} {}", clientType, alertId);
        return findOne(SQL.SELECT_BY_ID_AND_CLIENT_TYPE, Alert.class,
                Map.of(ID, alertId, CLIENT_TYPE, clientType.shortName));
    }

    @Override
    public Optional<Alert> getAlertWithoutMessage(@NotNull ClientType clientType, long alertId) {
        LOGGER.debug("getAlertWithoutMessage {} {}", clientType, alertId);
        return findOne(SQL.SELECT_WITHOUT_MESSAGE_BY_ID_AND_CLIENT_TYPE, Alert.class,
                Map.of(ID, alertId, CLIENT_TYPE, clientType.shortName));
    }

    @Override
    @NotNull
    public Map<Long, String> getAlertMessages(@NotNull LongStream alertIds) {
        var alertIdList = alertIds.boxed().toList();
        LOGGER.debug("getAlertMessages {}", alertIdList);
        if(alertIdList.isEmpty()) {
            return emptyMap();
        }
        return queryMap(SQL.SELECT_ID_MESSAGE_HAVING_ID_IN, new GenericType<>() {}, query -> query.bindList("ids", alertIdList), ID, MESSAGE);
    }

    @Override
    public long countAlerts(@NotNull SelectionFilter filter) {
        LOGGER.debug("countAlerts {}", filter);
        return queryOneLong(SQL.COUNT_ALERTS_OF_SELECTION + asSearchFilter(filter), parametersOf(filter));
    }

    @NotNull
    @Override
    public List<Alert> getAlertsOrderByPairUserIdId(@NotNull SelectionFilter filter, long offset, long limit) {
        LOGGER.debug("getAlertsOrderByPairUserIdId {} {} {}", filter, offset, limit);
        var parameters = parametersOf(filter);
        parameters.put(OFFSET_ARGUMENT, requirePositive(offset));
        parameters.put(LIMIT_ARGUMENT, requireStrictlyPositive(limit));
        String sql = SQL.ALERTS_OF_SELECTION + asSearchFilter(filter);
        sql += null != filter.userId() ? ORDER_BY_PAIR_ID_WITH_OFFSET_LIMIT : ORDER_BY_PAIR_USER_ID_ID_WITH_OFFSET_LIMIT;
        return query(sql, Alert.class, parameters);
    }

    @Override
    public long addAlert(@NotNull Alert alert) {
        if(NEW_ALERT_ID != alert.id) {
            throw new IllegalArgumentException("Alert id must be new (0) : " + alert);
        }
        var alertWithId = alert.withId(idGenerator::getAndIncrement);
        LOGGER.debug("addAlert {}", alert);
        update(SQL.INSERT_ALERT_FIELDS_MAPPING, query -> bindAlertFields(alertWithId, query));
        return alertWithId.id;
    }

    @Override
    public void update(@NotNull Alert alert, @NotNull Set<UpdateField> fields) {
        LOGGER.debug("update {} {}", fields, alert);
        var parameters = updateParametersOf(alert, fields);
        String sql = SQL.UPDATE_ALERT_FIELDS_BY_ID.replace("{}", asUpdateQuery(parameters.keySet()));
        parameters.put(ID, alert.id);
        update(sql, parameters);
    }

    @Override
    public long updateServerIdOf(@NotNull SelectionFilter filter, long newServerId) {
        LOGGER.debug("updateServerIdOf {} {}", filter, newServerId);
        var parameters = parametersOf(filter);
        parameters.put(NEW_SERVER_ID_ARGUMENT, newServerId);
        return update(SQL.UPDATE_ALERTS_SERVER_ID_OF_SELECTION + asSearchFilter(filter), parameters);
    }

    @Override
    public void delete(@NotNull ClientType clientType, long alertId) {
        LOGGER.debug("delete {} {}", clientType, alertId);
        update(SQL.DELETE_BY_ID_AND_CLIENT_TYPE, Map.of(ID, alertId, CLIENT_TYPE, clientType.shortName));
    }

    @Override
    public long delete(@NotNull SelectionFilter filter) {
        LOGGER.debug("delete {}", filter);
        return update(SQL.DELETE_BY_SELECTION + asSearchFilter(filter), parametersOf(filter));
    }

    @Override
    public void matchedAlertBatchUpdates(long now, @NotNull Consumer<BatchEntry> updater) {
        LOGGER.debug("matchedAlertBatchUpdates");
        batchUpdates(updater, SQL.UPDATE_ALERT_SET_LISTENING_DATE_LAST_TRIGGER_NOW_MARGIN_ZERO_DECREMENT_REPEAT,
                Map.of(NOW_MS_ARGUMENT, requireEpoch(now)));
    }

    @Override
    public void marginAlertBatchUpdates(long now, @NotNull Consumer<BatchEntry> updater) {
        LOGGER.debug("marginAlertBatchUpdates");
        batchUpdates(updater, SQL.UPDATE_ALERT_SET_LAST_TRIGGER_MARGIN_ZERO,
                Map.of(LAST_TRIGGER, requireEpoch(now)));
    }

    @Override
    public void delete(@NotNull Consumer<BatchEntry> deleter) {
        LOGGER.debug("batchDelete");
        batchUpdates(deleter, SQL.DELETE_BY_ID, emptyMap());
    }
}
