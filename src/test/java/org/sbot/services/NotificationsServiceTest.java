package org.sbot.services;

import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import org.junit.jupiter.api.Test;
import org.sbot.entities.chart.DatedPrice;
import org.sbot.entities.notifications.MatchingNotification;
import org.sbot.entities.notifications.Notification;
import org.sbot.entities.notifications.UpdatedNotification;
import org.sbot.services.context.Context;
import org.sbot.services.context.Context.DataServices;
import org.sbot.services.context.TransactionalContext;
import org.sbot.services.dao.AlertsDao;
import org.sbot.services.dao.NotificationsDao;
import org.sbot.services.dao.ServerSettingsDao;
import org.sbot.services.dao.UserSettingsDao;
import org.sbot.services.dao.UserSettingsDao.ClientTypeUserId;
import org.sbot.services.discord.Discord;
import org.sbot.services.matching.MatchingService;
import org.sbot.utils.DatesTest;

import java.time.Clock;
import java.util.List;
import java.util.Optional;

import static java.util.Collections.emptyMap;
import static net.dv8tion.jda.api.requests.ErrorResponse.UNKNOWN_MEMBER;
import static net.dv8tion.jda.api.requests.ErrorResponse.UNKNOWN_USER;
import static org.jdbi.v3.core.transaction.TransactionIsolationLevel.READ_COMMITTED;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;
import static org.sbot.entities.alerts.Alert.PRIVATE_MESSAGES;
import static org.sbot.entities.alerts.AlertTest.*;
import static org.sbot.entities.alerts.ClientType.DISCORD;
import static org.sbot.entities.notifications.Notification.NotificationStatus.*;
import static org.sbot.entities.notifications.RecipientType.DISCORD_USER;
import static org.sbot.entities.settings.ServerSettings.DEFAULT_BOT_CHANNEL;
import static org.sbot.entities.settings.UserSettings.DEFAULT_LOCALE;
import static org.sbot.utils.MutableDecimalTest.ONE;

class NotificationsServiceTest {

    @Test
    void constructor() {
        assertThrows(NullPointerException.class, () -> new NotificationsService(null));
    }

    @Test
    void sendNotifications() {
        Context context = mock();
        NotificationsDao notificationsDao = mock();
        DataServices dataServices = mock();
        when(context.dataServices()).thenReturn(dataServices);
        when(dataServices.notificationsDao()).thenReturn(v -> notificationsDao);
        when(notificationsDao.getNewNotifications(anyLong())).thenReturn(List.of());
        var txCtx = new TransactionalContext(context, READ_COMMITTED);
        try (var notificationService = new NotificationsService(txCtx)) {
            verifyNoInteractions(notificationsDao);
            notificationService.start();
            var order = inOrder(notificationsDao);
            order.verify(notificationsDao, timeout(2_000)).requeue(SENDING);
            order.verify(notificationsDao, timeout(2_000)).requeue(RETRY);
            order.verify(notificationsDao, timeout(2_000)).getNewNotifications(anyLong());
            notificationService.sendNotifications();
            verify(notificationsDao, timeout(2_000).times(2)).getNewNotifications(anyLong());
        }
    }

