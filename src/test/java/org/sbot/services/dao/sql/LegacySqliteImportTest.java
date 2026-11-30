package org.sbot.services.dao.sql;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sbot.entities.alerts.Alert;
import org.sbot.entities.notifications.Notification;
import org.sbot.exchanges.Exchange;
import org.sbot.utils.MutableDecimal;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.*;
import static org.sbot.entities.notifications.Notification.SOH_STRING;

class LegacySqliteImportTest {

    private static final long NOW = 1_700_000_000_000L;
    private static final long TOMORROW = NOW + 86_400_000L;

    @TempDir
    Path directory;

    @Test
    void preservesSettingsAlertsCheckpointsPendingMessagesAndSequence() throws Exception {
        Path source = directory.resolve("old bot ? snapshot.db");
        createSqlite(source);
        byte[] original = Files.readAllBytes(source);
        Path prefix = directory.resolve("new bot/db");
        assertEquals(new LegacySqliteImport.Counts(1, 2, 3, 1, 4),
                LegacySqliteImport.migrate(source, prefix));
        assertArrayEquals(original, Files.readAllBytes(source));
        assertFalse(Files.exists(Path.of(source + "-journal")));
        assertFalse(Files.exists(Path.of(source + "-wal")));
        assertFalse(Files.exists(Path.of(source + "-shm")));

        try (var storage = hsql(prefix); var statement = storage.createStatement()) {
            try (var rows = statement.executeQuery("SELECT * FROM user_settings")) {
                assertTrue(rows.next());
                assertEquals(318, rows.getLong("discord_user_id"));
                assertEquals("fr-FR", rows.getString("locale"));
                assertEquals("Europe/Paris", rows.getString("timezone"));
                assertEquals(NOW, rows.getLong("last_access"));
                assertFalse(rows.next());
            }
            try (var rows = statement.executeQuery("SELECT * FROM server_settings ORDER BY discord_server_id")) {
                assertTrue(rows.next());
                assertEquals(0, rows.getLong("discord_server_id"));
                assertEquals("legacy-private", rows.getString("channel"));
                assertTrue(rows.next());
                assertEquals(516, rows.getLong("discord_server_id"));
                assertEquals("notifications", rows.getString("channel"));
                assertEquals("watcher", rows.getString("role"));
                assertEquals("mod", rows.getString("admin_role"));
                assertFalse(rows.next());
            }

            var alerts = new AlertsSQLite.AlertMapper();
            try (var rows = statement.executeQuery("SELECT * FROM alerts ORDER BY id")) {
                assertTrue(rows.next());
                Alert range = alerts.map(rows, null);
                assertEquals(41, range.id);
                assertEquals(Alert.Type.range, range.type);
                assertEquals(0, range.listeningDate);
                assertEquals(0, range.lastTrigger);
                assertEquals(0, range.fromDate);
                assertEquals(12345, range.fromPrice);
                assertEquals(-5, range.fromPriceScale);
                assertEquals(1, range.toPrice);
                assertEquals(21, range.toPriceScale);
                assertTrue(rows.next());
                Alert reminder = alerts.map(rows, null);
                assertEquals(42, reminder.id);
                assertEquals(Alert.Type.remainder, reminder.type);
                assertEquals(Exchange.VIRTUAL.shortName, reminder.exchange);
                assertEquals(TOMORROW, reminder.fromDate);
                assertEquals("Reminder", reminder.message);
                assertEquals(0, reminder.margin);
                assertTrue(rows.next());
                Alert trend = alerts.map(rows, null);
                assertEquals(43, trend.id);
                assertEquals(Alert.Type.trend, trend.type);
                assertEquals(TOMORROW, trend.toDate);
                assertEquals(5, trend.margin);
                assertEquals(-2, trend.marginScale);
                assertFalse(rows.next());
            }

            try (var rows = statement.executeQuery("SELECT * FROM last_candlesticks")) {
                assertTrue(rows.next());
                var candle = new LastCandlesticksSQLite.CandlestickMapper().map(rows, null);
                assertEquals(NOW, candle.openTime());
                assertEquals(NOW + 1000, candle.closeTime());
                assertEquals(new BigDecimal("0.23456"), candle.getClose(MutableDecimal.empty()).bigDecimal());
                assertFalse(rows.next());
            }

            var notifications = new NotificationsSQLite.NotificationMapper();
            try (var rows = statement.executeQuery("SELECT * FROM notifications ORDER BY id")) {
                assertTrue(rows.next());
                assertNotification(notifications, rows, 4, Notification.NotificationType.MATCHED,
                        Notification.NotificationStatus.NEW);
                assertTrue(rows.next());
                assertNotification(notifications, rows, 7, Notification.NotificationType.MARGIN,
                        Notification.NotificationStatus.BLOCKED);
                assertTrue(rows.next());
                assertNotification(notifications, rows, 12, Notification.NotificationType.MATCHED,
                        Notification.NotificationStatus.SENDING);
                assertTrue(rows.next());
                assertNotification(notifications, rows, 16, Notification.NotificationType.UPDATED,
                        Notification.NotificationStatus.NEW);
                assertFalse(rows.next());
            }

            statement.executeUpdate("""
                    INSERT INTO notifications (creation_date,status,type,recipient_type,recipient_id,locale,fields)
                    SELECT creation_date,status,type,recipient_type,recipient_id,locale,fields FROM notifications WHERE id=16
                    """);
            try (var rows = statement.executeQuery("SELECT MAX(id) FROM notifications")) {
                assertTrue(rows.next());
                assertEquals(26, rows.getLong(1));
            }
            statement.execute("SHUTDOWN");
        }

        assertThrows(IOException.class, () -> LegacySqliteImport.migrate(source, prefix));
        try (var storage = hsql(prefix); var statement = storage.createStatement()) {
            try (var rows = statement.executeQuery("SELECT COUNT(*) FROM notifications")) {
                assertTrue(rows.next());
                assertEquals(5, rows.getLong(1));
            }
            statement.execute("SHUTDOWN");
        }
    }

