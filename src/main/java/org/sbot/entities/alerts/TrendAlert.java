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
import static org.sbot.entities.alerts.RangeAlert.priceInRange;
import static org.sbot.services.matching.MatchingService.MatchingAlert.MatchingStatus.*;
import static org.sbot.utils.ArgumentValidator.requireEpoch;
import static org.sbot.utils.Dates.formatDiscord;
import static org.sbot.utils.Dates.formatDiscordRelative;
import static org.sbot.utils.MutableDecimal.ImmutableDecimal.ZERO;
import static org.sbot.utils.Tickers.formatPrice;
import static org.sbot.utils.Tickers.getSymbol;

public final class TrendAlert extends Alert {

    public TrendAlert(long id, @NotNull ClientType clientType, long userId, long serverId,
                      long creationDate, long listeningDate,
                      @NotNull String exchange, @NotNull String pair, @NotNull String message,
                      long fromPrice, byte fromPriceScale, long toPrice, byte toPriceScale,
                      long fromDate, long toDate,
                      long lastTrigger, long margin, byte marginScale,
                      short repeat, short snooze) {
        super(id, Type.trend, clientType, userId, serverId, creationDate, listeningDate, exchange, pair, message,
                fromPrice, fromPriceScale, toPrice, toPriceScale,
                fromDate, toDate, lastTrigger, margin, marginScale, repeat, snooze);
        checkArguments(fromDate, toDate);
    }

    public TrendAlert(@NotNull Map<FieldParser, Object> fields) {
        super(fields);
        checkArguments(fromDate, toDate);
    }

    private static void checkArguments(long fromDate, long toDate) {
        if(requireEpoch(fromDate) > requireEpoch(toDate)) {
            throw new IllegalArgumentException("from_date is after to_date");
        } else if(fromDate == toDate) {
            throw new IllegalArgumentException("from_date and to_date can not be the same");
        }
    }

    @Override
    @NotNull
    protected TrendAlert build(long id, @NotNull ClientType clientType, long userId, long serverId,
                            long creationDate, long listeningDate,
                            @NotNull String exchange, @NotNull String pair, @NotNull String message,
                               long fromPrice, byte fromPriceScale, long toPrice, byte toPriceScale,
                            long fromDate, long toDate,
                            long lastTrigger, long margin, byte marginScale, short repeat, short snooze) {
        return new TrendAlert(id, clientType, userId, serverId, creationDate, listeningDate, exchange, pair, message, fromPrice, fromPriceScale, toPrice, toPriceScale, fromDate, toDate, lastTrigger, margin, marginScale, repeat, snooze);
    }

    @NotNull
    public MatchingAlert match(@NotNull List<KLine> kLines, @Nullable KLine previousKLine, @NotNull MutableDecimal lowPriceBuffer, @NotNull MutableDecimal highPriceBuffer) {
        var match = findMatch(kLines, previousKLine, lowPriceBuffer, highPriceBuffer);
        return null == match ? new MatchingAlert(this, NOT_MATCHING, null) : match;
    }

    @Nullable
    public MatchingAlert findMatch(@NotNull List<KLine> kLines, @Nullable KLine previousKLine, @NotNull MutableDecimal lowPriceBuffer, @NotNull MutableDecimal highPriceBuffer) {
        requireNonNull(highPriceBuffer);
        lowPriceBuffer.set(toPrice, toPriceScale).subtractRounded(fromPrice, fromPriceScale);
        long priceDelta = lowPriceBuffer.mantissa();
        byte priceDeltaScale = lowPriceBuffer.exp();
        long duration = toDate - fromDate;
        for (int i = 0, count = kLines.size(); i < count; i++) {
            KLine kLine = kLines.get(i);
            if (!isListenableKLine(kLine) || !isNewerKLine(kLine, previousKLine)) {
                continue;
            }
            trendPriceAt(this, kLine.openTime(), priceDelta, priceDeltaScale, duration, lowPriceBuffer);
            trendPriceAt(this, kLine.closeTime(), priceDelta, priceDeltaScale, duration, highPriceBuffer);
            boolean descending = lowPriceBuffer.compareTo(highPriceBuffer) > 0;
            var low = descending ? highPriceBuffer : lowPriceBuffer;
            var high = descending ? lowPriceBuffer : highPriceBuffer;
            if (priceInRange(kLine, low, high, MARGIN_DISABLED, MARGIN_SCALE_DISABLED)) {
                return new MatchingAlert(this, MATCHED, kLine);
            }
            boolean inMargin = hasMargin() && priceInRange(kLine, low, high, margin, marginScale);
            if (crossesBetween(filterListenableKLine(previousKLine), kLine, priceDelta,
                    priceDeltaScale, duration, lowPriceBuffer, highPriceBuffer)) {
                return new MatchingAlert(this, MATCHED, kLine);
            }
            if (inMargin) {
                return new MatchingAlert(this, MARGIN, kLine);
            }
            previousKLine = kLine;
        }
        return null;
    }