    @Test
    void sendNewNotifications() {
        var alert = createTestAlertWithUserId(111L).withServerId(PRIVATE_MESSAGES);
        var notification1 = MatchingNotification.of(DatesTest.nowUtc(), DEFAULT_LOCALE, MatchingService.MatchingAlert.MatchingStatus.MARGIN, alert, new DatedPrice(ONE, DatesTest.nowUtc()));
        var notification2 = MatchingNotification.of(DatesTest.nowUtc(), DEFAULT_LOCALE, MatchingService.MatchingAlert.MatchingStatus.MARGIN, alert, new DatedPrice(ONE, DatesTest.nowUtc()));
        alert = createTestAlertWithUserId(222L).withServerId(555L);
        var notification3 = MatchingNotification.of(DatesTest.nowUtc(), DEFAULT_LOCALE, MatchingService.MatchingAlert.MatchingStatus.MARGIN, alert, new DatedPrice(ONE, DatesTest.nowUtc()));
        var notification4 = MatchingNotification.of(DatesTest.nowUtc(), DEFAULT_LOCALE, MatchingService.MatchingAlert.MatchingStatus.MARGIN, alert, new DatedPrice(ONE, DatesTest.nowUtc()));
        alert = createTestAlertWithUserId(333L).withServerId(777);
        var notification5 = MatchingNotification.of(DatesTest.nowUtc(), DEFAULT_LOCALE, MatchingService.MatchingAlert.MatchingStatus.MARGIN, alert, new DatedPrice(ONE, DatesTest.nowUtc()));
        alert = createTestAlertWithUserId(999L).withServerId(PRIVATE_MESSAGES);
        var notification6 = MatchingNotification.of(DatesTest.nowUtc(), DEFAULT_LOCALE, MatchingService.MatchingAlert.MatchingStatus.MARGIN, alert, new DatedPrice(ONE, DatesTest.nowUtc()));
        var notification7 = MatchingNotification.of(DatesTest.nowUtc(), DEFAULT_LOCALE, MatchingService.MatchingAlert.MatchingStatus.MARGIN, alert, new DatedPrice(ONE, DatesTest.nowUtc()));
        alert = createTestAlertWithUserId(999L).withServerId(555L);
        var notification8 = MatchingNotification.of(DatesTest.nowUtc(), DEFAULT_LOCALE, MatchingService.MatchingAlert.MatchingStatus.MARGIN, alert, new DatedPrice(ONE, DatesTest.nowUtc()));

        Context context = mock();
        Discord discord = mock();
        when(discord.guildServer(anyLong())).thenReturn(Optional.empty());
        Context.Services services = mock();
        when(context.services()).thenReturn(services);
        when(services.discord()).thenReturn(discord);
        NotificationsDao notificationsDao = mock();
        DataServices dataServices = mock();
        when(context.dataServices()).thenReturn(dataServices);
        when(dataServices.notificationsDao()).thenReturn(v -> notificationsDao);
        when(notificationsDao.getNewNotifications(anyLong()))
                .thenReturn(List.of(notification1, notification2, notification3, notification4, notification5, notification6, notification7, notification8))
                .thenReturn(List.of());
        var txCtx = new TransactionalContext(context, READ_COMMITTED);
        var notificationService = new NotificationsService(txCtx);

        notificationService.sendNewNotifications();

        verify(discord).userPrivateChannel(eq("111"), any(), any());
        verify(discord, never()).userPrivateChannel(eq("222"), any(), any());
        verify(discord, never()).userPrivateChannel(eq("333"), any(), any());
        verify(discord).userPrivateChannel(eq("999"), any(), any());

        verify(discord, never()).guildServer("" + PRIVATE_MESSAGES);
        verify(discord).guildServer("555");
        verify(discord).guildServer("777");
    }

    @Test
    void loadNewNotifications() {
        Context context = mock();
        NotificationsDao notificationsDao = mock();
        DataServices dataServices = mock();
        when(context.dataServices()).thenReturn(dataServices);
        when(dataServices.notificationsDao()).thenReturn(v -> notificationsDao);
        when(notificationsDao.getNewNotifications(anyLong())).thenReturn(List.of());
        var txCtx = new TransactionalContext(context, READ_COMMITTED);
        var notificationService = new NotificationsService(txCtx);
        assertEquals(0, notificationService.loadNewNotifications().size());
        verify(notificationsDao).getNewNotifications(anyLong());
        verify(notificationsDao, never()).statusBatchUpdate(eq(SENDING), any());
    }

    @Test
    void sendDiscordUserNotifications() {
        Context context = mock();
        Discord discord = mock();
        Context.Services services = mock();
        when(context.services()).thenReturn(services);
        DataServices dataServices = mock();
        when(dataServices.notificationsDao()).thenReturn(mock());
        when(context.dataServices()).thenReturn(dataServices);

        when(services.discord()).thenReturn(discord);
        var txCtx = new TransactionalContext(context, READ_COMMITTED);
        var notificationService = new NotificationsService(txCtx);

        assertThrows(NullPointerException.class, () -> notificationService.sendDiscordUserNotifications(null, List.of()));
        assertThrows(NullPointerException.class, () -> notificationService.sendDiscordUserNotifications("555", null));

        notificationService.sendDiscordUserNotifications("555", List.of());
        verify(discord).userPrivateChannel(eq("555"), any(), any());
    }

