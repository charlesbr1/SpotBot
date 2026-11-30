package org.sbot.commands;

import net.dv8tion.jda.api.interactions.commands.Command.Choice;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import net.dv8tion.jda.api.utils.MarkdownUtil;
import org.jetbrains.annotations.NotNull;
import org.sbot.commands.context.CommandContext;
import org.sbot.entities.Message;
import org.sbot.entities.alerts.TrendAlert;
import org.sbot.exchanges.Exchange;
import org.sbot.utils.ArgumentValidator;
import org.sbot.utils.Dates;
import org.sbot.utils.MutableDecimal;

import java.util.List;

import static net.dv8tion.jda.api.interactions.commands.OptionType.*;
import static org.sbot.entities.alerts.Alert.*;
import static org.sbot.entities.alerts.Alert.Type.trend;
import static org.sbot.entities.alerts.TrendAlert.trendPriceAt;
import static org.sbot.exchanges.Exchange.EXCHANGES;
import static org.sbot.utils.ArgumentValidator.*;
import static org.sbot.utils.Dates.NOW_ARGUMENT;
import static org.sbot.utils.Dates.formatDiscord;
import static org.sbot.utils.Tickers.formatPrice;
import static org.sbot.utils.Tickers.getSymbol;

public final class TrendCommand extends CommandAdapter {

    static final String NAME = "trend";
    static final String DESCRIPTION = "create or check a trend alert on a pair, a trend is defined by two prices and two dates";
    private static final int RESPONSE_TTL_SECONDS = 180;

    static final List<OptionData> optionList = List.of(
            option(STRING, EXCHANGE_ARGUMENT, "the exchange, like binance", true)
                    .addChoices(EXCHANGES.stream().map(e -> new Choice(e, e)).toList()),
            option(STRING, PAIR_ARGUMENT, "the pair, like EUR/USDT", true)
                    .setMinLength(PAIR_MIN_LENGTH).setMaxLength(PAIR_MAX_LENGTH),
            option(STRING, MESSAGE_ARGUMENT, "a message to show when the alert is raised : add a link to your AT ! (" + MESSAGE_MAX_LENGTH + " chars max)", true)
                    .setMaxLength(MESSAGE_MAX_LENGTH),
            option(STRING, FROM_PRICE_ARGUMENT, "the 1st price, using a decimal point or comma", true),
            option(STRING, FROM_DATE_ARGUMENT, "date of 1st price, expected format : '" + Dates.DATE_TIME_FORMAT.toLowerCase() + "' or 'now[+-]h'", true)
                    .setMinLength(NOW_ARGUMENT.length()),
            option(STRING, TO_PRICE_ARGUMENT, "the 2nd price, using a decimal point or comma", true),
            option(STRING, TO_DATE_ARGUMENT, "date of 2nd price, expected format : '" + Dates.DATE_TIME_FORMAT.toLowerCase() + "' or 'now[+-]h'", true)
                    .setMinLength(NOW_ARGUMENT.length()));

    private static final SlashCommandData options =
            Commands.slash(NAME, DESCRIPTION).addSubcommands(
                    new SubcommandData("price", "get the trend price at a provided date").addOptions(
                            option(INTEGER, ALERT_ID_ARGUMENT, "id of one trend alert", true)
                                    .setMinValue(0),
                            option(STRING, DATE_ARGUMENT, "a date from where to compute the trend price", true)
                                    .setMinLength(NOW_ARGUMENT.length())),
                    new SubcommandData("create", "create a new trend alert").addOptions(optionList));

    record Arguments(Long alertId, Exchange exchange, String pair, String message, MutableDecimal fromPrice, MutableDecimal toPrice, long fromDate, long toDate) {}


    public TrendCommand() {
        super(NAME, DESCRIPTION, options, RESPONSE_TTL_SECONDS);
    }

    @Override
    public void onCommand(@NotNull CommandContext context) {
        var arguments = arguments(context);
        LOGGER.debug("{} command - user {}, server {}, arguments {}", NAME, context.userId, context.serverId(), arguments);
        if(null != arguments.alertId) {
            context.noMoreArgs().reply(trendPrice(context, arguments.fromDate, arguments.alertId), responseTtlSeconds);
            return;
        }
        context.reply(trend(context, arguments), responseTtlSeconds);
    }