    @Test
    void leavesNoPartialImportWhenAStoredValueIsOutOfRange() throws Exception {
        Path source = directory.resolve("unrepresentable.db");
        createSqlite(source);
        try (var sqlite = sqlite(source); var badRow = sqlite.prepareStatement("UPDATE last_candlesticks SET close=?")) {
            badRow.setString(1, "0." + "0".repeat(128) + "1");
            badRow.executeUpdate();
        }
        byte[] original = Files.readAllBytes(source);
        Path prefix = directory.resolve("failed");
        SQLException error = assertThrows(SQLException.class, () -> LegacySqliteImport.migrate(source, prefix));
        assertTrue(error.getMessage().contains("last_candlesticks row binance BTC/USDT"));
        assertTrue(error.getMessage().contains("close cannot be represented exactly"));
        assertArrayEquals(original, Files.readAllBytes(source));
        try (var storage = hsql(prefix); var statement = storage.createStatement()) {
            for (String table : new String[]{"user_settings", "server_settings", "alerts", "last_candlesticks", "notifications"}) {
                try (var rows = statement.executeQuery("SELECT COUNT(*) FROM " + table)) {
                    assertTrue(rows.next());
                    assertEquals(0, rows.getLong(1), table);
                }
            }
            statement.execute("SHUTDOWN");
        }
    }

    @Test
    void validatesSourceBeforeCreatingDestination() throws Exception {
        Path source = directory.resolve("wrong-schema.db");
        try (var sqlite = sqlite(source); var statement = sqlite.createStatement()) {
            statement.executeUpdate("CREATE TABLE other (id INTEGER)");
        }
        Path prefix = directory.resolve("absent");
        SQLException error = assertThrows(SQLException.class, () -> LegacySqliteImport.migrate(source, prefix));
        assertTrue(error.getMessage().contains("supported SpotBot schema"));
        assertFalse(Files.exists(Path.of(prefix + ".properties")));
        assertFalse(Files.exists(Path.of(prefix + ".script")));
    }

    @Test
    void refusesAWriteAheadLogUntilItHasBeenCheckpointed() throws Exception {
        Path source = directory.resolve("wal.db");
        Path prefix = directory.resolve("no-partial");
        createSqlite(source);
        try (var sqlite = sqlite(source); var statement = sqlite.createStatement()) {
            statement.execute("PRAGMA journal_mode=WAL");
            statement.executeUpdate("UPDATE user_settings SET locale='en-GB'");
            assertTrue(Files.size(Path.of(source + "-wal")) > 0);
            IOException error = assertThrows(IOException.class, () -> LegacySqliteImport.migrate(source, prefix));
            assertTrue(error.getMessage().contains("checkpoint"));
            assertFalse(Files.exists(Path.of(prefix + ".properties")));
        }
        assertEquals(1, LegacySqliteImport.migrate(source, prefix).users());
    }

