package org.sbot.services.dao.sql;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jdbi.v3.core.Handle;
import org.jdbi.v3.core.mapper.RowMapper;
import org.jdbi.v3.core.statement.SqlStatement;
import org.jdbi.v3.core.statement.StatementContext;
import org.jetbrains.annotations.NotNull;
import org.sbot.entities.chart.KLine;
import org.sbot.services.dao.BatchEntry;
import org.sbot.services.dao.LastCandlesticksDao;
import org.sbot.services.dao.sql.jdbi.AbstractJDBI;
import org.sbot.services.dao.sql.jdbi.JDBIRepository;
import org.sbot.services.dao.sql.jdbi.JDBITransactionHandler;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

import static java.util.Collections.emptyMap;
import static java.util.Objects.requireNonNull;
import static java.util.stream.Collectors.*;
import static org.sbot.services.dao.sql.LastCandlesticksSQLite.SQL.Fields.*;
import static org.sbot.utils.ArgumentValidator.*;

public final class LastCandlesticksSQLite extends AbstractJDBI implements LastCandlesticksDao {

    private static final Logger LOGGER = LogManager.getLogger(LastCandlesticksSQLite.class);

    interface SQL {

        interface Fields {
            String EXCHANGE = "exchange";
            String PAIR = "pair";
            String OPEN_TIME = "open_time";
            String CLOSE_TIME = "close_time";
            String OPEN = "open";
            String OPEN_SCALE = "open_scale";
            String CLOSE = "close";
            String CLOSE_SCALE = "close_scale";
            String HIGH = "high";
            String HIGH_SCALE = "high_scale";
            String LOW = "low";
            String LOW_SCALE = "low_scale";
        }

        String CREATE_TABLE = """
                CREATE TABLE IF NOT EXISTS last_candlesticks (
                exchange VARCHAR(32) NOT NULL,
                pair VARCHAR(%d) NOT NULL,
                open_time BIGINT NOT NULL,
                close_time BIGINT NOT NULL,
                open BIGINT NOT NULL,
                open_scale TINYINT NOT NULL,
                close BIGINT NOT NULL,
                close_scale TINYINT NOT NULL,
                high BIGINT NOT NULL,
                high_scale TINYINT NOT NULL,
                low BIGINT NOT NULL,
                low_scale TINYINT NOT NULL,
                PRIMARY KEY (exchange, pair))
                """.formatted(PAIR_MAX_LENGTH);

        String SELECT_PAIRS_EXCHANGES = "SELECT DISTINCT exchange,pair FROM last_candlesticks";
        String SELECT_BY_PAIR = "SELECT open_time,close_time,open,open_scale,close,close_scale,high,high_scale,low,low_scale FROM last_candlesticks WHERE exchange=:exchange AND pair=:pair";
        String SELECT_CLOSE_TIME_BY_PAIR = "SELECT close_time FROM last_candlesticks WHERE exchange=:exchange AND pair=:pair";
        String INSERT_LAST_CANDLESTICK = "INSERT INTO last_candlesticks (exchange,pair,open_time,close_time,open,open_scale,close,close_scale,high,high_scale,low,low_scale) VALUES (:exchange,:pair,:open_time,:close_time,:open,:open_scale,:close,:close_scale,:high,:high_scale,:low,:low_scale)";
        String UPDATE_LAST_CANDLESTICK = "UPDATE last_candlesticks SET open_time=:open_time,close_time=:close_time,open=:open,open_scale=:open_scale,close=:close,close_scale=:close_scale,high=:high,high_scale=:high_scale,low=:low,low_scale=:low_scale WHERE exchange=:exchange AND pair=:pair";
        String DELETE_BY_EXCHANGE_PAIR = "DELETE FROM last_candlesticks WHERE exchange=:exchange AND pair=:pair";
    }

    public static final class CandlestickMapper implements RowMapper<KLine> {
        @Override
        public KLine map(ResultSet rs, StatementContext ctx) throws SQLException {
            KLine kLine = KLine.empty();
            kLine.openTime(rs.getLong(OPEN_TIME));
            kLine.closeTime(rs.getLong(CLOSE_TIME));
            kLine.openValue(rs.getLong(OPEN));
            kLine.openScale(rs.getByte(OPEN_SCALE));
            kLine.closeValue(rs.getLong(CLOSE));
            kLine.closeScale(rs.getByte(CLOSE_SCALE));
            kLine.highValue(rs.getLong(HIGH));
            kLine.highScale(rs.getByte(HIGH_SCALE));
            kLine.lowValue(rs.getLong(LOW));
            kLine.lowScale(rs.getByte(LOW_SCALE));
            return kLine;
        }
    }

