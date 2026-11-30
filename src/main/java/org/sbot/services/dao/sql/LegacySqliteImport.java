package org.sbot.services.dao.sql;

import org.sbot.entities.FieldParser;
import org.sbot.entities.alerts.Alert;
import org.sbot.entities.chart.KLine;
import org.sbot.entities.notifications.*;
import org.sbot.exchanges.Exchange;
import org.sbot.services.matching.MatchingService.MatchingAlert.MatchingStatus;
import org.sbot.utils.MutableDecimal;
import org.sbot.utils.MutableDecimalParser;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static org.sbot.entities.alerts.Alert.Field.*;
import static org.sbot.entities.notifications.Notification.SOH_STRING;
import static org.sbot.utils.ArgumentValidator.*;

/** Copies the old SQLite storage into a fresh HSQLDB database without launching the bot. */
public final class LegacySqliteImport {

    public record Counts(long users, long servers, long alerts, long checkpoints, long notifications) {}

    private static final String USERS = "discord_user_id,locale,timezone,last_access";
    private static final String SERVERS = "discord_server_id,timezone,channel,role,admin_role,last_access";
    private static final String OLD_CHECKPOINTS = "exchange,pair,open_time,close_time,open,close,high,low";
    private static final String CHECKPOINTS = "exchange,pair,open_time,close_time,open,open_scale,close,close_scale,high,high_scale,low,low_scale";
    private static final String NOTIFICATIONS = "id,creation_date,status,type,recipient_type,recipient_id,locale,fields";

    // This order is part of the old MATCHED/MARGIN on-disk payload.
    private static final List<Alert.Field> OLD_ALERT_FIELDS = List.of(
            ID, TYPE, CLIENT_TYPE, USER_ID, SERVER_ID, CREATION_DATE, LISTENING_DATE, LAST_TRIGGER,
            EXCHANGE, PAIR, MESSAGE, FROM_PRICE, TO_PRICE, FROM_DATE, TO_DATE, MARGIN, REPEAT, SNOOZE);
    private static final List<Alert.Field> ALERT_FIELDS = List.of(Alert.Field.values());

    private LegacySqliteImport() {}

    public static Counts migrate(Path sourceFile, Path newHsqldbPrefix) throws IOException, SQLException {
        Path source = sourceFile.toRealPath();
        if (!Files.isRegularFile(source)) {
            throw new IOException("The SQLite source must be a regular database file.");
        }
        requireClosedSqliteFile(source);
        Path prefix = newHsqldbPrefix.toAbsolutePath().normalize();
        if (prefix.toString().contains(";") || prefix.getFileName() == null || prefix.equals(source)) {
            throw new IOException("Choose a different HSQLDB destination prefix with no semicolons.");
        }
        requireNewDatabase(prefix);
        try (var sqlite = DriverManager.getConnection("jdbc:sqlite:" + source.toUri().toASCIIString() + "?mode=ro&immutable=1")) {
            sqlite.setAutoCommit(false);
            verifySchema(sqlite);
            long nextNotification = nextNotificationId(sqlite);

            Files.createDirectories(prefix.getParent());
            String url = "jdbc:hsqldb:file:" + prefix + ";hsqldb.tx=mvcc";
            try (var hsql = DriverManager.getConnection(url, "SA", "");
                 var shutdown = new ShutDownHsql(hsql)) {
                setup(hsql, nextNotification);
                return importRows(sqlite, hsql);
            }
        }
    }

    private static void requireClosedSqliteFile(Path source) throws IOException {
        for (String suffix : List.of("-wal", "-journal")) {
            Path journal = Path.of(source + suffix);
            if (Files.exists(journal) && Files.size(journal) != 0) {
                throw new IOException("SQLite still has an active " + suffix + " file. Stop the old bot and close or checkpoint the database before importing.");
            }
        }
    }