    @Test
    void sendDiscordServerNotifications() {
        var userId = 123L;
        var serverId = 555L;
        var alert = createTestAlertWithUserId(userId).withServerId(serverId);
        var notification1 = MatchingNotification.of(DatesTest.nowUtc(), DEFAULT_LOCALE, MatchingService.MatchingAlert.MatchingStatus.MARGIN, alert, new DatedPrice(ONE, DatesTest.nowUtc()));
        var notification2 = MatchingNotification.of(DatesTest.nowUtc(), DEFAULT_LOCALE, MatchingService.MatchingAlert.MatchingStatus.MARGIN, alert, new DatedPrice(ONE, DatesTest.nowUtc()));

        Context context = mock();
        when(context.clock()).thenReturn(Clock.systemUTC());
        Discord discord = mock();
        when(discord.guildServer(anyLong())).thenReturn(Optional.empty());
        Context.Services services = mock();
        when(context.services()).thenReturn(services);
        when(services.discord()).thenReturn(discord);
        ServerSettingsDao serverSettingsDao = mock();
        UserSettingsDao userSettingsDao = mock();
        AlertsDao alertsDao = mock();
        NotificationsDao notificationsDao = mock();
        DataServices dataServices = mock();
        when(context.dataServices()).thenReturn(dataServices);
        when(dataServices.serverSettingsDao()).thenReturn(v -> serverSettingsDao);
        when(dataServices.userSettingsDao()).thenReturn(v -> userSettingsDao);
        when(dataServices.alertsDao()).thenReturn(v -> alertsDao);
        when(dataServices.notificationsDao()).thenReturn(v -> notificationsDao);
        var txCtx = new TransactionalContext(context, READ_COMMITTED);
        var notificationService = new NotificationsService(txCtx);

        assertThrows(NumberFormatException.class, () -> notificationService.sendDiscordServerNotifications(null, List.of(notification1, notification2)));
        assertThrows(NullPointerException.class, () -> notificationService.sendDiscordServerNotifications("" + serverId, null));

        when(discord.guildServer("555")).thenReturn(null);
        when(alertsDao.getUserIdsByServerId(TEST_CLIENT_TYPE, serverId)).thenReturn(List.of(userId));
        when(userSettingsDao.getLocales(List.of(ClientTypeUserId.of(DISCORD, userId)))).thenReturn(emptyMap());

        // no guild, check server alerts are migrated to user private channel
        notificationService.sendDiscordServerNotifications("" + serverId, List.of(notification1, notification2));

        verify(discord).guildServer("" + serverId);
        verify(alertsDao).getUserIdsByServerId(TEST_CLIENT_TYPE, serverId);
        verify(alertsDao).updateServerIdOf(any(), eq(PRIVATE_MESSAGES));
        verify(dataServices, never()).serverSettingsDao();
        verify(userSettingsDao).getLocales(List.of(ClientTypeUserId.of(DISCORD, userId)));
        verify(notificationsDao).addNotification(any());
        verify(notificationsDao).statusRecipientBatchUpdate(eq(NEW), eq(String.valueOf(userId)), eq(DISCORD_USER), any());

        // check notifications are send
        Guild guild = mock();
        when(discord.guildServer("" + serverId)).thenReturn(guild);
        TextChannel textChannel = mock();
        when(guild.getTextChannelsByName(DEFAULT_BOT_CHANNEL, false)).thenReturn(List.of(textChannel));
        when(guild.retrieveMemberById(userId)).thenReturn(mock());
        notificationService.sendDiscordServerNotifications("" + serverId, List.of(notification1, notification2));

        verify(guild).retrieveMemberById(userId);
        verify(discord, times(2)).guildServer("" + serverId);
        verify(alertsDao).getUserIdsByServerId(TEST_CLIENT_TYPE, serverId);
        verify(alertsDao).updateServerIdOf(any(), eq(PRIVATE_MESSAGES)); // no new call to update
        verify(dataServices).serverSettingsDao();
        verify(serverSettingsDao).getServerSettings(DISCORD, serverId);
        verify(userSettingsDao).getLocales(List.of(ClientTypeUserId.of(DISCORD, userId)));
        verify(notificationsDao).addNotification(any()); // no new calls to addNotification and statusRecipientBatchUpdate
        verify(notificationsDao).statusRecipientBatchUpdate(any(), any(), any(), any());
    }

