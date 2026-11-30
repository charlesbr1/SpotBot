package org.sbot.services.dao.memory;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.sbot.entities.alerts.Alert;
import org.sbot.entities.alerts.ClientType;
import org.sbot.services.dao.AlertsDao;
import org.sbot.services.dao.BatchEntry;
import org.sbot.services.dao.UserSettingsDao;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.LongStream;
import java.util.stream.Stream;

import static java.util.Collections.emptyMap;
import static java.util.Comparator.comparing;
import static java.util.Objects.requireNonNull;
import static java.util.stream.Collectors.*;
import static org.sbot.entities.alerts.Alert.*;
import static org.sbot.entities.alerts.Alert.Type.range;
import static org.sbot.entities.alerts.Alert.Type.remainder;
import static org.sbot.services.dao.BatchEntry.longId;
import static org.sbot.utils.ArgumentValidator.*;
import static org.sbot.utils.Dates.*;
import static org.sbot.utils.MutableDecimal.ImmutableDecimal.ZERO;

public final class AlertsMemory implements AlertsDao {

    private static final Logger LOGGER = LogManager.getLogger(AlertsMemory.class);

    private final Map<Long, Alert> alerts = new ConcurrentHashMap<>();

    private final AtomicLong idGenerator = new AtomicLong(1L);

    public final UserSettingsDao userSettingsDao;

    public AlertsMemory() {
        LOGGER.debug("Loading memory storage for alerts");
        this.userSettingsDao = new UserSettingsMemory(this);
    }

    @NotNull
    static Predicate<Alert> asSearchFilter(@NotNull SelectionFilter filter) {
        return Stream.<Optional<Predicate<Alert>>>of(
                        Optional.of(filter.clientType()).map(clientType -> alert -> alert.clientType == clientType),
                        Optional.ofNullable(filter.serverId()).map(serverId -> alert -> alert.serverId == serverId),
                        Optional.ofNullable(filter.userId()).map(userId -> alert -> alert.userId == userId),
                        Optional.ofNullable(filter.type()).map(type -> alert -> alert.type == type),
                        Optional.ofNullable(filter.tickerOrPair()).map(tickerOrPair -> alert -> alert.pair.contains(tickerOrPair)))
                .flatMap(Optional::stream).reduce(Predicate::and).orElse(alert -> true);
    }

    @Override
    public long fetchAlertsWithoutMessageByExchangeAndPairHavingPastListeningDateWithActiveRange(@NotNull String exchange, @NotNull String pair, long now, long rangeEndAfter, int checkPeriodMin, @NotNull Consumer<Stream<Alert>> alertsConsumer) {
        LOGGER.debug("fetchAlertsWithoutMessageByExchangeAndPairHavingPastListeningDateWithActiveRange {} {} {} {}", exchange, pair, now, checkPeriodMin);
        requireNonNull(exchange); requireNonNull(pair); requireEpoch(now); requireEpoch(rangeEndAfter);
        long[] read = new long[] {0L};
        alertsConsumer.accept(havingPastListeningDateWithActiveRange(now, rangeEndAfter, checkPeriodMin, alerts.values().stream()
                .filter(alert -> alert.exchange.equals(exchange) && alert.pair.equals(pair)))
                .filter(alert -> ++read[0] != 0));
        return read[0];
    }

    @NotNull
    private Stream<Alert> havingPastListeningDateWithActiveRange(long now, long rangeEndAfter, int checkPeriodMin, @NotNull Stream<Alert> alerts) {
        long nowPlusOneSecond = plusSeconds(now, 1L);
        long nowPlusDelta = plusMinutes(now, Math.ceilDiv(requirePositive(checkPeriodMin), 2));
        return alerts.filter(alert ->
                (NO_DATE != alert.listeningDate && alert.listeningDate <= nowPlusOneSecond) &&
                (alert.type != remainder || alert.fromDate < nowPlusDelta) &&
                (alert.type != range || (NO_DATE == alert.toDate || alert.toDate > rangeEndAfter)));
    }