    private static void requireNewDatabase(Path prefix) throws IOException {
        for (String suffix : List.of(".properties", ".script", ".data", ".log", ".backup", ".lobs", ".lck", ".tmp",
                ".properties.new", ".script.new", ".data.new", ".backup.new")) {
            if (Files.exists(Path.of(prefix + suffix), NOFOLLOW_LINKS)) {
                throw new IOException("The HSQLDB destination already exists. Choose an unused database prefix.");
            }
        }
    }

    private static void verifySchema(Connection source) throws SQLException {
        for (var table : List.of(
                new Table("user_settings", USERS), new Table("server_settings", SERVERS),
                new Table("alerts", alertColumns(OLD_ALERT_FIELDS)), new Table("last_candlesticks", OLD_CHECKPOINTS),
                new Table("notifications", NOTIFICATIONS))) {
            var actual = new HashSet<String>();
            try (var statement = source.createStatement();
                 var columns = statement.executeQuery("PRAGMA table_info(" + table.name + ")")) {
                while (columns.next()) {
                    actual.add(columns.getString("name"));
                }
            }
            if (!actual.equals(Set.of(table.columns.split(",")))) {
                throw new SQLException("The SQLite source does not have the supported SpotBot schema for " + table.name + ".");
            }
        }
    }

    private static long nextNotificationId(Connection sqlite) throws SQLException {
        String query = """
                SELECT MAX(id) FROM (
                    SELECT COALESCE(MAX(id), 0) AS id FROM notifications
                    UNION ALL SELECT seq FROM sqlite_sequence WHERE name = 'notifications'
                )
                """;
        try (var statement = sqlite.createStatement(); var rows = statement.executeQuery(query)) {
            if (!rows.next() || rows.getLong(1) == Long.MAX_VALUE) {
                throw new SQLException("The old notification sequence has no remaining IDs.");
            }
            return rows.getLong(1) + 1;
        }
    }

    private static void setup(Connection target, long nextNotification) throws SQLException {
        try (var statement = target.createStatement()) {
            statement.execute(UserSettingsSQLite.SQL.CREATE_TABLE);
            statement.execute(ServerSettingsSQLite.SQL.CREATE_TABLE);
            statement.execute(AlertsSQLite.SQL.CREATE_TABLE);
            statement.execute(LastCandlesticksSQLite.SQL.CREATE_TABLE);
            statement.execute(NotificationsSQLite.SQL.CREATE_TABLE);
            for (String table : List.of("alerts", "user_settings", "server_settings", "last_candlesticks", "notifications")) {
                try (var rows = statement.executeQuery("SELECT COUNT(*) FROM " + table)) {
                    if (rows.next() && rows.getLong(1) != 0) {
                        throw new SQLException("The HSQLDB destination is populated. Choose an unused database prefix.");
                    }
                }
            }
            statement.execute("ALTER TABLE notifications ALTER COLUMN id RESTART WITH " + nextNotification);
        }
    }

    private static Counts importRows(Connection source, Connection target) throws SQLException {
        target.setAutoCommit(false);
        try {
            long users = copy(source, target, "user_settings", USERS, USERS, LegacySqliteImport::userSettings);
            long servers = copy(source, target, "server_settings", SERVERS, SERVERS, LegacySqliteImport::serverSettings);
            long alerts = copy(source, target, "alerts", alertColumns(OLD_ALERT_FIELDS), alertColumns(ALERT_FIELDS),
                    LegacySqliteImport::alert);
            long checkpoints = copy(source, target, "last_candlesticks", OLD_CHECKPOINTS, CHECKPOINTS,
                    LegacySqliteImport::checkpoint);
            long notifications = copy(source, target, "notifications", NOTIFICATIONS, NOTIFICATIONS,
                    LegacySqliteImport::notification);
            target.commit();
            return new Counts(users, servers, alerts, checkpoints, notifications);
        } catch (SQLException | RuntimeException failure) {
            try {
                target.rollback();
            } catch (SQLException rollback) {
                failure.addSuppressed(rollback);
            }
            throw failure;
        }
    }

