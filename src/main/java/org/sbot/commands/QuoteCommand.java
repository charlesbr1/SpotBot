package org.sbot.commands;

import net.dv8tion.jda.api.interactions.commands.Command;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData;
import org.jetbrains.annotations.NotNull;
import org.sbot.commands.context.CommandContext;
import org.sbot.entities.Message;
import org.sbot.entities.chart.KLine;
import org.sbot.exchanges.Exchange;
import org.sbot.utils.Dates;
import org.sbot.utils.MutableDecimal;

import java.time.Clock;
import java.util.List;

import static net.dv8tion.jda.api.interactions.commands.OptionType.STRING;
import static org.sbot.exchanges.Exchange.EXCHANGES;
import static org.sbot.utils.ArgumentValidator.PAIR_MAX_LENGTH;
import static org.sbot.utils.ArgumentValidator.PAIR_MIN_LENGTH;
import static org.sbot.utils.Tickers.formatPrice;

public final class QuoteCommand extends CommandAdapter {

    static final String NAME = "quote";
    static final String DESCRIPTION = "get the last quotation of a pair on the given exchange (1 minute time frame)";
    private static final int RESPONSE_TTL_SECONDS = 300;

    private static final SlashCommandData options =
        Commands.slash(NAME, DESCRIPTION).addOptions(
                option(STRING, EXCHANGE_ARGUMENT, "the exchange, like binance", true)
                        .addChoices(EXCHANGES.stream().map(e -> new Command.Choice(e, e)).toList()),
                option(STRING, PAIR_ARGUMENT, "the pair, like EUR/USDT", true)
                        .setMinLength(PAIR_MIN_LENGTH).setMaxLength(PAIR_MAX_LENGTH));

    record Arguments(Exchange exchange, String pair) {}


    public QuoteCommand() {
        super(NAME, DESCRIPTION, options, RESPONSE_TTL_SECONDS);
    }

    @Override
    public void onCommand(@NotNull CommandContext context) {
        var arguments = arguments(context);
        LOGGER.debug("{} command - user {}, server {}, arguments {}", NAME, context.userId, context.serverId(), arguments);
        context.reply(quote(context.clock(), arguments.exchange, arguments.pair), responseTtlSeconds);
    }

    static Arguments arguments(@NotNull CommandContext context) {
        Exchange exchange = context.args.getMandatoryExchange(EXCHANGE_ARGUMENT);
        String pair = context.args.getMandatoryPair(exchange, PAIR_ARGUMENT);
        context.noMoreArgs();
        return new Arguments(exchange, pair);
    }

    private Message quote(@NotNull Clock clock, @NotNull Exchange exchange, @NotNull String pair) {
        var now = Dates.nowEpoch(clock);
        return Message.of(embedBuilder(" ", OK_COLOR, parseKLine(now, pair, exchange.kLinesSince(pair, now - Dates.ONE_MINUTE_MILLIS))));
    }

    @NotNull
    private static String parseKLine(long now, @NotNull String pair, @NotNull List<KLine> kLines) {
        if (kLines.isEmpty()) {
            return "No market data found for pair " + pair;
        }
        String ticker2 = pair.substring(pair.indexOf('/') + 1);
        KLine latest = kLines.getLast();
        return "**[" + pair + "]**\n\n> " + formatPrice(latest.getClose(MutableDecimal.empty()), ticker2) +
                "\n\n" + Dates.formatDiscordRelative(Math.min(now, latest.closeTime()));
    }
}
