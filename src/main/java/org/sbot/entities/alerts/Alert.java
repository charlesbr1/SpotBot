package org.sbot.entities.alerts;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.utils.MarkdownUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.sbot.entities.FieldParser;
import org.sbot.entities.chart.DatedPrice;
import org.sbot.entities.chart.KLine;
import org.sbot.services.matching.MatchingService.MatchingAlert.MatchingStatus;
import org.sbot.utils.Dates;
import org.sbot.utils.MutableDecimal;
import org.sbot.utils.Tickers;

import java.awt.*;
import java.time.Duration;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.LongSupplier;

import static java.util.Objects.requireNonNull;
import static org.sbot.entities.FieldParser.Type.*;
import static org.sbot.entities.alerts.Alert.Field.*;
import static org.sbot.entities.alerts.Alert.Type.range;
import static org.sbot.entities.alerts.Alert.Type.trend;
import static org.sbot.entities.settings.UserSettings.NO_ID;
import static org.sbot.services.AlertsWatcher.DONE_ALERTS_DELAY_WEEKS;
import static org.sbot.services.AlertsWatcher.EXPIRED_ALERTS_DELAY_WEEKS;
import static org.sbot.services.matching.MatchingService.MatchingAlert.MatchingStatus.NOT_MATCHING;
import static org.sbot.utils.ArgumentValidator.*;
import static org.sbot.utils.Dates.*;
import static org.sbot.utils.Tickers.getSymbol;

public abstract class Alert {

    public enum Type {
        range("Range"),
        trend("Trend"),
        remainder("Remainder");

        public final String titleName;

        Type(@NotNull String titleName) {
            this.titleName = requireNonNull(titleName);
        }
    }

    public static final long NO_DATE = 0L;
    public static final long MARGIN_DISABLED = 0L;
    public static final byte MARGIN_SCALE_DISABLED = 0;
    public static final short DEFAULT_REPEAT = 10;
    public static final short DEFAULT_SNOOZE_HOURS = 8;
    public static final long PRIVATE_MESSAGES = NO_ID;
    public static final long NEW_ALERT_ID = NO_ID;

    public static final Color DISABLED_COLOR = Color.black;
    public static final Color PRIVATE_COLOR = Color.blue;
    public static final Color PRIVATE_SNOOZE_COLOR = PRIVATE_COLOR.darker().darker();
    public static final Color PUBLIC_COLOR = Color.green;
    public static final Color PUBLIC_SNOOZE_COLOR = Color.green.darker().darker();

    public enum Field implements FieldParser {
        ID(LONG), TYPE(ALERT_TYPE), CLIENT_TYPE(ALERT_CLIENT_TYPE),
        USER_ID(LONG), SERVER_ID(LONG),
        CREATION_DATE(LONG), LISTENING_DATE(LONG), LAST_TRIGGER(LONG),
        EXCHANGE(STRING), PAIR(STRING), MESSAGE(STRING),
        FROM_PRICE(LONG), FROM_PRICE_SCALE(BYTE), TO_PRICE(LONG), TO_PRICE_SCALE(BYTE),
        FROM_DATE(LONG), TO_DATE(LONG),
        MARGIN(LONG), MARGIN_SCALE(BYTE), REPEAT(SHORT), SNOOZE(SHORT);

        private final Type type;

        Field(@NotNull Type type) {
            this.type = requireNonNull(type);
        }

        @NotNull
        @Override
        public Object parse(@NotNull String value) {
            return type.parse(value);
        }
    }

    public final long id;

    public final Type type;

    public final ClientType clientType;
    public final long userId;

    public final long serverId; // = PRIVATE_ALERT for private channel
    public final long creationDate;
    // NO_DATE when disabled
    public final long listeningDate;

    // updated when an alert is raised
    public final long lastTrigger;
    public final String exchange;
    public final String pair;
    public final String message;

    public final long fromPrice;
    public final long toPrice;
    public final long fromDate;
    public final long toDate;

    public final long margin;
    public final short repeat;
    public final short snooze;

    public final byte fromPriceScale;
    public final byte toPriceScale;
    public final byte marginScale;