    @Test
    void asMessageWithRoleAndUser() {
        var notification = MatchingNotification.of(DatesTest.nowUtc(), DEFAULT_LOCALE, MatchingService.MatchingAlert.MatchingStatus.MARGIN, createTestAlert(), new DatedPrice(ONE, DatesTest.nowUtc()));
        var message = NotificationsService.asMessageWithRoleAndUser(null, null, notification);
        assertNull(message.mentionRoles());
        assertNull(message.mentionUsers());

        message = NotificationsService.asMessageWithRoleAndUser("role", null, notification);
        assertEquals(List.of("role"), message.mentionRoles());
        assertNull(message.mentionUsers());

        message = NotificationsService.asMessageWithRoleAndUser("role", 123L, notification);
        assertEquals(List.of("role"), message.mentionRoles());
        assertEquals(List.of("123"), message.mentionUsers());
    }

    @Test
    void errorHandler() {
        Context context = mock();
        NotificationsDao notificationsDao = mock();
        DataServices dataServices = mock();
        when(context.dataServices()).thenReturn(dataServices);
        when(dataServices.notificationsDao()).thenReturn(v -> notificationsDao);
        var txCtx = new TransactionalContext(context, READ_COMMITTED);
        var notificationService = new NotificationsService(txCtx);

        assertThrows(NullPointerException.class, () -> notificationService.errorHandler(null, List.of()));
        assertThrows(NullPointerException.class, () -> notificationService.errorHandler("123", null));

        var errorHandler = notificationService.errorHandler("123", List.of());

        errorHandler.accept(new Exception()); // network error, wait for the retry interval
        verify(notificationsDao).statusBatchUpdate(eq(RETRY), any());

        ErrorResponseException error = mock();
        when(error.getErrorResponse()).thenReturn(UNKNOWN_USER);
        errorHandler.accept(error); // user removed, should delete the notification
        verify(notificationsDao).delete(any());
    }

    @Test
    void discordMemberErrorHandler() {
        Context context = mock();
        NotificationsDao notificationsDao = mock();
        DataServices dataServices = mock();
        when(context.dataServices()).thenReturn(dataServices);
        when(dataServices.notificationsDao()).thenReturn(v -> notificationsDao);
        var txCtx = new TransactionalContext(context, READ_COMMITTED);
        var notificationService = new NotificationsService(txCtx);
        Guild guild = mock();

        assertThrows(NullPointerException.class, () -> notificationService.discordMemberErrorHandler(null, 123L, List.of()));
        assertThrows(NullPointerException.class, () -> notificationService.discordMemberErrorHandler(mock(), 123L, null));

        Notification notification = mock();
        var errorHandler = notificationService.discordMemberErrorHandler(guild, 123L, List.of(notification));

        errorHandler.accept(new Exception()); // network error, wait for the retry interval
        verify(notificationsDao).statusBatchUpdate(eq(RETRY), any());
        verify(notificationsDao, never()).statusRecipientBatchUpdate(any(), any(), any(), any());
        verify(notificationsDao, never()).delete(any());

        ErrorResponseException error = mock();
        when(error.getErrorResponse()).thenReturn(UNKNOWN_USER);
        errorHandler.accept(error); // user removed, should delete the notification
        verify(notificationsDao).statusBatchUpdate(eq(RETRY), any());
        verify(notificationsDao, never()).statusRecipientBatchUpdate(any(), any(), any(), any());
        verify(notificationsDao).delete(any());

        when(error.getErrorResponse()).thenReturn(UNKNOWN_MEMBER);
        AlertsDao alertsDao = mock();
        when(dataServices.alertsDao()).thenReturn(v -> alertsDao);
        errorHandler.accept(error); // user leaved guild, should resend the notification in private and  migrate its alerts
        verify(notificationsDao).delete(any());
        verify(notificationsDao).statusRecipientBatchUpdate(eq(NEW), eq("123"), eq(DISCORD_USER), any());
        verify(alertsDao).updateServerIdOf(any(), eq(PRIVATE_MESSAGES));
    }

