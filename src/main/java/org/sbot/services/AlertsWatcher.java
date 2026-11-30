package org.sbot.services;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.sbot.entities.alerts.Alert;
import org.sbot.entities.alerts.ClientType;
import org.sbot.entities.notifications.DeletedNotification;
import org.sbot.entities.settings.UserSettings;
import org.sbot.exchanges.Exchange;
import org.sbot.exchanges.ExchangePair;
import org.sbot.services.context.Context;
import org.sbot.services.context.TransactionalContext;
import org.sbot.services.dao.AlertsDao;
import org.sbot.services.dao.NotificationsDao;
import org.sbot.services.dao.ServerSettingsDao;
import org.sbot.services.dao.UserSettingsDao;
import org.sbot.services.dao.UserSettingsDao.ClientTypeUserId;
import org.sbot.services.discord.Discord;
import org.sbot.utils.Dates;

import java.time.ZonedDateTime;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Stream;

import static java.util.Collections.emptyList;
import static java.util.Objects.requireNonNull;
import static org.sbot.SpotBot.appProperties;
import static org.sbot.entities.alerts.Alert.Type.range;
import static org.sbot.entities.alerts.Alert.Type.trend;
import static org.sbot.entities.alerts.Alert.isPrivate;
import static org.sbot.entities.settings.UserSettings.DEFAULT_LOCALE;
import static org.sbot.exchanges.Exchange.VIRTUAL;
import static org.sbot.services.discord.Discord.MESSAGE_PAGE_SIZE;
import static org.sbot.utils.MutableDecimal.ImmutableDecimal.ZERO;

public final class AlertsWatcher {

    private static final Logger LOGGER = LogManager.getLogger(AlertsWatcher.class);

    private static final int MAX_DBMS_SQL_IN_CLAUSE_VALUES = 1000;
    public static final int STREAM_BUFFER_SIZE = Math.min(MAX_DBMS_SQL_IN_CLAUSE_VALUES, MESSAGE_PAGE_SIZE);

    public static final int DONE_ALERTS_DELAY_WEEKS = Math.max(1, appProperties.getIntOr("alerts.done.drop.delay.weeks", 1));
    public static final int EXPIRED_ALERTS_DELAY_WEEKS = Math.max(1, appProperties.getIntOr("alerts.expired.drop.delay.weeks", 2));
    private static final int NOTIFICATIONS_DELETE_DELAY_MONTHS = Math.max(1, appProperties.getIntOr("notifications.delete.delay.months", 6));
    private static final int USERS_LAST_ACCESS_DELAY_MONTHS = Math.max(1, appProperties.getIntOr("settings.users.last-access.drop.delay.months", 6));
    private static final int SERVERS_LAST_ACCESS_DELAY_MONTHS = Math.max(1, appProperties.getIntOr("settings.servers.last-access.drop.delay.months", 12));

    private final Context context;

    public AlertsWatcher(Context context) {
        this.context = requireNonNull(context);
    }

    public void checkAlerts() {
        long start = System.currentTimeMillis();
        try {
            ZonedDateTime now = Dates.nowUtc(context.clock());
            long nowEpochMs = now.toInstant().toEpochMilli();
            context.transaction(txCtx -> expiredNotificationsCleanup(txCtx.notificationsDao(), now));
            context.transaction(txCtx -> expiredSettingsCleanup(txCtx.userSettingsDao(), txCtx.serverSettingsDao(), now));
            long deleted = context.transactional(txCtx -> expiredAlertsCleanup(txCtx, now));

            var reminders = context.transactional(txCtx -> pairsToCheck(txCtx.alertsDao(), nowEpochMs)
                    .getOrDefault(VIRTUAL.shortName, Set.of()));
            long matching = 0;
            for (String pair : reminders) {
                matching += raiseAlerts(nowEpochMs, pair);
            }
            if (deleted > 0 || matching > 0) {
                context.notificationService().sendNotifications();
            }

            context.streamingService().synchronizeStreams(() ->
                    context.transactional(txCtx -> marketPairs(pairsToCheck(txCtx.alertsDao(), nowEpochMs))));
            LOGGER.info("Alerts check completed in {}ms, {} reminders raised", System.currentTimeMillis() - start, matching);
        } catch (RuntimeException e) {
            LOGGER.error("Exception thrown while performing check alerts task", e);
        }
    }

    private static Set<ExchangePair> marketPairs(Map<String, Set<String>> exchangePairs) {
        var result = new HashSet<ExchangePair>();
        exchangePairs.forEach((name, pairs) -> {
            Exchange exchange;
            try {
                exchange = Exchange.of(name);
            } catch (IllegalArgumentException e) {
                LOGGER.warn("Unknown exchange: {}", name);
                return;
            }
            if (exchange != VIRTUAL) {
                pairs.forEach(pair -> result.add(ExchangePair.of(exchange, pair)));
            }
        });
        return result;
    }

    void expiredNotificationsCleanup(@NotNull NotificationsDao notificationsDao, @NotNull ZonedDateTime now) {
        long expirationDate = now.minusMonths(NOTIFICATIONS_DELETE_DELAY_MONTHS).toInstant().toEpochMilli();
        long deleted = notificationsDao.deleteHavingCreationDateBefore(expirationDate);
        LOGGER.debug("Deleting {} notifications with creation date < {}", deleted, expirationDate);
    }