    protected Alert(long id, @NotNull Type type, @NotNull ClientType clientType, long userId, long serverId,
                    long creationDate, long listeningDate,
                    @NotNull String exchange, @NotNull String pair, @NotNull String message,
                    long fromPrice, byte fromPriceScale, long toPrice, byte toPriceScale,
                    long fromDate, long toDate, long lastTrigger,
                    long margin, byte marginScale, short repeat, short snooze) {
        this.id = id;
        this.type = requireNonNull(type, "missing Alert type");
        this.clientType = requireNonNull(clientType, "missing Alert clientType");
        this.userId = userId;
        this.serverId = serverId;
        this.creationDate = requireEpoch(creationDate);
        if(NO_DATE != listeningDate && listeningDate < creationDate) {
            throw new IllegalArgumentException("listeningDate before creationDate");
        }
        if(NO_DATE != lastTrigger && lastTrigger < creationDate) {
            throw new IllegalArgumentException("lastTrigger before creationDate");
        }
        this.listeningDate = listeningDate;
        this.lastTrigger = lastTrigger;
        var xchange = requireAnyExchange(exchange);
        this.exchange = xchange.shortName;
        this.pair = requireExchangePairOrFormat(xchange, pair);
        this.message = requireAlertMessageMaxLength(message);
        this.fromPrice = requirePositive(fromPrice);
        this.fromPriceScale = fromPriceScale;
        this.toPrice = requirePositive(toPrice);
        this.toPriceScale = toPriceScale;
        this.fromDate = requirePositive(fromDate);
        this.toDate = requirePositive(toDate);
        this.margin = requirePositive(margin);
        this.marginScale = marginScale;
        this.repeat = repeat;
        this.snooze = requireSnooze(snooze);
    }

    protected Alert(@NotNull Map<FieldParser, Object> fields) {
        this((long) fields.get(ID), (Type) fields.get(TYPE), (ClientType) fields.get(CLIENT_TYPE),
                (long) fields.get(USER_ID), (long) fields.get(SERVER_ID),
                (long) fields.get(CREATION_DATE), (long) fields.get(LISTENING_DATE),
                (String) fields.get(EXCHANGE), (String) fields.get(PAIR), (String) fields.get(MESSAGE),
                (long) fields.get(FROM_PRICE), (byte) fields.get(FROM_PRICE_SCALE),
                (long) fields.get(TO_PRICE), (byte) fields.get(TO_PRICE_SCALE),
                (long) fields.get(FROM_DATE), (long) fields.get(TO_DATE),
                (long) fields.get(LAST_TRIGGER), (long) fields.get(MARGIN), (byte) fields.get(MARGIN_SCALE),
                (short) fields.get(REPEAT), (short) fields.get(SNOOZE));
    }

    @NotNull
    protected abstract Alert build(long id, @NotNull ClientType clientType, long userId, long serverId,
                               long creationDate, long listeningDate,
                               @NotNull String exchange, @NotNull String pair, @NotNull String message,
                               long fromPrice, byte fromPriceScale, long toPrice, byte toPriceScale,
                               long fromDate, long toDate,
                               long lastTrigger, long margin, byte marginScale,
                               short repeat, short snooze);

    public Map<Field, Object> fieldsMap() {
        var fields = new EnumMap<>(Field.class);
        fields.put(ID, id);
        fields.put(TYPE, type);
        fields.put(CLIENT_TYPE, clientType);
        fields.put(USER_ID, userId);
        fields.put(SERVER_ID, serverId);
        fields.put(CREATION_DATE, creationDate);
        fields.put(LISTENING_DATE, listeningDate);
        fields.put(LAST_TRIGGER, lastTrigger);
        fields.put(EXCHANGE, exchange);
        fields.put(PAIR, pair);
        fields.put(MESSAGE, message);
        fields.put(FROM_PRICE, fromPrice);
        fields.put(FROM_PRICE_SCALE, fromPriceScale);
        fields.put(TO_PRICE, toPrice);
        fields.put(TO_PRICE_SCALE, toPriceScale);
        fields.put(FROM_DATE, fromDate);
        fields.put(TO_DATE, toDate);
        fields.put(MARGIN, margin);
        fields.put(MARGIN_SCALE, marginScale);
        fields.put(REPEAT, repeat);
        fields.put(SNOOZE, snooze);
        return fields;
    }