    @Test
    void migrateServerAlerts() {
        Context context = mock();
        when(context.clock()).thenReturn(Clock.systemUTC());
        NotificationsDao notificationsDao = mock();
        AlertsDao alertsDao = mock();
        UserSettingsDao userSettingsDao = mock();
        DataServices dataServices = mock();
        when(context.dataServices()).thenReturn(dataServices);
        when(dataServices.notificationsDao()).thenReturn(v -> notificationsDao);
        when(dataServices.alertsDao()).thenReturn(v -> alertsDao);
        when(dataServices.userSettingsDao()).thenReturn(v -> userSettingsDao);
        var txCtx = new TransactionalContext(context, READ_COMMITTED);
        var notificationService = new NotificationsService(txCtx);

        assertThrows(NullPointerException.class, () -> notificationService.migrateServerAlerts(mock(), "123", null));
        assertThrows(NumberFormatException.class, () -> notificationService.migrateServerAlerts(mock(), null, List.of()));

        when(alertsDao.getUserIdsByServerId(DISCORD, 123L)).thenReturn(List.of(312L, 222L));
        notificationService.migrateServerAlerts(null, "123", List.of());

        // server migration
        verify(alertsDao).getUserIdsByServerId(DISCORD, 123L);
        verify(alertsDao).updateServerIdOf(AlertsDao.SelectionFilter.ofServer(DISCORD, 123L, null), PRIVATE_MESSAGES);
        verify(userSettingsDao).getLocales(List.of(ClientTypeUserId.of(DISCORD, 312L), ClientTypeUserId.of(DISCORD, 222L)));
        verify(notificationsDao, times(2)).addNotification(any());

        // user notification migration, empty list, nothing done
        verify(notificationsDao, never()).statusRecipientBatchUpdate(eq(NEW), any(), eq(DISCORD_USER), any());
        verify(notificationsDao, never()).delete(any());

        var notification = MatchingNotification.of(DatesTest.nowUtc(), DEFAULT_LOCALE, MatchingService.MatchingAlert.MatchingStatus.MARGIN, createTestAlert(), new DatedPrice(ONE, DatesTest.nowUtc()));
        notificationService.migrateServerAlerts(null, "123", List.of(notification));
        verify(alertsDao, times(2)).getUserIdsByServerId(DISCORD, 123L);
        verify(alertsDao, times(2)).updateServerIdOf(AlertsDao.SelectionFilter.ofServer(DISCORD, 123L, null), PRIVATE_MESSAGES);
        verify(userSettingsDao, times(2)).getLocales(List.of(ClientTypeUserId.of(DISCORD, 312L), ClientTypeUserId.of(DISCORD, 222L)));
        verify(notificationsDao, times(4)).addNotification(any());

        // user notification migration
        verify(notificationsDao).statusRecipientBatchUpdate(eq(NEW), any(), eq(DISCORD_USER), any());
        verify(notificationsDao, never()).delete(any());

        var noUserNotification = UpdatedNotification.of(TEST_CLIENT_TYPE, DatesTest.nowUtc(), DEFAULT_LOCALE, 123L, 321L, "field", "newValue", "guildName");
        notificationService.migrateServerAlerts(null, "123", List.of(notification, notification, noUserNotification));
        verify(alertsDao, times(3)).getUserIdsByServerId(DISCORD, 123L);
        verify(alertsDao, times(3)).updateServerIdOf(AlertsDao.SelectionFilter.ofServer(DISCORD, 123L, null), PRIVATE_MESSAGES);
        verify(userSettingsDao, times(3)).getLocales(List.of(ClientTypeUserId.of(DISCORD, 312L), ClientTypeUserId.of(DISCORD, 222L)));
        verify(notificationsDao, times(6)).addNotification(any());

        // user notification migration
        verify(notificationsDao, times(2)).statusRecipientBatchUpdate(eq(NEW), any(), eq(DISCORD_USER), any());
        verify(notificationsDao).delete(any());
    }