    static Arguments arguments(@NotNull CommandContext context) {
        var alertId = context.args.getLong(ALERT_ID_ARGUMENT).map(ArgumentValidator::requirePositive);
        if(alertId.isPresent()) {
            var date = context.args.getMandatoryDateTime(context.locale, context.timezone, context.clock(), DATE_ARGUMENT);
            context.noMoreArgs();
            return new Arguments(alertId.get(), null, null, null, null, null, date, NO_DATE);
        }
        Exchange exchange = context.args.getMandatoryExchange(EXCHANGE_ARGUMENT);
        String pair = context.args.getMandatoryPair(exchange, PAIR_ARGUMENT);
        var reversed = context.args.reversed();
        long toDate = reversed.getMandatoryDateTime(context.locale, context.timezone, context.clock(), TO_DATE_ARGUMENT);
        MutableDecimal toPrice = requirePrice(reversed.getMandatoryDecimal(TO_PRICE_ARGUMENT));
        long fromDate = reversed.getMandatoryDateTime(context.locale, context.timezone, context.clock(), FROM_DATE_ARGUMENT);
        MutableDecimal fromPrice = requirePrice(reversed.getMandatoryDecimal(FROM_PRICE_ARGUMENT));
        String message = requireAlertMessageMaxLength(reversed.getLastArgs(MESSAGE_ARGUMENT)
                .orElseThrow(() -> new IllegalArgumentException("Please add a message to your alert !")));
        return new Arguments(null, exchange, pair, message, fromPrice, toPrice, fromDate, toDate);
    }

    private Message trend(@NotNull CommandContext context, @NotNull Arguments arguments) {
        long fromDate = arguments.fromDate;
        long toDate = arguments.toDate;
        MutableDecimal fromPrice = arguments.fromPrice;
        MutableDecimal toPrice = arguments.toPrice;
        if(fromDate > toDate) { // ensure correct order of prices
            fromDate = toDate;
            toDate = arguments.fromDate;
            fromPrice = toPrice;
            toPrice = arguments.fromPrice;
        }
        var now = Dates.nowEpoch(context.clock());
        TrendAlert trendAlert = new TrendAlert(NEW_ALERT_ID, context.clientType, context.userId,
                context.serverId(), now, // creation date
                now, // listening date
                arguments.exchange.shortName, arguments.pair, arguments.message,
                fromPrice.mantissa(), fromPrice.exp(), toPrice.mantissa(), toPrice.exp(),
                fromDate, toDate,
                NO_DATE, MARGIN_DISABLED, MARGIN_SCALE_DISABLED, DEFAULT_REPEAT, DEFAULT_SNOOZE_HOURS);

        return saveAlert(context, trendAlert).map(alert -> {
                    subscribePrices(context, now, alert);
                    return createdAlertMessage(context, now, alert);
                }).orElse(userSetupNeeded(context.name, "Unable to create a new alert :"));
    }

    private Message trendPrice(@NotNull CommandContext context, long date, long alertId) {
        return securedAlertAccess(alertId, context, (alert, alertsDao) -> {
            if(trend == alert.type) {
                return Message.of(embedBuilder("[" + alert.pair + "] at " + Dates.formatDiscord(date) + " :\n" + MarkdownUtil.quote(MarkdownUtil.bold(
                        formatPrice(trendPriceAt(date, alert), alert.getTicker2()))))
                        .addField(DISPLAY_FROM_PRICE, MutableDecimal.of(alert.fromPrice, alert.fromPriceScale).toString() + ' ' + getSymbol(alert.getTicker2()), true)
                        .addField(DISPLAY_FROM_DATE, formatDiscord(alert.fromDate), true)
                        .addBlankField(true)
                        .addField(DISPLAY_TO_PRICE, MutableDecimal.of(alert.toPrice, alert.toPriceScale).toString() + ' ' + getSymbol(alert.getTicker2()), true)
                        .addField(DISPLAY_TO_DATE, formatDiscord(alert.toDate), true)
                        .addBlankField(true)
                        .addField(DISPLAY_CURRENT_TREND_PRICE, formatPrice(trendPriceAt(Dates.nowEpoch(context.clock()), alert), alert.getTicker2()), true));
            }
            throw new IllegalArgumentException("Alert " + alertId + " is not a trend alert");
        });
    }
}