    public static Alert of(@NotNull Map<FieldParser, Object> fields) {
        return switch ((Type) fields.get(TYPE)) {
            case range -> new RangeAlert(fields);
            case trend -> new TrendAlert(fields);
            case remainder -> new RemainderAlert(fields);
        };
    }

    @NotNull
    public abstract EmbedBuilder asMessage(@NotNull MatchingStatus matchingStatus, @Nullable DatedPrice previousClose, long now);

    public static boolean isPrivate(long serverId) {
        return PRIVATE_MESSAGES == serverId;
    }


    public final long getId() {
        return id;
    }

    public final long getUserId() {
        return userId;
    }

    @NotNull
    public final String getExchange() {
        return exchange;
    }

    @NotNull
    public final String getPair() {
        return pair;
    }

    @NotNull
    public final String getTicker2() {
        return pair.substring(pair.indexOf('/') + 1);
    }

    @NotNull
    public final String getMessage() {
        return message;
    }

    @NotNull
    public final Alert withId(@NotNull LongSupplier idGenerator) {
        if(NEW_ALERT_ID != this.id) {
            throw new IllegalStateException("Can't update the id of an already stored alert");
        }
        return build(idGenerator.getAsLong(), clientType, userId, serverId, creationDate, listeningDate, exchange, pair, message, fromPrice, fromPriceScale, toPrice, toPriceScale, fromDate, toDate, lastTrigger, margin, marginScale, repeat, snooze);
    }

    @NotNull
    public final Alert withServerId(long serverId) {
        return build(id, clientType, userId, serverId, creationDate, listeningDate, exchange, pair, message, fromPrice, fromPriceScale, toPrice, toPriceScale, fromDate, toDate, lastTrigger, margin, marginScale, repeat, snooze);
    }

    @NotNull
    public final Alert withFromPrice(@NotNull MutableDecimal fromPrice) {
        return build(id, clientType, userId, serverId, creationDate, listeningDate, exchange, pair, message, fromPrice.mantissa(), fromPrice.exp(), toPrice, toPriceScale, fromDate, toDate, lastTrigger, margin, marginScale, repeat, snooze);
    }

    @NotNull
    public final Alert withToPrice(@NotNull MutableDecimal toPrice) {
        return build(id, clientType, userId, serverId, creationDate, listeningDate, exchange, pair, message, fromPrice, fromPriceScale, toPrice.mantissa(), toPrice.exp(), fromDate, toDate, lastTrigger, margin, marginScale, repeat, snooze);
    }

    @NotNull
    public final Alert withFromDate(long fromDate) {
        return build(id, clientType, userId, serverId, creationDate, listeningDate, exchange, pair, message, fromPrice, fromPriceScale, toPrice, toPriceScale, fromDate, toDate, lastTrigger, margin, marginScale, repeat, snooze);
    }

    @NotNull
    public final Alert withToDate(long toDate) {
        return build(id, clientType, userId, serverId, creationDate, listeningDate, exchange, pair, message, fromPrice, fromPriceScale, toPrice, toPriceScale, fromDate, toDate, lastTrigger, margin, marginScale, repeat, snooze);
    }

    @NotNull
    public final Alert withMessage(@NotNull String message) {
        return build(id, clientType, userId, serverId, creationDate, listeningDate, exchange, pair, message, fromPrice, fromPriceScale, toPrice, toPriceScale, fromDate, toDate, lastTrigger, margin, marginScale, repeat, snooze);
    }

    @NotNull
    public final Alert withMargin(@NotNull MutableDecimal margin) {
        return build(id, clientType, userId, serverId, creationDate, listeningDate, exchange, pair, message, fromPrice, fromPriceScale, toPrice, toPriceScale, fromDate, toDate, lastTrigger, margin.mantissa(), margin.exp(), repeat, snooze);
    }

    @NotNull
    public final Alert withLastTriggerMargin(long lastTrigger, @NotNull MutableDecimal margin) {
        return build(id, clientType, userId, serverId, creationDate, listeningDate, exchange, pair, message, fromPrice, fromPriceScale, toPrice, toPriceScale, fromDate, toDate, lastTrigger, margin.mantissa(), margin.exp(), repeat, snooze);
    }