    @Override
    public long fetchAlertsWithoutMessageHavingRepeatNegativeAndLastTriggerBeforeOrNullAndCreationBefore(long expirationDate, @NotNull Consumer<Stream<Alert>> alertsConsumer) {
        LOGGER.debug("fetchAlertsWithoutMessageHavingRepeatNegativeAndLastTriggerBeforeOrNullAndCreationBefore {}", expirationDate);
        requireEpoch(expirationDate);
        long[] read = new long[] {0L};
        Predicate<Alert> predicate = alert -> alert.repeat < 0 &&
                    ((NO_DATE != alert.lastTrigger && alert.lastTrigger < expirationDate) ||
                    (NO_DATE == alert.lastTrigger && alert.creationDate < expirationDate)) &&
                ++read[0] != 0;
        alertsConsumer.accept(alerts.values().stream().filter(predicate));
        return read[0];
    }

    @Override
    public long fetchAlertsWithoutMessageByTypeHavingToDateBefore(@NotNull Type type, long expirationDate, @NotNull Consumer<Stream<Alert>> alertsConsumer) {
        LOGGER.debug("fetchAlertsWithoutMessageByTypeHavingToDateBefore {} {}", type, expirationDate);
        requireNonNull(type); requireEpoch(expirationDate);
        long[] read = new long[] {0L};
        Predicate<Alert> typeAndToDateBefore = alert -> alert.type == type && NO_DATE != alert.toDate &&
                alert.toDate < expirationDate && ++read[0] != 0;
        alertsConsumer.accept(alerts.values().stream().filter(typeAndToDateBefore));
        return read[0];
    }

    @Override
    @NotNull
    public Map<String, Set<String>> getPairsByExchangesHavingPastListeningDateWithActiveRange(long now, int checkPeriodMin) {
        LOGGER.debug("getPairsByExchangesHavingPastListeningDateWithActiveRange {} {}", now, checkPeriodMin);
        return havingPastListeningDateWithActiveRange(requireEpoch(now), now, checkPeriodMin, alerts.values().stream())
                .collect(groupingBy(Alert::getExchange, mapping(Alert::getPair, toSet())));
    }

    @Override
    @NotNull
    public List<Long> getUserIdsByServerId(@NotNull ClientType clientType, long serverId) {
        LOGGER.debug("getUserIdsByServerId {} {}", clientType, serverId);
        requireNonNull(clientType);
        return alerts.values().stream()
                .filter(alert -> alert.clientType == clientType && alert.serverId == serverId)
                .map(Alert::getUserId).toList();
    }

    @Override
    public Optional<Alert> getAlert(@NotNull ClientType clientType, long alertId) {
        LOGGER.debug("getAlert {} {}", clientType, alertId);
        requireNonNull(clientType);
        return Optional.ofNullable(alerts.get(alertId))
                .filter(a -> clientType == a.clientType);
    }

    @Override
    public Optional<Alert> getAlertWithoutMessage(@NotNull ClientType clientType, long alertId) {
        LOGGER.debug("getAlertWithoutMessage {} {}", clientType, alertId);
        requireNonNull(clientType);
        return Optional.ofNullable(alerts.get(alertId))
                .filter(a -> clientType == a.clientType)
                .map(alert -> alert.withMessage("")); // erase the message to simulate the SQL layer
    }

    @Override
    @NotNull
    public Map<Long, String> getAlertMessages(@NotNull LongStream alertIds) {
        var alertIdSet = alertIds.boxed().collect(toSet());
        LOGGER.debug("getAlertMessages {}", alertIdSet);
        return alertIdSet.isEmpty() ? emptyMap() :
                alerts.values().stream().filter(alert -> alertIdSet.contains(alert.id))
                        .collect(toMap(Alert::getId, Alert::getMessage));
    }

