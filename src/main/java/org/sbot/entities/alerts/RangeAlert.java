package org.sbot.entities.alerts;

import net.dv8tion.jda.api.EmbedBuilder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.sbot.entities.FieldParser;
import org.sbot.entities.chart.DatedPrice;
import org.sbot.entities.chart.KLine;
import org.sbot.services.matching.MatchingService.MatchingAlert;
import org.sbot.services.matching.MatchingService.MatchingAlert.MatchingStatus;
import org.sbot.utils.MutableDecimal;

import java.util.List;
import java.util.Map;

import static java.util.Objects.requireNonNull;
import static org.sbot.services.matching.MatchingService.MatchingAlert.MatchingStatus.*;
import static org.sbot.utils.Dates.formatDiscord;
import static org.sbot.utils.Dates.formatDiscordRelative;
import static org.sbot.utils.Tickers.getSymbol;

public final class RangeAlert extends Alert {

    public RangeAlert(long id, @NotNull ClientType clientType, long userId, long serverId,
                      long creationDate, long listeningDate,
                      @NotNull String exchange, @NotNull String pair, @NotNull String message,
                      long fromPrice, byte fromPriceScale, long toPrice, byte toPriceScale,
                      long fromDate, long toDate,
                      long lastTrigger, long margin, byte marginScale, short repeat, short snooze) {
        super(id, Type.range, clientType, userId, serverId, creationDate, listeningDate, exchange, pair, message,
                fromPrice, fromPriceScale, toPrice, toPriceScale,
                fromDate, toDate, lastTrigger, margin, marginScale, repeat, snooze);
        checkArguments(fromPrice, fromPriceScale, toPrice, toPriceScale, fromDate, toDate);
    }

    public RangeAlert(@NotNull Map<FieldParser, Object> fields) {
        super(fields);
        checkArguments(fromPrice, fromPriceScale, toPrice, toPriceScale, fromDate, toDate);
    }

    private static void checkArguments(long fromPrice, byte fromPriceScale, long toPrice, byte toPriceScale, long fromDate, long toDate) {
        if(MutableDecimal.compareTo(fromPrice, fromPriceScale, toPrice, toPriceScale) > 0) {
            throw new IllegalArgumentException("from_price is higher than to_price");
        }
        if(NO_DATE != fromDate && NO_DATE != toDate) {
            if(fromDate > toDate) {
                throw new IllegalArgumentException("from_date is after to_date");
            } else if(fromDate == toDate) {
                throw new IllegalArgumentException("from_date and to_date can not be the same");
            }
        }
    }

    @Override
    @NotNull
    protected RangeAlert build(long id, @NotNull ClientType clientType, long userId, long serverId,
                            long creationDate, long listeningDate,
                            @NotNull String exchange, @NotNull String pair, @NotNull String message,
                            long fromPrice, byte fromPriceScale, long toPrice, byte toPriceScale,
                            long fromDate, long toDate,
                            long lastTrigger, long margin, byte marginScale, short repeat, short snooze) {
        return new RangeAlert(id, clientType, userId, serverId, creationDate, listeningDate, exchange, pair, message, fromPrice, fromPriceScale, toPrice, toPriceScale, fromDate, toDate, lastTrigger, margin, marginScale, repeat, snooze);
    }

    @NotNull
    public MatchingAlert match(@NotNull List<KLine> kLines, @Nullable KLine previousKLine, @NotNull MutableDecimal fromPriceBuffer, @NotNull MutableDecimal toPriceBuffer) {
        var match = findMatch(kLines, previousKLine, fromPriceBuffer, toPriceBuffer);
        return null == match ? new MatchingAlert(this, NOT_MATCHING, null) : match;
    }