    public final Alert withSnooze(short snooze) {
        return build(id, clientType, userId, serverId, creationDate, listeningDate, exchange, pair, message, fromPrice, fromPriceScale, toPrice, toPriceScale, fromDate, toDate, lastTrigger, margin, marginScale, repeat, snooze);
    }

    @NotNull
    public final Alert withRepeat(short repeat) {
        return build(id, clientType, userId, serverId, creationDate, listeningDate, exchange, pair, message, fromPrice, fromPriceScale, toPrice, toPriceScale, fromDate, toDate, lastTrigger, margin, marginScale, repeat, snooze);
    }

    @NotNull
    public final Alert withListeningDateSnooze(long listeningDate, short snooze) {
        return build(id, clientType, userId, serverId, creationDate, listeningDate, exchange, pair, message, fromPrice, fromPriceScale, toPrice, toPriceScale, fromDate, toDate, lastTrigger, margin, marginScale, repeat, snooze);
    }

    @NotNull
    public final Alert withListeningDateRepeat(long listeningDate, short repeat) {
        return build(id, clientType, userId, serverId, creationDate, listeningDate, exchange, pair, message, fromPrice, fromPriceScale, toPrice, toPriceScale, fromDate, toDate, lastTrigger, margin, marginScale, repeat, snooze);
    }

    @NotNull
    public final Alert withListeningDateFromDate(long listeningDate, long fromDate) {
        return build(id, clientType, userId, serverId, creationDate, listeningDate, exchange, pair, message, fromPrice, fromPriceScale, toPrice, toPriceScale, fromDate, toDate, lastTrigger, margin, marginScale, repeat, snooze);
    }

    @NotNull
    public final Alert withListeningDateLastTriggerMarginRepeat(long listeningDate, long lastTrigger, @NotNull MutableDecimal margin, short repeat) {
        return build(id, clientType, userId, serverId, creationDate, listeningDate, exchange, pair, message, fromPrice, fromPriceScale, toPrice, toPriceScale, fromDate, toDate, lastTrigger, margin.mantissa(), margin.exp(), repeat, snooze);
    }

    public boolean isEnabled() {
        return NO_DATE != listeningDate;
    }

    public boolean inSnooze(long now) {
        requireEpoch(now);
        return NO_DATE != listeningDate && listeningDate > now && // alert is in snooze
                (trend == type || (range == type && NO_DATE == fromDate) ||
                        (NO_DATE != fromDate && listeningDate > fromDate));
    }

    protected boolean isListenableKLine(@NotNull KLine kLine) {
        return NO_DATE != listeningDate && listeningDate <= kLine.openTime();
    }

    protected static boolean isNewerKLine(@NotNull KLine kLine, @Nullable KLine previousKLine) {
        return null == previousKLine || kLine.closeTime() > previousKLine.closeTime();
    }

    @Nullable
    protected KLine filterListenableKLine(@Nullable KLine previousKLine) {
        return null == previousKLine || isListenableKLine(previousKLine) ? previousKLine : null;
    }

    @NotNull
    public final EmbedBuilder descriptionMessage(long now, @Nullable String serverName) {
        var color = DISABLED_COLOR;
        if(isEnabled()) {
            var inSnooze = listeningDate >= plusMinutes(now, 1L);
            if(inSnooze) {
                color = isPrivate(serverId) ? PRIVATE_SNOOZE_COLOR : PUBLIC_SNOOZE_COLOR;
            } else {
                color = isPrivate(serverId) ? PRIVATE_COLOR : PUBLIC_COLOR;
            }
        }
        return asMessage(NOT_MATCHING, null, now)
                .setColor(color)
                .appendDescription(null != serverName ? "\n\nserver : " + serverName : "");
    }