    @Override
    public long countAlerts(@NotNull SelectionFilter filter) {
        LOGGER.debug("countAlerts {}", filter);
        return getAlertsStream(filter).count();
    }

    Stream<Alert> getAlertsStream(@NotNull SelectionFilter filter) {
        return alerts.values().stream().filter(asSearchFilter(filter));
    }

    @NotNull
    @Override
    public List<Alert> getAlertsOrderByPairUserIdId(@NotNull SelectionFilter filter, long offset, long limit) {
        var order = null != filter.userId() ?
                comparing(Alert::getPair).thenComparing(Alert::getId) :
                comparing(Alert::getPair).thenComparing(Alert::getUserId).thenComparing(Alert::getId);
        return getAlertsStream(filter).sorted(order).skip(offset).limit(requireStrictlyPositive(limit)).toList();
    }

    @Override
    public long addAlert(@NotNull Alert alert) {
        if(NEW_ALERT_ID != alert.id) {
            throw new IllegalArgumentException("Alert id is not new : " + alert);
        } else if(!userSettingsDao.userExists(alert.clientType, alert.userId)) {
            throw new IllegalArgumentException("Alert reference an user not found in userSettings : " + alert);
        }
        alert = alert.withId(idGenerator::getAndIncrement);
        LOGGER.debug("addAlert {}", alert);
        alerts.put(alert.id, alert);
        return alert.id;
    }

    @Override
    // memory dao directly store the provided alert
    public void update(@NotNull Alert alert, @NotNull Set<UpdateField> fields) {
        LOGGER.debug("update {} {}", fields, alert);
        requireNonNull(fields); // unused, simulate sql layer
        alerts.computeIfPresent(alert.id, (id, a) -> alert);
    }

    @Override
    public long updateServerIdOf(@NotNull SelectionFilter filter, long newServerId) {
        LOGGER.debug("updateServerIdOf {} {}", filter, newServerId);
        long[] updated = new long[] {0L};
        var selection = asSearchFilter(filter).and(a -> ++updated[0] != 0);
        alerts.replaceAll((alertId, alert) ->
                selection.test(alert) ? alert.withServerId(newServerId) : alert);
        return updated[0];
    }

    @Override
    public void delete(@NotNull ClientType clientType, long alertId) {
        LOGGER.debug("delete {} {}", clientType, alertId);
        requireNonNull(clientType);
        alerts.computeIfPresent(alertId, (id, alert) -> clientType == alert.clientType ? null : alert);
    }

    @Override
    public long delete(@NotNull SelectionFilter filter) {
        LOGGER.debug("delete {}", filter);
        long[] deleted = new long[] {0L};
        alerts.values().removeIf(asSearchFilter(filter).and(a -> ++deleted[0] != 0));
        return deleted[0];
    }

    @Override
    public void matchedAlertBatchUpdates(long now, @NotNull Consumer<BatchEntry> updater) {
        LOGGER.debug("matchedAlertBatchUpdates");
        requireEpoch(now);
        updater.accept(ids -> alerts.computeIfPresent(longId(ids),
                (id, alert) -> alert.withListeningDateLastTriggerMarginRepeat(
                        alert.repeat > 0 ? plusHours(now, alert.snooze) : NO_DATE, // listening date
                        now, // last trigger
                        ZERO, (short) (alert.repeat - 1))));
    }

    @Override
    public void marginAlertBatchUpdates(long now, @NotNull Consumer<BatchEntry> updater) {
        LOGGER.debug("marginAlertBatchUpdates");
        requireEpoch(now);
        updater.accept(ids -> alerts.computeIfPresent(longId(ids),
                (id, alert) -> alert.withLastTriggerMargin(now, ZERO)));
    }

    @Override
    public void delete(@NotNull Consumer<BatchEntry> deleter) {
        LOGGER.debug("batchDelete");
        deleter.accept(ids -> alerts.remove(longId(ids)));
    }
}
