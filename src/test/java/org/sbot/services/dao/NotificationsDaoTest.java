package org.sbot.services.dao;

import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.sbot.entities.notifications.MigratedNotification;
import org.sbot.entities.notifications.Notification;
import org.sbot.entities.notifications.Notification.NotificationStatus;
import org.sbot.entities.notifications.RecipientType;
import org.sbot.utils.DatesTest;

import java.util.Objects;
import java.util.Set;

import static java.util.stream.Collectors.toSet;
import static org.junit.jupiter.api.Assertions.*;
import static org.sbot.entities.alerts.Alert.NO_DATE;
import static org.sbot.entities.alerts.Alert.Type.range;
import static org.sbot.entities.alerts.AlertTest.TEST_CLIENT_TYPE;
import static org.sbot.entities.notifications.Notification.NotificationStatus.*;
import static org.sbot.entities.notifications.RecipientType.DISCORD_USER;
import static org.sbot.entities.settings.UserSettings.DEFAULT_LOCALE;
import static org.sbot.utils.ArgumentValidator.requireOneItem;
import static org.sbot.utils.Dates.*;

public abstract class NotificationsDaoTest {

    public static void assertDeepEquals(@Nullable Notification notification, @Nullable Notification other) {
        if (other == notification) return;
        assertTrue(null != notification && null != other);
        assertTrue(notification.id == other.id &&
                notification.creationDate == other.creationDate &&
                notification.status == other.status &&
                notification.type == other.type &&
                notification.recipientType == other.recipientType &&
                Objects.equals(notification.recipientId, other.recipientId) &&
                Objects.equals(notification.locale, other.locale) &&
                Objects.equals(notification.fields, other.fields));
    }

    @ParameterizedTest
    @MethodSource("provideDao")
    void addNotification(NotificationsDao notifications) {
        assertThrows(NullPointerException.class, () -> notifications.addNotification(null));

        var notification = MigratedNotification.of(TEST_CLIENT_TYPE, DatesTest.nowUtc(), DEFAULT_LOCALE, 123L, 321L, range, "tickerOrPair", "fromGuild", "toGuild", MigratedNotification.Reason.ADMIN, 1L);
        notifications.addNotification(notification);
        assertEquals(1, notifications.getNewNotifications(100).size());
        var savedNotification = notifications.getNewNotifications(1).getFirst();
        assertDeepEquals(notification.withId(() -> 0L), savedNotification);

        assertThrows(IllegalArgumentException.class, () -> notifications.addNotification(savedNotification));
    }

    @ParameterizedTest
    @MethodSource("provideDao")
    void getNewNotifications(NotificationsDao notifications) {
        assertThrows(IllegalArgumentException.class, () -> notifications.getNewNotifications(0L));
        assertThrows(IllegalArgumentException.class, () -> notifications.getNewNotifications(-1L));

        assertEquals(0, notifications.getNewNotifications(100).size());
        var notification = MigratedNotification.of(TEST_CLIENT_TYPE, DatesTest.nowUtc(), DEFAULT_LOCALE, 123L, 321L, range, "tickerOrPair", "fromGuild", "toGuild", MigratedNotification.Reason.ADMIN, 1L);
        notifications.addNotification(notification);
        notifications.addNotification(notification);
        notifications.addNotification(notification);
        assertEquals(3, notifications.getNewNotifications(100).size());
        notifications.statusBatchUpdate(NotificationStatus.SENDING, updater -> updater.batchId(2));
        assertEquals(2, notifications.getNewNotifications(100).size());
        notifications.statusBatchUpdate(BLOCKED, updater -> updater.batchId(0));
        assertDeepEquals(notification.withId(() -> 1), requireOneItem(notifications.getNewNotifications(100)));
    }

    @ParameterizedTest
    @MethodSource("provideDao")
    void requeueOnlyTheRequestedStatus(NotificationsDao notifications) {
        var notification = MigratedNotification.of(TEST_CLIENT_TYPE, DatesTest.nowUtc(), DEFAULT_LOCALE, 123L,
                321L, range, "tickerOrPair", "fromGuild", "toGuild", MigratedNotification.Reason.ADMIN, 1L);
        notifications.addNotification(notification.withStatus(SENDING));
        notifications.addNotification(notification.withStatus(BLOCKED));
        notifications.addNotification(notification);
        notifications.requeue(SENDING);
        assertEquals(Set.of(0L, 2L), notifications.getNewNotifications(10).stream().map(n -> n.id).collect(toSet()));
    }