    @Test
    void migrateUserAlerts() {
        Context context = mock();
        AlertsDao alertsDao = mock();
        NotificationsDao notificationsDao = mock();
        DataServices dataServices = mock();
        when(context.dataServices()).thenReturn(dataServices);
        when(dataServices.alertsDao()).thenReturn(v -> alertsDao);
        when(dataServices.notificationsDao()).thenReturn(v -> notificationsDao);
        var txCtx = new TransactionalContext(context, READ_COMMITTED);
        var notificationService = new NotificationsService(txCtx);
        Guild guild = mock();
        Notification notification = mock();

        notificationService.migrateUserAlerts(TEST_CLIENT_TYPE, guild, 123L, List.of(notification));
        verify(notificationsDao).statusRecipientBatchUpdate(eq(NEW), eq("123"), eq(DISCORD_USER), any());
        verify(alertsDao).updateServerIdOf(any(), eq(PRIVATE_MESSAGES));

        notificationService.migrateUserAlerts(TEST_CLIENT_TYPE, guild, 123L, List.of(notification, notification));
        verify(notificationsDao, times(2)).statusRecipientBatchUpdate(eq(NEW), eq("123"), eq(DISCORD_USER), any());
        verify(alertsDao, times(2)).updateServerIdOf(any(), eq(PRIVATE_MESSAGES));
    }

    @Test
    void migrateUserNotifications() {
        NotificationsDao notificationsDao = mock();
        var txCtx = new TransactionalContext(mock(), READ_COMMITTED);
        var notificationService = new NotificationsService(txCtx);

        assertThrows(NullPointerException.class, () -> notificationService.migrateUserNotifications(null, DISCORD, 123L, List.of()));
        assertThrows(NullPointerException.class, () -> notificationService.migrateUserNotifications(mock(), null, 123L, List.of()));
        assertThrows(NullPointerException.class, () -> notificationService.migrateUserNotifications(mock(), DISCORD, 123L, null));

        notificationService.migrateUserNotifications(notificationsDao, DISCORD, 123L, List.of());
        verify(notificationsDao).statusRecipientBatchUpdate(eq(NEW), eq("123"), eq(DISCORD_USER), any());
    }

    @Test
    void updateStatusCallback() {
        Context context = mock();
        NotificationsDao notificationsDao = mock();
        DataServices dataServices = mock();
        when(context.dataServices()).thenReturn(dataServices);
        when(dataServices.notificationsDao()).thenReturn(v -> notificationsDao);
        var txCtx = new TransactionalContext(context, READ_COMMITTED);
        var notificationService = new NotificationsService(txCtx);

        Notification notification = mock();

        notificationService.updateStatusCallback(List.of(notification), false);
        verify(notificationsDao).statusBatchUpdate(eq(RETRY), any());

        notificationService.updateStatusCallback(List.of(notification, notification), true);
        verify(notificationsDao).statusBatchUpdate(eq(BLOCKED), any());
    }

    @Test
    void deleteCallback() {
        Context context = mock();
        NotificationsDao notificationsDao = mock();
        DataServices dataServices = mock();
        when(context.dataServices()).thenReturn(dataServices);
        when(dataServices.notificationsDao()).thenReturn(v -> notificationsDao);

        var notificationService = new NotificationsService(new TransactionalContext(context, READ_COMMITTED));
        Notification notification = mock();

        notificationService.deleteCallback(List.of(notification));
        verify(notificationsDao).delete(any());

        notificationService.deleteCallback(List.of(notification, notification));
        verify(notificationsDao, times(2)).delete(any());
    }
}