    private static void bindCandlestickFields(@NotNull String exchange, @NotNull String pair, @NotNull KLine kLine, @NotNull SqlStatement<?> query) {
        query.bind(EXCHANGE, requireRealExchange(exchange).shortName);
        query.bind(PAIR, requirePairFormat(pair));
        query.bind(OPEN_TIME, requirePositive(kLine.openTime()));
        query.bind(CLOSE_TIME, requirePositive(kLine.closeTime()));
        query.bind(OPEN, requirePositive(kLine.openValue()));
        query.bind(OPEN_SCALE, kLine.openScale());
        query.bind(CLOSE, requirePositive(kLine.closeValue()));
        query.bind(CLOSE_SCALE, kLine.closeScale());
        query.bind(HIGH, requirePositive(kLine.highValue()));
        query.bind(HIGH_SCALE, kLine.highScale());
        query.bind(LOW, requirePositive(kLine.lowValue()));
        query.bind(LOW_SCALE, kLine.lowScale());
    }

    public LastCandlesticksSQLite(@NotNull JDBIRepository repository) {
        super(repository, new CandlestickMapper());
        LOGGER.debug("Loading SQLite storage for last_candlesticks");
    }

    LastCandlesticksSQLite(@NotNull AbstractJDBI abstractJDBI, @NotNull JDBITransactionHandler transactionHandler) {
        super(abstractJDBI, transactionHandler);
    }

    @Override
    public LastCandlesticksSQLite withHandler(@NotNull JDBITransactionHandler transactionHandler) {
        return new LastCandlesticksSQLite(this, transactionHandler);
    }

    @Override
    protected void setupTable(@NotNull Handle handle) {
        handle.execute(SQL.CREATE_TABLE);
        ensureVarcharLength(handle, "last_candlesticks", PAIR, PAIR_MAX_LENGTH);
    }


    @Override
    @NotNull
    public Map<String, Set<String>> getPairsByExchanges() {
        LOGGER.debug("getPairsByExchanges");
        return queryCollect(SQL.SELECT_PAIRS_EXCHANGES, emptyMap(),
                groupingBy(
                        rowView -> rowView.getColumn(EXCHANGE, String.class),
                        mapping(rowView -> rowView.getColumn(PAIR, String.class), toSet())));
    }

    @Override
    public Optional<Long> getLastCandlestickCloseTime(@NotNull String exchange, @NotNull String pair) {
        LOGGER.debug("getLastCandlestickCloseTime {} {}", exchange, pair);
        return findOne(SQL.SELECT_CLOSE_TIME_BY_PAIR, Long.class, Map.of(EXCHANGE, requireRealExchange(exchange).shortName, PAIR, requirePairFormat(pair)));
    }

    @Override
    public Optional<KLine> getLastCandlestick(@NotNull String exchange, @NotNull String pair) {
        LOGGER.debug("getLastCandlestick {} {}", exchange, pair);
        return findOne(SQL.SELECT_BY_PAIR, KLine.class, Map.of(EXCHANGE, requireRealExchange(exchange).shortName, PAIR, requirePairFormat(pair)));
    }

    @Override
    public void setLastCandlestick(@NotNull String exchange, @NotNull String pair, @NotNull KLine kLine) {
        LOGGER.debug("setLastCandlestick {} {} {}", exchange, pair, kLine);
        requireRealExchange(exchange); requireNonNull(pair); requireNonNull(kLine);
        update(SQL.INSERT_LAST_CANDLESTICK, query -> bindCandlestickFields(exchange, pair, kLine, query));
    }

    @Override
    public void updateLastCandlestick(@NotNull String exchange, @NotNull String pair, @NotNull KLine kLine) {
        LOGGER.debug("updateLastCandlestick {} {} {}", exchange, pair, kLine);
        requireRealExchange(exchange); requireNonNull(pair); requireNonNull(kLine);
        update(SQL.UPDATE_LAST_CANDLESTICK, query -> bindCandlestickFields(exchange, pair, kLine, query));
    }

    @Override
    public void delete(@NotNull Consumer<BatchEntry> deleter) {
        LOGGER.debug("delete");
        batchUpdates(deleter, SQL.DELETE_BY_EXCHANGE_PAIR, emptyMap());
    }
}