    @ParameterizedTest
    @MethodSource("provideDao")
    void unblockStatusOfRecipient(NotificationsDao notifications) {
        assertThrows(NullPointerException.class, () -> notifications.unblockStatusOfRecipient(DISCORD_USER, null));

        var notificationU1 = MigratedNotification.of(TEST_CLIENT_TYPE, DatesTest.nowUtc(), DEFAULT_LOCALE, 111L, 321L, range, "tickerOrPair", "fromGuild", "toGuild", MigratedNotification.Reason.ADMIN, 1L);
        notifications.addNotification(notificationU1);
        var notificationU2 = MigratedNotification.of(TEST_CLIENT_TYPE, DatesTest.nowUtc(), DEFAULT_LOCALE, 222L, 321L, range, "tickerOrPair", "fromGuild", "toGuild", MigratedNotification.Reason.ADMIN, 1L);
        notifications.addNotification(notificationU2.withStatus(BLOCKED));
        notifications.addNotification(notificationU2);
        var notificationU3 = MigratedNotification.of(TEST_CLIENT_TYPE, DatesTest.nowUtc(), DEFAULT_LOCALE, 333L, 321L, range, "tickerOrPair", "fromGuild", "toGuild", MigratedNotification.Reason.ADMIN, 1L);
        notifications.addNotification(notificationU3.withStatus(BLOCKED));
        notifications.addNotification(notificationU3.withStatus(BLOCKED));
        notifications.addNotification(notificationU3);

        var notifs = notifications.getNewNotifications(100);
        assertEquals(3, notifs.size());
        assertTrue(notifs.contains(notificationU1.withId(() -> 0)));
        assertTrue(notifs.contains(notificationU2.withId(() -> 2)));
        assertTrue(notifs.contains(notificationU3.withId(() -> 5)));

        assertEquals(1, notifications.unblockStatusOfRecipient(DISCORD_USER, "222"));
        notifs = notifications.getNewNotifications(100);
        assertEquals(4, notifs.size());
        assertTrue(notifs.contains(notificationU1.withId(() -> 0)));
        assertTrue(notifs.contains(notificationU2.withId(() -> 1)));
        assertTrue(notifs.contains(notificationU2.withId(() -> 2)));
        assertTrue(notifs.contains(notificationU3.withId(() -> 5)));

        assertEquals(0, notifications.unblockStatusOfRecipient(DISCORD_USER, "111"));
        notifs = notifications.getNewNotifications(100);
        assertEquals(4, notifs.size());
        assertTrue(notifs.contains(notificationU1.withId(() -> 0)));
        assertTrue(notifs.contains(notificationU2.withId(() -> 1)));
        assertTrue(notifs.contains(notificationU2.withId(() -> 2)));
        assertTrue(notifs.contains(notificationU3.withId(() -> 5)));

        assertEquals(2, notifications.unblockStatusOfRecipient(DISCORD_USER, "333"));
        notifs = notifications.getNewNotifications(100);
        assertEquals(6, notifs.size());
        assertTrue(notifs.contains(notificationU1.withId(() -> 0)));
        assertTrue(notifs.contains(notificationU2.withId(() -> 1)));
        assertTrue(notifs.contains(notificationU2.withId(() -> 2)));
        assertTrue(notifs.contains(notificationU2.withId(() -> 3)));
        assertTrue(notifs.contains(notificationU2.withId(() -> 4)));
        assertTrue(notifs.contains(notificationU3.withId(() -> 5)));
    }