    private static void assertNotification(NotificationsSQLite.NotificationMapper mapper, ResultSet rows,
                                           long id, Notification.NotificationType type,
                                           Notification.NotificationStatus status) throws SQLException {
        Notification notification = mapper.map(rows, null);
        assertEquals(id, notification.id);
        assertEquals(type, notification.type);
        assertEquals(status, notification.status);
        assertNotNull(notification.asMessage());
    }

    private static void createSqlite(Path file) throws Exception {
        byte[] definition;
        try (var schema = LegacySqliteImportTest.class.getResourceAsStream("/legacy-sqlite-schema.sql")) {
            assertNotNull(schema);
            definition = schema.readAllBytes();
        }
        try (var sqlite = sqlite(file); var statement = sqlite.createStatement()) {
            for (String ddl : new String(definition, StandardCharsets.UTF_8).split(";")) {
                if (!ddl.isBlank()) {
                    statement.execute(ddl);
                }
            }
            statement.execute("PRAGMA foreign_keys=ON");
            statement.executeUpdate("INSERT INTO user_settings VALUES (318,'fr-FR','Europe/Paris'," + NOW + ")");
            statement.executeUpdate("INSERT INTO server_settings VALUES (0,'UTC','legacy-private','SpotBot','SpotBotAdmin'," + NOW + "),"
                    + "(516,'Europe/Paris','notifications','watcher','mod'," + NOW + ")");
            statement.executeUpdate("""
                    INSERT INTO alerts VALUES
                    (41,%1$d,NULL,'range','d',318,516,'binance','BTC/USDT','Range',NULL,'0',3,8,'0.1234500','1e21',NULL,NULL),
                    (42,%1$d,%1$d,'remainder','d',318,0,'@r','BTC/USDT','Reminder',NULL,'0',0,8,NULL,NULL,%2$d,NULL),
                    (43,%1$d,%1$d,'trend','d',318,516,'binance','BTC/USDT','Trend',NULL,'0.05',3,8,'1','2',%1$d,%2$d)
                    """.formatted(NOW, TOMORROW));
            statement.executeUpdate("INSERT INTO last_candlesticks VALUES ('binance','BTC/USDT',"
                    + NOW + "," + (NOW + 1000) + ",'0.21','0.2345600','0.3','0.2')");
            String range = fields("41", "range", "d", "318", "516", Long.toString(NOW), "", "",
                    "binance", "BTC/USDT", "Range", "0.1234500", "1000000000000000000000", "", "", "0", "3", "8");
            String reminder = fields("42", "remainder", "d", "318", "0", Long.toString(NOW), Long.toString(NOW), "",
                    "@r", "BTC/USDT", "Reminder", "", "", Long.toString(TOMORROW), "", "0", "0", "8");
            notification(sqlite, 4, "MATCHED", "NEW", "ds", "516",
                    fields("0.2345600", Long.toString(NOW), Long.toString(NOW)) + SOH_STRING + range);
            notification(sqlite, 7, "MARGIN", "BLOCKED", "ds", "516",
                    fields("0.23456", Long.toString(NOW), Long.toString(NOW)) + SOH_STRING + range);
            notification(sqlite, 12, "MATCHED", "SENDING", "du", "318",
                    fields("", "", Long.toString(NOW)) + SOH_STRING + reminder);
            notification(sqlite, 16, "UPDATED", "NEW", "du", "318", fields("41", "message", "Range", "Trading"));
            statement.executeUpdate("UPDATE sqlite_sequence SET seq=25 WHERE name='notifications'");
        }
    }

    private static String fields(String... values) {
        return String.join(SOH_STRING, values);
    }

    private static void notification(Connection sqlite, long id, String type, String status,
                                     String recipientType, String recipientId, String fields) throws SQLException {
        try (var insert = sqlite.prepareStatement("INSERT INTO notifications VALUES (?,?,?,?,?,?,?,?)")) {
            insert.setLong(1, id);
            insert.setLong(2, NOW);
            insert.setString(3, status);
            insert.setString(4, type);
            insert.setString(5, recipientType);
            insert.setString(6, recipientId);
            insert.setString(7, "fr-FR");
            insert.setString(8, fields);
            insert.executeUpdate();
        }
    }

    private static Connection sqlite(Path file) throws SQLException {
        return DriverManager.getConnection("jdbc:sqlite:" + file.toUri().toASCIIString());
    }

    private static Connection hsql(Path prefix) throws SQLException {
        return DriverManager.getConnection("jdbc:hsqldb:file:" + prefix + ";ifexists=true", "SA", "");
    }
}