    private boolean crossesBetween(@Nullable KLine previous, @NotNull KLine current, long priceDelta,
                                   byte priceDeltaScale, long duration, @NotNull MutableDecimal trendBuffer,
                                   @NotNull MutableDecimal marketBuffer) {
        if (null == previous || previous.closeTime() > current.openTime()) {
            return false;
        }
        trendPriceAt(this, previous.closeTime(), priceDelta, priceDeltaScale, duration, trendBuffer);
        int previousSide = previous.getClose(marketBuffer).compareTo(trendBuffer);
        trendPriceAt(this, current.openTime(), priceDelta, priceDeltaScale, duration, trendBuffer);
        int currentSide = current.getOpen(marketBuffer).compareTo(trendBuffer);
        return previousSide * currentSide < 0;
    }

    @NotNull
    public static MutableDecimal trendPriceAt(long dateTime, @NotNull Alert alert) {
        requireEpoch(dateTime);
        long duration = requireEpoch(alert.toDate) - requireEpoch(alert.fromDate);
        MutableDecimal priceBuffer = MutableDecimal.of(alert.toPrice, alert.toPriceScale);
        priceBuffer.subtractRounded(alert.fromPrice, alert.fromPriceScale);
        trendPriceAt(alert, dateTime, priceBuffer.mantissa(), priceBuffer.exp(), duration, priceBuffer);
        return priceBuffer;
    }

    private static void trendPriceAt(@NotNull Alert alert, long dateTime, long priceDelta, byte priceDeltaScale,
                                     long duration, @NotNull MutableDecimal priceBuffer) {
        if (dateTime == alert.fromDate) {
            priceBuffer.set(alert.fromPrice, alert.fromPriceScale);
        } else if (dateTime == alert.toDate) {
            priceBuffer.set(alert.toPrice, alert.toPriceScale);
        } else {
            long elapsed = dateTime - alert.fromDate;
            boolean startFromLastAnchor = elapsed > duration / 2;
            long offset = startFromLastAnchor ? dateTime - alert.toDate : elapsed;
            priceBuffer.set(priceDelta, priceDeltaScale).multiplyDivideRounded(offset, duration);
            if (startFromLastAnchor) {
                priceBuffer.addRounded(alert.toPrice, alert.toPriceScale);
            } else {
                priceBuffer.addRounded(alert.fromPrice, alert.fromPriceScale);
            }
            priceBuffer.max(ZERO);
        }
    }

    @Override
    @NotNull
    public EmbedBuilder asMessage(@NotNull MatchingStatus matchingStatus, @Nullable DatedPrice previousClose, long now) {
        String description = header(matchingStatus, previousClose, now) +
                "\n\n* id :\t" + id +
                footer(matchingStatus);
        return new EmbedBuilder().setDescription(description)
                .addField("from price", MutableDecimal.of(fromPrice, fromPriceScale).toString() + ' ' + getSymbol(getTicker2()), true)
                .addField("from date", formatDiscord(fromDate) + '\n' + formatDiscordRelative(fromDate), true)
                .addField("created", formatDiscordRelative(creationDate), true)
                .addField("to price", MutableDecimal.of(toPrice, toPriceScale).toString() + ' ' + getSymbol(getTicker2()), true)
                .addField("to date", formatDiscord(toDate) + '\n' + formatDiscordRelative(toDate), true)
                .addField("current trend price", formatPrice(trendPriceAt(now, this), getTicker2()), true);
    }
}