    private static long copy(Connection source, Connection target, String table, String from, String to,
                             ConvertRow convert) throws SQLException {
        int parameters = to.split(",").length;
        String values = "?,".repeat(parameters - 1) + "?";
        long count = 0;
        try (var select = source.createStatement();
             var rows = select.executeQuery("SELECT " + from + " FROM " + table);
             var insert = target.prepareStatement("INSERT INTO " + table + " (" + to + ") VALUES (" + values + ")")) {
            while (rows.next()) {
                try {
                    List<?> mapped = convert.map(rows);
                    for (int i = 0; i < parameters; i++) {
                        insert.setObject(i + 1, mapped.get(i));
                    }
                    insert.executeUpdate();
                    count++;
                } catch (RuntimeException | SQLException error) {
                    String key = rows.getString(1);
                    if (table.equals("last_candlesticks")) {
                        key += " " + rows.getString(2);
                    }
                    throw new SQLException("Could not import " + table + " row " + key + ": " + error.getMessage()
                            + ". No data rows were imported. Correct the source copy and choose a fresh destination.", error);
                }
            }
        }
        return count;
    }

    private static List<?> userSettings(ResultSet row) throws SQLException {
        String tag = row.getString("locale");
        new Locale.Builder().setLanguageTag(tag).build();
        String timezone = row.getString("timezone");
        ZoneId.of(timezone, ZoneId.SHORT_IDS);
        return List.of(requirePositive(Long.parseLong(row.getString("discord_user_id"))), tag, timezone,
                requiredDate(row.getString("last_access"), "last_access"));
    }

    private static List<?> serverSettings(ResultSet row) throws SQLException {
        String timezone = row.getString("timezone");
        ZoneId.of(timezone, ZoneId.SHORT_IDS);
        return List.of(requirePositive(Long.parseLong(row.getString("discord_server_id"))), timezone,
                requireSettingsMaxLength(row.getString("channel")), requireSettingsMaxLength(row.getString("role")),
                requireSettingsMaxLength(row.getString("admin_role")), requiredDate(row.getString("last_access"), "last_access"));
    }

    private static List<?> alert(ResultSet row) throws SQLException {
        var values = new ArrayList<String>(OLD_ALERT_FIELDS.size());
        for (var field : OLD_ALERT_FIELDS) {
            values.add(row.getString(column(field)));
        }
        var imported = importAlert(values);
        var result = new ArrayList<>(ALERT_FIELDS.size());
        for (var field : ALERT_FIELDS) {
            var value = imported.get(field);
            result.add(value instanceof Number ? value : FieldParser.format(value));
        }
        return result;
    }

    private static EnumMap<Alert.Field, Object> importAlert(List<String> legacy) {
        var fields = new EnumMap<Alert.Field, Object>(Alert.Field.class);
        Alert.Type type = Alert.Type.valueOf(legacy.get(OLD_ALERT_FIELDS.indexOf(TYPE)));
        boolean reminder = type == Alert.Type.remainder;

        for (int i = 0; i < OLD_ALERT_FIELDS.size(); i++) {
            var field = OLD_ALERT_FIELDS.get(i);
            String value = legacy.get(i);
            switch (field) {
                case ID -> fields.put(field, existingId(value));
                case CREATION_DATE -> fields.put(field, requiredDate(value, column(field)));
                case LISTENING_DATE, LAST_TRIGGER, FROM_DATE, TO_DATE -> fields.put(field, optionalDate(value, column(field)));
                case FROM_PRICE -> putPrice(fields, field, FROM_PRICE_SCALE, value, reminder);
                case TO_PRICE -> putPrice(fields, field, TO_PRICE_SCALE, value, reminder);
                case MARGIN -> putPrice(fields, field, MARGIN_SCALE, value, false);
                case EXCHANGE -> fields.put(field, reminder && "@r".equals(value) ? Exchange.VIRTUAL.shortName : value);
                case MESSAGE -> fields.put(field, value == null ? "" : value);
                default -> fields.put(field, field.parse(value));
            }
        }
        requirePositive((long) fields.get(USER_ID));
        requirePositive((long) fields.get(SERVER_ID));
        if (reminder && (!(Exchange.VIRTUAL.shortName.equals(fields.get(EXCHANGE))) || (long) fields.get(FROM_DATE) == 0
                || (long) fields.get(TO_DATE) != 0 || (long) fields.get(FROM_PRICE) != 0
                || (long) fields.get(TO_PRICE) != 0 || (long) fields.get(MARGIN) != 0)) {
            throw new IllegalArgumentException("invalid reminder exchange, date, price, or margin");
        }
        if (!reminder) {
            requireRealExchange((String) fields.get(EXCHANGE));
        }
        var validated = Alert.of(new HashMap<>(fields));
        return new EnumMap<>(validated.fieldsMap());
    }

