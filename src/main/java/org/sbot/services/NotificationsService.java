package org.sbot.services;

import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.channel.middleman.MessageChannel;
import net.dv8tion.jda.api.exceptions.ErrorHandler;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.sbot.entities.Message;
import org.sbot.entities.settings.ServerSettings;
import org.sbot.entities.alerts.ClientType;
import org.sbot.entities.notifications.MigratedNotification.Reason;
import org.sbot.entities.notifications.Notification;
import org.sbot.entities.notifications.RecipientType;
import org.sbot.services.context.Context;
import org.sbot.services.dao.NotificationsDao;
import org.sbot.services.discord.Discord;

import java.util.List;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import static java.util.Collections.emptyList;
import static java.util.Objects.requireNonNull;
import static java.util.stream.Collectors.groupingBy;
import static net.dv8tion.jda.api.requests.ErrorResponse.CANNOT_SEND_TO_USER;
import static net.dv8tion.jda.api.requests.ErrorResponse.UNKNOWN_MEMBER;
import static net.dv8tion.jda.api.requests.ErrorResponse.UNKNOWN_USER;
import static org.jdbi.v3.core.transaction.TransactionIsolationLevel.READ_COMMITTED;
import static org.sbot.SpotBot.appProperties;
import static org.sbot.commands.MigrateCommand.migrateServerAlertsToPrivateChannel;
import static org.sbot.commands.MigrateCommand.migrateUserAlertsToPrivateChannel;
import static org.sbot.entities.settings.ServerSettings.DEFAULT_BOT_CHANNEL;
import static org.sbot.entities.settings.ServerSettings.DEFAULT_BOT_ROLE;
import static org.sbot.entities.alerts.Alert.Field.USER_ID;
import static org.sbot.entities.alerts.ClientType.DISCORD;
import static org.sbot.entities.notifications.Notification.NotificationStatus.*;
import static org.sbot.entities.notifications.RecipientType.DISCORD_USER;

public final class NotificationsService implements AutoCloseable {

    private static final Logger LOGGER = LogManager.getLogger(NotificationsService.class);

    private static final int RESEND_DELAY_MINUTES = Math.max(1, appProperties.getIntOr("notifications.resend.delay.minutes", 60));

    private static final int BATCH_SIZE = 1000;


    private final Context context;
    private final Semaphore semaphore = new Semaphore(0);
    private Thread worker;

    public NotificationsService(@NotNull Context context) {
        this.context = requireNonNull(context);
    }

    public synchronized void start() {
        if (null == worker) {
            worker = Thread.ofVirtual().name("Notifications handler").start(this::notificationsThread);
        }
    }

