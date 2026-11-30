package org.sbot.entities.alerts;

import net.dv8tion.jda.api.EmbedBuilder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.sbot.entities.FieldParser;
import org.sbot.entities.chart.DatedPrice;
import org.sbot.services.matching.MatchingService.MatchingAlert;
import org.sbot.services.matching.MatchingService.MatchingAlert.MatchingStatus;

import java.util.Map;

import static org.sbot.exchanges.Exchange.VIRTUAL;
import static org.sbot.services.matching.MatchingService.MatchingAlert.MatchingStatus.MATCHED;
import static org.sbot.services.matching.MatchingService.MatchingAlert.MatchingStatus.NOT_MATCHING;
import static org.sbot.utils.ArgumentValidator.requireEpoch;
import static org.sbot.utils.ArgumentValidator.requirePositive;
import static org.sbot.utils.Dates.*;

public final class RemainderAlert extends Alert {

    public static final short REMAINDER_DEFAULT_REPEAT = 0;

    public RemainderAlert(long id, @NotNull ClientType clientType, long userId, long serverId,
                          long creationDate, long listeningDate,
                          @NotNull String pair, @NotNull String message,
                          long fromDate, long lastTrigger, short repeat, short snooze) {
        super(id, Type.remainder, clientType, userId, serverId, creationDate, listeningDate, VIRTUAL.shortName, pair, message,
                0L, (byte) 0, 0L, (byte) 0, requireEpoch(fromDate),NO_DATE,
                lastTrigger, MARGIN_DISABLED, MARGIN_SCALE_DISABLED, repeat, snooze);
    }

    public RemainderAlert(@NotNull Map<FieldParser, Object> fields) {
        super(fields);
    }

    @Override
    @NotNull
    protected RemainderAlert build(long id, @NotNull ClientType clientType, long userId, long serverId,
                                long creationDate, long listeningDate,
                                @NotNull String exchange, @NotNull String pair, @NotNull String message,
                                long fromPrice, byte fromPriceScale, long toPrice, byte toPriceScale,
                                long fromDate, long toDate,
                                long lastTrigger, long margin, byte marginScale, short repeat, short snooze) {
        if(!VIRTUAL.shortName.equals(exchange) || MARGIN_DISABLED != margin ||
                NO_DATE != toDate|| 0L != fromPrice || (byte) 0 != fromPriceScale ||
                0 != toPrice || (byte) 0 != toPriceScale) {
            throw new IllegalArgumentException("Can't update such value in a Remainder Alert");
        }
        return new RemainderAlert(id, clientType, userId, serverId, creationDate, listeningDate, pair, message, fromDate, lastTrigger, repeat, snooze);
    }

    @NotNull
    public MatchingAlert match(long now, int checkPeriodMin) {
        var match = findMatch(now, checkPeriodMin);
        return null == match ? new MatchingAlert(this, NOT_MATCHING, null) : match;
    }

    @Nullable
    public MatchingAlert findMatch(long now, int checkPeriodMin) {
        if(fromDate < plusMinutes(requireEpoch(now), (requirePositive(checkPeriodMin) / 2) + 1L)) { // alert accuracy is +- ALERTS_CHECK_PERIOD_MIN / 2
            return new MatchingAlert(this, MATCHED, null);
        }
        return null;
    }

    @Override
    @NotNull
    public EmbedBuilder asMessage(@NotNull MatchingStatus matchingStatus, @Nullable DatedPrice previousClose, long now) {
        requireEpoch(now);
        int nextRepeat = matchingStatus.notMatching() ? repeat : repeat - 1;
        String description = (matchingStatus.notMatching() ? type.titleName + " set by <@" + userId + "> on " + pair :
                "<@" + userId + ">\n\n**" + message + "**") +
                (matchingStatus.notMatching() && (NO_DATE == listeningDate || fromDate != listeningDate) ? withListeningTime(now) : "") +
                "\n\n* id :\t" + id +
                "\n* date :\t" + formatDiscord(fromDate) + '(' + formatDiscordRelative(fromDate) + ')' +
                "\n* created :\t" + formatDiscordRelative(creationDate) +
                "\n* repeat / snooze :\t" + (nextRepeat < 0 ? "disabled" : nextRepeat) + " / " + snooze + (snooze > 1 ? " hours" : " hour") +
                (matchingStatus.notMatching() && NO_DATE != lastTrigger ? "\n\nRaised " + formatDiscordRelative(lastTrigger) : "");
        return new EmbedBuilder().setDescription(description);
    }
}