    @ParameterizedTest
    @MethodSource("provideDao")
    void statusRecipientBatchUpdate(NotificationsDao notifications) {
        assertThrows(NullPointerException.class, () -> notifications.statusRecipientBatchUpdate(null, "123", DISCORD_USER, u -> {}));
        assertThrows(NullPointerException.class, () -> notifications.statusRecipientBatchUpdate(SENDING, null, DISCORD_USER, u -> {}));
        assertThrows(NullPointerException.class, () -> notifications.statusRecipientBatchUpdate(SENDING, "123", null, u -> {}));
        assertThrows(NullPointerException.class, () -> notifications.statusRecipientBatchUpdate(SENDING, "123", DISCORD_USER, null));

        var notification = MigratedNotification.of(TEST_CLIENT_TYPE, DatesTest.nowUtc(), DEFAULT_LOCALE, 123L, 321L, range, "tickerOrPair", "fromGuild", "toGuild", MigratedNotification.Reason.ADMIN, 1L);
        notifications.addNotification(notification);
        notifications.addNotification(notification);
        notifications.addNotification(notification);
        assertEquals(3, notifications.getNewNotifications(100).size());

        notifications.statusRecipientBatchUpdate(SENDING, "newId", RecipientType.DISCORD_SERVER, updater -> updater.batchId(1));
        assertEquals(2, notifications.getNewNotifications(100).size());
        assertEquals(Set.of(0L, 2L), notifications.getNewNotifications(100).stream().map(n -> n.id).collect(toSet()));

        notifications.statusRecipientBatchUpdate(SENDING, "newId", RecipientType.DISCORD_SERVER, updater -> { updater.batchId(0); updater.batchId(2);});
        assertEquals(0, notifications.getNewNotifications(100).size());

        notifications.statusRecipientBatchUpdate(NEW, "newId", RecipientType.DISCORD_SERVER, updater -> { updater.batchId(1); updater.batchId(2);});
        assertEquals(2, notifications.getNewNotifications(100).size());
        assertEquals(Set.of(1L, 2L), notifications.getNewNotifications(100).stream().map(n -> n.id).collect(toSet()));
        assertEquals(RecipientType.DISCORD_SERVER, notifications.getNewNotifications(2).getFirst().recipientType);
        assertEquals("newId", notifications.getNewNotifications(2).getFirst().recipientId);
    }

    @ParameterizedTest
    @MethodSource("provideDao")
    void statusBatchUpdate(NotificationsDao notifications) {
        assertThrows(NullPointerException.class, () -> notifications.statusBatchUpdate(null, u -> {}));
        assertThrows(NullPointerException.class, () -> notifications.statusBatchUpdate(SENDING, null));

        var notification = MigratedNotification.of(TEST_CLIENT_TYPE, DatesTest.nowUtc(), DEFAULT_LOCALE, 123L, 321L, range, "tickerOrPair", "fromGuild", "toGuild", MigratedNotification.Reason.ADMIN, 1L);
        notifications.addNotification(notification);
        notifications.addNotification(notification);
        notifications.addNotification(notification);
        assertEquals(3, notifications.getNewNotifications(100).size());

        notifications.statusBatchUpdate(SENDING, updater -> { updater.batchId(1); updater.batchId(2); });
        assertEquals(1, notifications.getNewNotifications(100).size());
        assertEquals(0L, notifications.getNewNotifications(100).getFirst().id);
        assertEquals(NEW, notifications.getNewNotifications(100).getFirst().status);

        notifications.statusBatchUpdate(BLOCKED, updater -> { updater.batchId(0); updater.batchId(2); });
        assertEquals(0, notifications.getNewNotifications(100).size());

        notifications.statusBatchUpdate(NEW, updater -> { updater.batchId(1); updater.batchId(0); });
        assertEquals(2, notifications.getNewNotifications(100).size());
        assertEquals(Set.of(1L, 0L), notifications.getNewNotifications(100).stream().map(n -> n.id).collect(toSet()));
        assertEquals(NEW, notifications.getNewNotifications(100).getFirst().status);
    }

