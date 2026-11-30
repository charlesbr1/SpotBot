package org.sbot.commands;

import net.dv8tion.jda.api.interactions.commands.Command.Choice;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData;
import org.jetbrains.annotations.NotNull;
import org.sbot.commands.context.CommandContext;
import org.sbot.entities.Message;
import org.sbot.entities.alerts.RangeAlert;
import org.sbot.exchanges.Exchange;
import org.sbot.utils.ArgumentValidator;
import org.sbot.utils.Dates;
import org.sbot.utils.MutableDecimal;

import java.util.List;
import java.util.Optional;

import static net.dv8tion.jda.api.interactions.commands.OptionType.STRING;
import static org.sbot.entities.alerts.Alert.*;
import static org.sbot.exchanges.Exchange.EXCHANGES;
import static org.sbot.utils.ArgumentValidator.*;
import static org.sbot.utils.Dates.NOW_ARGUMENT;
import static org.sbot.utils.Dates.plusHours;

public final class RangeCommand extends CommandAdapter {

    static final String NAME = "range";
    static final String DESCRIPTION = "create a new range alert on a pair, defined by two prices and two optional dates";
    private static final int RESPONSE_TTL_SECONDS = 180;

    static final List<OptionData> optionList = List.of(
            option(STRING, EXCHANGE_ARGUMENT, "the exchange, like binance", true)
                    .addChoices(EXCHANGES.stream().map(e -> new Choice(e, e)).toList()),
            option(STRING, PAIR_ARGUMENT, "the pair, like EUR/USDT", true)
                    .setMinLength(PAIR_MIN_LENGTH).setMaxLength(PAIR_MAX_LENGTH),
            option(STRING, MESSAGE_ARGUMENT, "a message to show when the alert is raised : add a link to your AT ! (" + MESSAGE_MAX_LENGTH + " chars max)", true)
                    .setMaxLength(MESSAGE_MAX_LENGTH),
            option(STRING, LOW_ARGUMENT, "the low range price, using a decimal point or comma", true),
            option(STRING, HIGH_ARGUMENT, "the high range price, using a decimal point or comma", false),
            option(STRING, FROM_DATE_ARGUMENT, "a date to start the box, expected format : '" + Dates.DATE_TIME_FORMAT.toLowerCase() + "' or 'now+h'", false)
                    .setMinLength(NOW_ARGUMENT.length()),
            option(STRING, TO_DATE_ARGUMENT, "a future date to end the box, expected format : '" + Dates.DATE_TIME_FORMAT.toLowerCase() + "' or 'now+h'", false)
                    .setMinLength(NOW_ARGUMENT.length() + 2));

    record Arguments(Exchange exchange, String pair, String message, MutableDecimal low, MutableDecimal high, Long fromDate, Long toDate) {}

    private static final SlashCommandData options =
            Commands.slash(NAME, DESCRIPTION).addOptions(optionList);

    public RangeCommand() {
        super(NAME, DESCRIPTION, options, RESPONSE_TTL_SECONDS);
    }

    @Override
    public void onCommand(@NotNull CommandContext context) {
        var now = Dates.nowEpoch(context.clock());
        var arguments = arguments(context, now);
        LOGGER.debug("{} command - user {}, server {}, arguments {}", NAME, context.userId, context.serverId(), arguments);
        context.reply(range(context, now, arguments), responseTtlSeconds);
    }

    static Arguments arguments(@NotNull CommandContext context, long now) {
        Exchange exchange = context.args.getMandatoryExchange(EXCHANGE_ARGUMENT);
        String pair = context.args.getMandatoryPair(exchange, PAIR_ARGUMENT);
        var reversed = context.args.reversed();
        Long toDate = reversed.getDateTime(context.locale, context.timezone, context.clock(), TO_DATE_ARGUMENT).orElse(null);
        Long fromDate = !context.isStringReader() || null != toDate ? reversed.getDateTime(context.locale, context.timezone, context.clock(), FROM_DATE_ARGUMENT).orElse(null) : null;
        MutableDecimal high = reversed.getDecimal(HIGH_ARGUMENT).map(ArgumentValidator::requirePrice).orElse(null);
        MutableDecimal low = reversed.getDecimal(LOW_ARGUMENT).map(ArgumentValidator::requirePrice).orElse(null);
        String message = requireAlertMessageMaxLength(reversed.getLastArgs(MESSAGE_ARGUMENT)
                .orElseThrow(() -> new IllegalArgumentException("Please add a message to your alert !")));

        if (context.isStringReader()) { // optional arguments are rode backward, this need to ensure correct arguments mapping
            if(null != toDate && null == fromDate) { // both dates are optional, but fromDate is first
                fromDate = toDate;
                toDate = null;
            }
            if(null == low) { // toPrice mandatory, fromPrice optional
                low = high;
            }
        } else if(null == high) {
            high = low;
        }
        if(null == low) {
            throw new IllegalArgumentException("Missing low price");
        }
        if(null != fromDate) {
            requireInFuture(now, fromDate);
        }
        if(null != toDate) {
            requireInFuture(plusHours(now, 1L), toDate);
        }
        return new Arguments(exchange, pair, message, low, high, fromDate, toDate);
    }

    private Message range(@NotNull CommandContext context, long now,
                          @NotNull Arguments arguments) {

        long fromDate = Optional.ofNullable(arguments.fromDate).orElse(NO_DATE);
        long toDate = Optional.ofNullable(arguments.toDate).orElse(NO_DATE);
        MutableDecimal low = arguments.low;
        MutableDecimal high = arguments.high;

        if(low.compareTo(high) > 0) { // ensure correct order of prices
            low = high;
            high = arguments.low;
        }
        if(NO_DATE != fromDate && NO_DATE != toDate && fromDate > toDate) { // same for dates
            fromDate = toDate;
            toDate = arguments.fromDate;
        }
        RangeAlert rangeAlert = new RangeAlert(NEW_ALERT_ID, context.clientType, context.userId,
                context.serverId(), now, // creation date
                NO_DATE != fromDate && fromDate > now ? fromDate : now, // listening date
                arguments.exchange.shortName, arguments.pair, arguments.message,
                low.mantissa(), low.exp(), high.mantissa(), high.exp(),
                fromDate, toDate,
                NO_DATE, MARGIN_DISABLED, MARGIN_SCALE_DISABLED, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS);
        return saveAlert(context, rangeAlert).map(alert -> {
                    subscribePrices(context, now, alert);
                    return createdAlertMessage(context, now, alert);
                }).orElse(userSetupNeeded(context.name, "Unable to create a new alert :"));
    }
}