    private static void putPrice(EnumMap<Alert.Field, Object> fields, Alert.Field valueField, Alert.Field scaleField,
                                 String text, boolean optional) {
        Price price = optional && missing(text) ? new Price(0, (byte) 0) : price(text, column(valueField));
        fields.put(valueField, price.mantissa);
        fields.put(scaleField, price.exponent);
    }

    private static List<?> checkpoint(ResultSet row) throws SQLException {
        long openTime = requiredDate(row.getString("open_time"), "open_time");
        long closeTime = requiredDate(row.getString("close_time"), "close_time");
        Price open = price(row.getString("open"), "open");
        Price close = price(row.getString("close"), "close");
        Price high = price(row.getString("high"), "high");
        Price low = price(row.getString("low"), "low");
        String exchange = requireRealExchange(row.getString("exchange")).shortName;
        String pair = requirePairFormat(row.getString("pair"));

        KLine candle = KLine.empty();
        candle.openTime(openTime);
        candle.closeTime(closeTime);
        candle.openValue(open.mantissa);
        candle.closeValue(close.mantissa);
        candle.highValue(high.mantissa);
        candle.lowValue(low.mantissa);
        candle.openScale(open.exponent);
        candle.closeScale(close.exponent);
        candle.highScale(high.exponent);
        candle.lowScale(low.exponent);
        candle.validate(MutableDecimal.empty());
        return List.of(exchange, pair, openTime, closeTime, open.mantissa, open.exponent,
                close.mantissa, close.exponent, high.mantissa, high.exponent, low.mantissa, low.exponent);
    }

    private static List<?> notification(ResultSet row) throws SQLException {
        long id = existingId(row.getString("id"));
        long created = requiredDate(row.getString("creation_date"), "creation_date");
        var status = Notification.NotificationStatus.valueOf(row.getString("status"));
        var type = Notification.NotificationType.valueOf(row.getString("type"));
        String rawRecipient = row.getString("recipient_type");
        var recipient = RecipientType.SHORTNAMES.get(rawRecipient);
        if (recipient == null) {
            throw new IllegalArgumentException("unsupported notification recipient type");
        }
        String recipientId = row.getString("recipient_id");
        requireStrictlyPositive(Long.parseLong(recipientId));
        String tag = row.getString("locale");
        Locale locale = new Locale.Builder().setLanguageTag(tag).build();
        String fields = row.getString("fields");
        Notification converted = switch (type) {
            case MATCHED, MARGIN -> {
                fields = matchingFields(fields);
                yield new MatchingNotification(id, created, status,
                        type == Notification.NotificationType.MATCHED ? MatchingStatus.MATCHED : MatchingStatus.MARGIN,
                        recipient, recipientId, locale, fields);
            }
            case UPDATED -> {
                checkFieldCount(fields, UpdatedNotification.Field.values().length);
                yield new UpdatedNotification(id, created, status, recipient, recipientId, locale, fields);
            }
            case DELETED -> {
                checkFieldCount(fields, DeletedNotification.Field.values().length);
                yield new DeletedNotification(id, created, status, recipient, recipientId, locale, fields);
            }
            case MIGRATED -> {
                checkFieldCount(fields, MigratedNotification.Field.values().length);
                yield new MigratedNotification(id, created, status, recipient, recipientId, locale, fields);
            }
        };
        converted.asMessage();
        return List.of(id, created, status.name(), type.name(), rawRecipient, recipientId, tag, fields);
    }