    @ParameterizedTest
    @MethodSource("provideDao")
    void delete(NotificationsDao notifications) {
        assertThrows(NullPointerException.class, () -> notifications.delete(null));

        var notification = MigratedNotification.of(TEST_CLIENT_TYPE, DatesTest.nowUtc(), DEFAULT_LOCALE, 123L, 321L, range, "tickerOrPair", "fromGuild", "toGuild", MigratedNotification.Reason.ADMIN, 1L);
        notifications.addNotification(notification);
        notifications.addNotification(notification);
        notifications.addNotification(notification);
        assertEquals(3, notifications.getNewNotifications(100).size());

        notifications.delete(deleter -> { deleter.batchId(1); deleter.batchId(2); });
        assertEquals(1, notifications.getNewNotifications(100).size());
        assertEquals(0L, notifications.getNewNotifications(100).getFirst().id);
        assertEquals(NEW, notifications.getNewNotifications(100).getFirst().status);

        notifications.delete(deleter -> { deleter.batchId(0); deleter.batchId(2); });
        assertEquals(0, notifications.getNewNotifications(100).size());

        notifications.statusBatchUpdate(NEW, updater -> { updater.batchId(0); updater.batchId(1); });
        assertEquals(0, notifications.getNewNotifications(100).size());
    }

    @ParameterizedTest
    @MethodSource("provideDao")
    void deleteHavingCreationDateBefore(NotificationsDao notifications) {
        assertThrows(IllegalArgumentException.class, () -> notifications.deleteHavingCreationDateBefore(NO_DATE));

        var now = DatesTest.nowUtc();
        var notification = MigratedNotification.of(TEST_CLIENT_TYPE, now, DEFAULT_LOCALE, 123L, 321L, range, "tickerOrPair", "fromGuild", "toGuild", MigratedNotification.Reason.ADMIN, 1L);
        notifications.addNotification(notification);
        notifications.addNotification(notification);
        notifications.addNotification(notification);
        assertEquals(3, notifications.getNewNotifications(100).size());

        notification = MigratedNotification.of(TEST_CLIENT_TYPE, plusHours(now, -3L), DEFAULT_LOCALE, 123L, 321L, range, "tickerOrPair", "fromGuild", "toGuild", MigratedNotification.Reason.ADMIN, 1L);
        notifications.addNotification(notification);
        notifications.addNotification(notification);
        assertEquals(5, notifications.getNewNotifications(100).size());

        notification = MigratedNotification.of(TEST_CLIENT_TYPE, plusHours(now, -24L), DEFAULT_LOCALE, 123L, 321L, range, "tickerOrPair", "fromGuild", "toGuild", MigratedNotification.Reason.ADMIN, 1L);
        notifications.addNotification(notification);
        assertEquals(6, notifications.getNewNotifications(100).size());

        notification = MigratedNotification.of(TEST_CLIENT_TYPE, plusHours(now, -2L * 24L), DEFAULT_LOCALE, 123L, 321L, range, "tickerOrPair", "fromGuild", "toGuild", MigratedNotification.Reason.ADMIN, 1L);
        notifications.addNotification(notification);
        assertEquals(7, notifications.getNewNotifications(100).size());

        assertEquals(0L, notifications.deleteHavingCreationDateBefore(plusHours(now, -3L * 24L)));
        assertEquals(2L, notifications.deleteHavingCreationDateBefore(plusSeconds(plusHours(now, -24L), 1L)));
        assertEquals(5, notifications.getNewNotifications(100).size());
        assertEquals(0L, notifications.deleteHavingCreationDateBefore(plusSeconds(plusHours(now, -24L), 1L)));
        assertEquals(0L, notifications.deleteHavingCreationDateBefore(plusHours(now, -8L)));
        assertEquals(5, notifications.getNewNotifications(100).size());
        assertEquals(0L, notifications.deleteHavingCreationDateBefore(plusHours(now, -3L)));
        assertEquals(2L, notifications.deleteHavingCreationDateBefore(plusSeconds(plusHours(now, -3L), 1L)));
        assertEquals(3, notifications.getNewNotifications(100).size());
        assertEquals(0L, notifications.deleteHavingCreationDateBefore(plusSeconds(plusHours(now, -3L), 1L)));
        assertEquals(0L, notifications.deleteHavingCreationDateBefore(minusMinutes(now, 1L)));
        assertEquals(0L, notifications.deleteHavingCreationDateBefore(plusSeconds(now, -1L)));
        assertEquals(0L, notifications.deleteHavingCreationDateBefore(now));
        assertEquals(3, notifications.getNewNotifications(100).size());
        assertEquals(3L, notifications.deleteHavingCreationDateBefore(plusSeconds(now, 1L)));
        assertEquals(0, notifications.getNewNotifications(100).size());
    }
}