    @Nullable
    public MatchingAlert findMatch(@NotNull List<KLine> kLines, @Nullable KLine previousKLine, @NotNull MutableDecimal fromPriceBuffer, @NotNull MutableDecimal toPriceBuffer) {
        requireNonNull(fromPriceBuffer);
        requireNonNull(toPriceBuffer);
        for (int i = 0, count = kLines.size(); i < count; i++) {
            KLine kLine = kLines.get(i);
            if (isListenableKLine(kLine) && isNewerKLine(kLine, previousKLine)) {
                if (datesInLimits(kLine, fromDate, toDate)) {
                    fromPriceBuffer.set(fromPrice, fromPriceScale);
                    toPriceBuffer.set(toPrice, toPriceScale);
                    KLine previous = filterListenableKLine(previousKLine);
                    if (priceInRange(kLine, fromPriceBuffer, toPriceBuffer, MARGIN_DISABLED, MARGIN_SCALE_DISABLED) ||
                            (null != previous && datesInLimits(previous, fromDate, toDate) &&
                                    priceCrossedRange(kLine, fromPriceBuffer, toPriceBuffer, previous))) {
                        return new MatchingAlert(this, MATCHED, kLine);
                    } else if (hasMargin() && priceInRange(kLine, fromPriceBuffer, toPriceBuffer, margin, marginScale)) {
                        return new MatchingAlert(this, MARGIN, kLine);
                    }
                }
                previousKLine = kLine;
            }
        }
        return null;
    }

    static boolean datesInLimits(@NotNull KLine kLine, long fromDate, long toDate) {
        return (NO_DATE == fromDate || fromDate <= kLine.closeTime()) &&
                (NO_DATE == toDate || toDate > kLine.closeTime());
    }

    static boolean priceInRange(@NotNull KLine kLine, @NotNull MutableDecimal low, @NotNull MutableDecimal high, long margin, byte marginScale) {
        if(low == high) {
            throw new IllegalArgumentException("Same low and high reference");
        }
        var savedValue = low.mantissa();
        var savedScale = low.exp();
        kLine.getLow(low).subtractRounded(margin, marginScale);
        boolean inRange = high.compareTo(low) >= 0;
        low.set(savedValue, savedScale);
        if(inRange) {
            savedValue = high.mantissa();
            savedScale = high.exp();
            kLine.getHigh(high).addRounded(margin, marginScale);
            inRange = low.compareTo(high) <= 0;
            high.set(savedValue, savedScale);
        }
        return inRange;
    }

    static boolean priceCrossedRange(@NotNull KLine kLine, @NotNull MutableDecimal low, @NotNull MutableDecimal high, @Nullable KLine previousKLine) {
        if(null == previousKLine) {
            return false;
        }
        var savedValue = low.mantissa();
        var savedScale = low.exp();
        boolean crossed = previousKLine.getLow(low).compareTo(high) < 0 || kLine.getLow(low).compareTo(high) <= 0;
        low.set(savedValue, savedScale);
        if(crossed) {
            savedValue = high.mantissa();
            savedScale = high.exp();
            crossed = previousKLine.getHigh(high).compareTo(low) > 0 || kLine.getHigh(high).compareTo(low) >= 0;
            high.set(savedValue, savedScale);
        }
        return crossed;
    }

    @Override
    @NotNull
     public EmbedBuilder asMessage(@NotNull MatchingStatus matchingStatus, @Nullable DatedPrice previousClose, long now) {
        String description = header(matchingStatus, previousClose, now) +
                "\n\n* id :\t" + id +
                footer(matchingStatus);
        var embed = new EmbedBuilder().setDescription(description);
        embed.addField("low", MutableDecimal.of(fromPrice, fromPriceScale).toString() + ' ' + getSymbol(getTicker2()), true);
        embed.addField("high", MutableDecimal.of(toPrice, toPriceScale).toString() + ' ' + getSymbol(getTicker2()), true);
        embed.addField("created", formatDiscordRelative(creationDate), true);
        if(NO_DATE != fromDate || NO_DATE != toDate) {
            if(NO_DATE == fromDate) {
                embed.addField("to date", formatDiscord(toDate) + '\n' + formatDiscordRelative(toDate), false);
            } else if(NO_DATE == toDate) {
                embed.addField("from date", formatDiscord(fromDate) + '\n' + formatDiscordRelative(fromDate), false);
            } else {
                embed.addField("from date", formatDiscord(fromDate) + '\n' + formatDiscordRelative(fromDate), true);
                embed.addField("to date", formatDiscord(toDate) + '\n' + formatDiscordRelative(toDate), true);
                embed.addBlankField(true);
            }
        }
        return embed;
    }
}