    @NotNull
    protected final String header(@NotNull MatchingStatus matchingStatus, @Nullable DatedPrice previousClose, long now) {
        requireEpoch(now);
        String header = matchingStatus.notMatching() ? type.titleName + " Alert set by <@" + userId + '>' :
                "<@" + userId + ">\nYour " + type.name() + " set";
        return header + " on " + exchange + ' ' + pair +
                (matchingStatus.notMatching() ? "" : (matchingStatus.isMargin() ? " reached **margin** threshold. Set a new one using :\n\n" +
                        MarkdownUtil.quote("*update margin " + id + " 'amount in " + getSymbol(getTicker2()) + "'*") :
                        " was **tested !**") +  "\n\n:rocket: Check out the price !!") +
                (matchingStatus.notMatching() ? withListeningTime(now) : "") +
                (matchingStatus.notMatching() ? (NO_DATE != lastTrigger ? "\n\nRaised " + formatDiscordRelative(lastTrigger) : "") :
                        Optional.ofNullable(previousClose).map(DatedPrice::price)
                                .map(price -> Tickers.formatPrice(price, getTicker2()))
                                .map(price -> "\n\nLast close : " + price + " " + formatDiscordRelative(previousClose.dateTime()))
                                .orElse(""));    }

    @NotNull
    protected final String footer(@NotNull MatchingStatus matchingStatus) {
        int nextRepeat = matchingStatus.notMatching() ? repeat : repeat - 1;
        return "\n* margin / repeat / snooze :\t" +
                (matchingStatus.notMatching() && hasMargin() ? MutableDecimal.of(margin, marginScale).toString() + ' ' + getSymbol(getTicker2()) : "disabled") +
                " / " + (nextRepeat < 0 ? "disabled" : nextRepeat) +
                " / " + snooze + (snooze > 1 ? " hours" : " hour");
    }

    boolean hasMargin() {
        return margin > MARGIN_DISABLED;
    }

    public static final String DISABLED = "DISABLED";

    protected final String withListeningTime(long now) {
        long expirationDate = NO_DATE;
        String deleteDate = "";
        if(NO_DATE != toDate && toDate < now) {
            expirationDate = plusWeeks(toDate, EXPIRED_ALERTS_DELAY_WEEKS);
            deleteDate = "  (will be deleted" + (expirationDate > now ? ' ' + Dates.formatDiscordRelative(expirationDate) : "") + ')';
        }
        if(!isEnabled()) {
            if(repeat < 0) {
                var date = (NO_DATE != lastTrigger ? lastTrigger : creationDate) +
                        Duration.ofDays(7L * DONE_ALERTS_DELAY_WEEKS).toMillis();
                if(NO_DATE == expirationDate || date < expirationDate) {
                    deleteDate = "  (will be deleted" + (date > now ? ' ' + Dates.formatDiscordRelative(date) : "") + ')';
                }
            }
            return "\n\n" + MarkdownUtil.bold(DISABLED) + (deleteDate.isEmpty() ? deleteDate :  MarkdownUtil.italics(deleteDate));
        }
        if(listeningDate < plusMinutes(now, 1L)) {
            return deleteDate.isEmpty() ? deleteDate : "\n\n" + MarkdownUtil.italics(deleteDate.trim());
        }
        return "\n\n" + MarkdownUtil.bold("SNOOZE until " + Dates.formatDiscordRelative(listeningDate)) + (deleteDate.isEmpty() ? deleteDate :  MarkdownUtil.italics(deleteDate));
    }

    @Override
    public final boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Alert alert)) return false;
        return id == alert.id;
    }

    @Override
    public final int hashCode() {
        return Objects.hash(id);
    }

    @Override
    public final String toString() {
        return "Alert{" +
                "id=" + id +
                ", type=" + type +
                ", clientType=" + clientType +
                ", userId=" + userId +
                ", serverId=" + serverId +
                ", creationDate=" + creationDate +
                ", listeningDate=" + listeningDate +
                ", lastTrigger=" + lastTrigger +
                ", exchange='" + exchange + '\'' +
                ", pair='" + pair + '\'' +
                ", message='" + message + '\'' +
                ", fromPrice=" + fromPrice +
                ", toPrice=" + toPrice +
                ", fromDate=" + fromDate +
                ", toDate=" + toDate +
                ", margin=" + margin +
                ", repeat=" + repeat +
                ", snooze=" + snooze + '}';
    }
}