    @Override
    public void close() {
        Thread thread;
        synchronized (this) {
            thread = worker;
        }
        if (null != thread) {
            thread.interrupt();
            try {
                thread.join(TimeUnit.SECONDS.toMillis(10));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    void notificationsThread() {
        long retryDelay = TimeUnit.MINUTES.toNanos(RESEND_DELAY_MINUTES);
        long nextRetry = System.nanoTime();
        boolean recovering = true;
        try {
            while (!Thread.currentThread().isInterrupted()) {
                try {
                    if (System.nanoTime() - nextRetry >= 0) {
                        requeueNotifications(recovering);
                        recovering = false;
                        nextRetry = System.nanoTime() + retryDelay;
                    }
                    sendNewNotifications();
                    long remaining = nextRetry - System.nanoTime();
                    if (remaining > 0 && semaphore.tryAcquire(remaining, TimeUnit.NANOSECONDS)) {
                        semaphore.drainPermits();
                    }
                } catch (RuntimeException e) {
                    LOGGER.error("Unable to process queued notifications", e);
                    TimeUnit.SECONDS.sleep(1);
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void requeueNotifications(boolean recovering) {
        context.transaction(txCtx -> {
            var dao = txCtx.notificationsDao();
            if (recovering) {
                dao.requeue(SENDING);
            }
            dao.requeue(RETRY);
        }, READ_COMMITTED, true);
    }

    public void sendNotifications() {
        LOGGER.debug("Wake up Notifications thread");
        semaphore.release();
    }

    void sendNewNotifications() {
        record Recipient(RecipientType type, String id) {}
        List<Notification> notifications;
        while (!Thread.currentThread().isInterrupted() && !(notifications = loadNewNotifications()).isEmpty()) {
            LOGGER.debug("Found {} notifications to send", notifications.size());
            notifications.stream()
                    .collect(groupingBy(notification -> new Recipient(notification.recipientType, notification.recipientId)))
                    .forEach((recipient, batch) -> sendNotifications(recipient.type, recipient.id, batch));
        }
    }

    @NotNull
    List<Notification> loadNewNotifications() {
        return context.transactional(txCtx -> {
            var dao = txCtx.notificationsDao();
            var newNotifications = dao.getNewNotifications(BATCH_SIZE);
            if (!newNotifications.isEmpty()) {
                dao.statusBatchUpdate(SENDING, updater -> newNotifications.forEach(notification -> updater.batchId(notification.id)));
            }
            return newNotifications;
        }, READ_COMMITTED, true);
    }

    private void sendNotifications(@NotNull RecipientType recipientType, @NotNull String recipientId,
                                   @NotNull List<Notification> notifications) {
        try {
            switch (recipientType) {
                case DISCORD_USER -> sendDiscordUserNotifications(recipientId, notifications);
                case DISCORD_SERVER -> sendDiscordServerNotifications(recipientId, notifications);
            }
        } catch (RuntimeException e) {
            LOGGER.error("Unable to send notifications to {}", recipientId, e);
            updateStatusCallback(notifications, false);
        }
    }

    void sendDiscordUserNotifications(@NotNull String recipientId, @NotNull List<Notification> notifications) {
        requireNonNull(recipientId);
        requireNonNull(notifications);
        context.discord().userPrivateChannel(recipientId,
                channel -> notifications.forEach(notification -> sendDiscordNotification(channel, null, null, notification)),
                errorHandler(recipientId, notifications));
    }

    void sendDiscordServerNotifications(@NotNull String recipientId, @NotNull List<Notification> notifications) {
        long serverId = Long.parseLong(recipientId);
        requireNonNull(notifications);
        var guild = context.discord().guildServer(recipientId);
        if (null != guild) {
            var settings = context.transactional(txCtx -> txCtx.serverSettingsDao().getServerSettings(DISCORD, serverId),
                    READ_COMMITTED, true);
            var channelName = settings.map(ServerSettings::spotBotChannel).orElse(DEFAULT_BOT_CHANNEL);
            var spotBotChannel = Discord.spotBotChannel(guild, channelName).orElse(null);
            if (null != spotBotChannel) {
                var spotBotRole = settings.map(ServerSettings::spotBotRole).orElse(DEFAULT_BOT_ROLE);
                var spotBotRoleId = Discord.spotBotRole(guild, spotBotRole).map(Role::getId).orElse(null);
                sendDiscordServerNotifications(spotBotChannel, guild, spotBotRoleId, notifications);
                return;
            }
        }
        migrateServerAlerts(guild, recipientId, notifications);
    }

    private void sendDiscordServerNotifications(@NotNull MessageChannel channel, @NotNull Guild guild,
                                                 @Nullable String spotBotRoleId, @NotNull List<Notification> notifications) {
        var havingUserIdNotifications = notifications.stream().collect(groupingBy(notification -> notification.fields.containsKey(USER_ID)));
        havingUserIdNotifications.getOrDefault(false, emptyList())
                .forEach(notification -> sendDiscordNotification(channel, spotBotRoleId, null, notification));
        havingUserIdNotifications.getOrDefault(true, emptyList()).stream()
                .collect(groupingBy(notification -> (Long) notification.fields.get(USER_ID)))
                .forEach((userId, userNotifications) -> {
                    try {
                        guild.retrieveMemberById(userId).queue(
                                member -> userNotifications.forEach(notification ->
                                        sendDiscordNotification(channel, spotBotRoleId, userId, notification)),
                                discordMemberErrorHandler(guild, userId, userNotifications));
                    } catch (RuntimeException e) {
                        LOGGER.warn("Unable to retrieve Discord member {}", userId, e);
                        updateStatusCallback(userNotifications, false);
                    }
                });
    }

    private void sendDiscordNotification(@NotNull MessageChannel channel, @Nullable String spotBotRoleId,
                                         @Nullable Long userId, @NotNull Notification notification) {
        try {
            LOGGER.debug("Sending notification {}", notification);
            var messages = List.of(notification);
            Runnable onSuccess = () -> deleteCallback(messages);
            Consumer<Boolean> onFailure = blocked -> updateStatusCallback(messages, blocked);
            Discord.sendMessage(channel, asMessageWithRoleAndUser(spotBotRoleId, userId, notification), onSuccess, onFailure);
        } catch (IllegalArgumentException e) {
            LOGGER.error("Invalid Discord notification {}", notification.id, e);
            deleteCallback(List.of(notification));
        } catch (RuntimeException e) {
            LOGGER.error("Unable to send notification {}", notification.id, e);
            updateStatusCallback(List.of(notification), false);
        }
    }

    @NotNull
    static Message asMessageWithRoleAndUser(@Nullable String spotBotRoleId, @Nullable Long userId, @NotNull Notification notification) {
        return null != spotBotRoleId || null != userId ?
                notification.asMessage().withRoleUser(spotBotRoleId, userId) : // mentioned role and user, they get notified this way
                notification.asMessage();
    }

    ErrorHandler errorHandler(@NotNull String recipientId, @NotNull List<Notification> notifications) {
        requireNonNull(recipientId);
        requireNonNull(notifications);
        return new ErrorHandler(ex -> {
            LOGGER.info("Unable to retrieve Discord user {}", recipientId, ex);
            updateStatusCallback(notifications, false);
        }).handle(List.of(UNKNOWN_USER), e -> {
            LOGGER.info("Discord user {} was deleted", recipientId);
            deleteCallback(notifications);
        }).handle(List.of(CANNOT_SEND_TO_USER), e -> updateStatusCallback(notifications, true));
    }

    @NotNull
    ErrorHandler discordMemberErrorHandler(@NotNull Guild guild, long userId, @NotNull List<Notification> notifications) {
        requireNonNull(guild);
        requireNonNull(notifications);
        return errorHandler(String.valueOf(userId), notifications).handle(List.of(UNKNOWN_MEMBER), e -> {
            LOGGER.info("User {} is no longer a member of guild {}, migrating alerts to DMs", userId, guild.getIdLong());
            try {
                migrateUserAlerts(DISCORD, guild, userId, notifications);
            } catch (RuntimeException failure) {
                LOGGER.warn("Unable to migrate alerts for Discord user {}", userId, failure);
                updateStatusCallback(notifications, false);
            }
        });
    }

    void migrateServerAlerts(@Nullable Guild guild, @NotNull String recipientId, @NotNull List<Notification> notifications) {
        requireNonNull(notifications);
        context.transaction(txCtx -> {
            LOGGER.info("Unable to retrieve guild channel {}, migrating server alerts to DMs", recipientId);
            migrateServerAlertsToPrivateChannel(txCtx, DISCORD, Long.parseLong(recipientId), guild);
            var dao = txCtx.notificationsDao();
            var grouped = notifications.stream().collect(groupingBy(notification -> notification.fields.containsKey(USER_ID)));
            var unroutable = grouped.getOrDefault(false, emptyList());
            if (!unroutable.isEmpty()) {
                dao.delete(deleter -> unroutable.forEach(notification -> deleter.batchId(notification.id)));
            }
            grouped.getOrDefault(true, emptyList()).stream()
                    .collect(groupingBy(notification -> (Long) notification.fields.get(USER_ID)))
                    .forEach((userId, batch) -> migrateUserNotifications(dao, DISCORD, userId, batch));
        }, READ_COMMITTED, true);
        sendNotifications();
    }

    void migrateUserAlerts(@NotNull ClientType clientType, @NotNull Object server, long userId, @NotNull List<Notification> notifications) {
        context.transaction(txCtx -> {
            migrateUserAlertsToPrivateChannel(txCtx, clientType, userId, notifications.getFirst().locale, server, Reason.LEAVED);
            migrateUserNotifications(txCtx.notificationsDao(), clientType, userId, notifications);
        }, READ_COMMITTED, true);
        sendNotifications();
    }

    void migrateUserNotifications(@NotNull NotificationsDao notificationsDao, @NotNull ClientType clientType, long userId, @NotNull List<Notification> notifications) {
        requireNonNull(notifications);
        var recipientType = switch (clientType) { case DISCORD -> DISCORD_USER; };
        notificationsDao.statusRecipientBatchUpdate(NEW, String.valueOf(userId), recipientType,
                updater -> notifications.forEach(notification -> updater.batchId(notification.id)));
    }

    void updateStatusCallback(@NotNull List<Notification> notifications, boolean blocked) {
        context.transaction(txCtx -> txCtx.notificationsDao().statusBatchUpdate(blocked ? BLOCKED : RETRY,
                updater -> notifications.forEach(notification -> updater.batchId(notification.id))), READ_COMMITTED, true);
    }

    void deleteCallback(@NotNull List<Notification> notifications) {
        context.transaction(txCtx -> txCtx.notificationsDao().delete(
                deleter -> notifications.forEach(notification -> deleter.batchId(notification.id))), READ_COMMITTED, true);
    }
}