    private static String matchingFields(String serialized) {
        String[] values = checkFieldCount(serialized, 3 + OLD_ALERT_FIELDS.size());
        var fields = new ArrayList<String>(3 + ALERT_FIELDS.size());
        boolean hasLastClose = !missing(values[0]);
        if (hasLastClose != !missing(values[1])) {
            throw new IllegalArgumentException("incomplete previous close in a matching notification");
        }
        if (hasLastClose) {
            Price close = price(values[0], "last_close");
            String plain = MutableDecimal.of(close.mantissa, close.exponent).toString();
            MutableDecimalParser.parse(plain); // the current notification reader must be able to recover it
            fields.add(plain);
            fields.add(Long.toString(requiredDate(values[1], "last_close_time")));
        } else {
            fields.add("");
            fields.add("");
        }
        fields.add(Long.toString(requiredDate(values[2], "matching last_trigger")));
        List<String> alert = Arrays.asList(values).subList(3, values.length);
        var imported = importAlert(alert);
        for (var field : ALERT_FIELDS) {
            fields.add(FieldParser.format(imported.get(field)));
        }
        return String.join(SOH_STRING, fields);
    }

    private static String[] checkFieldCount(String fields, int expected) {
        var split = fields.split(SOH_STRING, -1);
        if (split.length != expected) {
            throw new IllegalArgumentException("unexpected legacy notification field count");
        }
        return split;
    }

    private static Price price(String text, String field) {
        if (missing(text)) {
            throw new IllegalArgumentException("missing " + field);
        }
        try {
            BigDecimal value = new BigDecimal(text).stripTrailingZeros();
            long exponent = -(long) value.scale();
            int storedExponent = (int) Math.min(exponent, Byte.MAX_VALUE);
            if (value.signum() < 0 || exponent < Byte.MIN_VALUE || value.precision() + exponent - storedExponent > 19) {
                throw new ArithmeticException();
            }
            long coefficient = value.setScale(-storedExponent).unscaledValue().longValueExact();
            return new Price(coefficient, (byte) storedExponent);
        } catch (ArithmeticException | NumberFormatException error) {
            throw new IllegalArgumentException(field + " cannot be represented exactly in the new decimal format", error);
        }
    }

    private static long existingId(String text) {
        long id = requireStrictlyPositive(Long.parseLong(text));
        if (id == Long.MAX_VALUE) {
            throw new IllegalArgumentException("ID leaves no room for new entries");
        }
        return id;
    }

    private static long requiredDate(String text, String field) {
        if (missing(text)) {
            throw new IllegalArgumentException("missing " + field);
        }
        try {
            return requireEpoch(Long.parseLong(text));
        } catch (IllegalArgumentException error) {
            throw new IllegalArgumentException(field + " must be a positive Unix timestamp in milliseconds", error);
        }
    }

    private static long optionalDate(String text, String field) {
        return missing(text) ? Alert.NO_DATE : requiredDate(text, field);
    }

    private static boolean missing(String text) {
        return text == null || text.isEmpty();
    }

    private static String alertColumns(List<Alert.Field> fields) {
        return fields.stream().map(LegacySqliteImport::column).collect(Collectors.joining(","));
    }

    private static String column(Alert.Field field) {
        return field.name().toLowerCase(Locale.ROOT);
    }

    @FunctionalInterface
    private interface ConvertRow {
        List<?> map(ResultSet row) throws SQLException;
    }

    private record Price(long mantissa, byte exponent) {}
    private record Table(String name, String columns) {}

    private record ShutDownHsql(Connection connection) implements AutoCloseable {
        @Override
        public void close() throws SQLException {
            try (var statement = connection.createStatement()) {
                statement.execute("SHUTDOWN");
            }
        }
    }
}