    void expiredSettingsCleanup(@NotNull UserSettingsDao userSettingsDao, @NotNull ServerSettingsDao serverSettingsDao, @NotNull ZonedDateTime now) {
        long usersExpirationDate = now.minusMonths(USERS_LAST_ACCESS_DELAY_MONTHS).toInstant().toEpochMilli();
        long serversExpirationDate = now.minusMonths(SERVERS_LAST_ACCESS_DELAY_MONTHS).toInstant().toEpochMilli();
        long usersDeleted = 0L;
        long serversDeleted = 0L;
        for (var clientType : ClientType.values()) {
            usersDeleted += userSettingsDao.deleteHavingLastAccessBeforeAndNotInAlerts(clientType, usersExpirationDate);
            serversDeleted += serverSettingsDao.deleteHavingLastAccessBeforeAndNotInAlerts(clientType, serversExpirationDate);
        }
        LOGGER.debug("Deleting {} users with last access < {}, and {} servers with last access < {}", usersDeleted, usersExpirationDate, serversDeleted, serversExpirationDate);
    }

    long expiredAlertsCleanup(@NotNull TransactionalContext txCtx, @NotNull ZonedDateTime now) {
        var alertsDao = txCtx.alertsDao();
        long nowEpochMs = now.toInstant().toEpochMilli();
        Consumer<Stream<Alert>> alertsDeleter = alertDeleter(nowEpochMs, alertsDao, txCtx.notificationsDao(), txCtx.userSettingsDao());
        long expirationDate = now.minusWeeks(DONE_ALERTS_DELAY_WEEKS).toInstant().toEpochMilli();
        // filter by repeat < 0 instead of listeningDate null to distinguish case where user disabled the alert but want to keep it
        long total;
        long deleted = total = alertsDao.fetchAlertsWithoutMessageHavingRepeatNegativeAndLastTriggerBeforeOrNullAndCreationBefore(expirationDate, alertsDeleter);
        LOGGER.debug("Deleting {} alerts with repeat < 0 and lastTrigger or creation date < {}", deleted, expirationDate);
        expirationDate = now.minusWeeks(EXPIRED_ALERTS_DELAY_WEEKS).toInstant().toEpochMilli();
        total += deleted = alertsDao.fetchAlertsWithoutMessageByTypeHavingToDateBefore(trend, expirationDate, alertsDeleter);
        LOGGER.debug("Deleting {} trend alerts with toDate < {}", deleted, expirationDate);
        total += deleted = alertsDao.fetchAlertsWithoutMessageByTypeHavingToDateBefore(range, expirationDate, alertsDeleter);
        LOGGER.debug("Deleting {} range alerts with toDate < {}", deleted, expirationDate);
        return total;
    }

    @NotNull
    private Consumer<Stream<Alert>> alertDeleter(long now, @NotNull AlertsDao alertsDao, @NotNull NotificationsDao notificationsDao, @NotNull UserSettingsDao userSettingsDao) {
        var userLocales = new HashMap<ClientTypeUserId, Locale>();
        var guildNames = new HashMap<Long, String>();
        Function<ClientTypeUserId, Locale> userLocale = id -> userSettingsDao.getUserSettings(id.clientType(), id.userId())
                .map(UserSettings::locale).orElse(DEFAULT_LOCALE);
        Function<Long, String> guildName = id -> context.discord().guildServer(id).map(Discord::guildName).orElse("unknown");
        return alerts -> alertsDao.delete(deleter ->
                        alerts.forEach(alert -> {
                            var locale = userLocales.computeIfAbsent(ClientTypeUserId.of(alert.clientType, alert.userId), userLocale);
                            var serverName = switch (alert.clientType) {
                                case DISCORD -> isPrivate(alert.serverId) ? null : guildNames.computeIfAbsent(alert.serverId, guildName);
                            };
                            notificationsDao.addNotification(DeletedNotification.of(alert.clientType, now, locale, alert.userId, alert.id, alert.type, alert.pair, serverName, 1L, true));
                            deleter.batchId(alert.id);
                        }));
    }

    private Map<String, Set<String>> pairsToCheck(@NotNull AlertsDao alertsDao, long now) {
        return alertsDao.getPairsByExchangesHavingPastListeningDateWithActiveRange(now, context.parameters().checkPeriodMin());
    }

    private long raiseAlerts(long now, @NotNull String pair) {
        if(LOGGER.isDebugEnabled()) {
            LOGGER.debug("Processing pair [{}] on virtual exchange {} (Remainder Alerts)...", pair,
                    VIRTUAL.shortName);
        }
        try {
            return context.transactional(ctx -> context.matchingService().processMatchingAlerts(ctx, now, ExchangePair.of(VIRTUAL, pair), emptyList(), null, ZERO, ZERO));
        } catch (RuntimeException e) {
            LOGGER.error("Exception thrown while processing alerts for " + pair + " on virtual exchange " + VIRTUAL.shortName, e);
            return 0L;
        }
    }
}
