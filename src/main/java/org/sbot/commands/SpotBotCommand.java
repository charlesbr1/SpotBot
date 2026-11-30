package org.sbot.commands;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.channel.Channel;
import net.dv8tion.jda.api.interactions.commands.Command.Choice;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData;
import net.dv8tion.jda.api.utils.MarkdownUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.sbot.commands.context.CommandContext;
import org.sbot.entities.Message;
import org.sbot.entities.Message.File;
import org.sbot.services.discord.Discord;
import org.sbot.utils.Dates;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

import static java.util.Objects.requireNonNull;
import static java.util.stream.Collectors.joining;
import static net.dv8tion.jda.api.interactions.commands.OptionType.STRING;
import static org.sbot.commands.Commands.SPOTBOT_COMMANDS;
import static org.sbot.entities.alerts.Alert.DEFAULT_REPEAT;
import static org.sbot.entities.alerts.Alert.DEFAULT_SNOOZE_HOURS;
import static org.sbot.services.AlertsWatcher.DONE_ALERTS_DELAY_WEEKS;
import static org.sbot.services.discord.CommandListener.optionsDescription;
import static org.sbot.utils.PartitionSpliterator.split;

public final class SpotBotCommand extends CommandAdapter {

    static final String NAME = "spotbot";
    private static final String DESCRIPTION = "Show SpotBot help, the command reference, or examples";
    private static final int RESPONSE_TTL_SECONDS = 600;

    static final String CHOICE_DOC = "doc";
    static final String CHOICE_COMMANDS = "commands";
    static final String CHOICE_EXAMPLES = "examples";

    private static final SlashCommandData options =
            Commands.slash(NAME, DESCRIPTION).addOptions(
                    option(STRING, SELECTION_ARGUMENT, "Select doc, commands, or examples. Defaults to doc.", false)
                            .addChoices(List.of(new Choice(CHOICE_DOC, CHOICE_DOC),
                                    new Choice(CHOICE_COMMANDS, CHOICE_COMMANDS),
                                    new Choice(CHOICE_EXAMPLES, CHOICE_EXAMPLES))));

    record Arguments(String selection) {}

    private static final String DOC_FOOTER = "Price range and trend line";

    private static final String ALERTS_PICTURE_FILE = "range2.png";
    private static final String ALERTS_PICTURE_PATH = '/' + ALERTS_PICTURE_FILE;

    private static final String DOC_CONTENT = """
            **Create an alert**
            • `/range` watches an interval. Enter only a low price to watch a single level. Start and end dates are optional.
            • `/trend create` watches a line drawn through two dated prices. Use `/trend price` to calculate its value at a date.
            • `/remainder` sends a reminder at a future date. The pair is a label for your reminder.

            **Manage alerts**
            Use `/list` to find an alert ID. Use `/update alert` to edit it or `/delete id` to remove it.
            A margin sends an early warning in the pair's quote currency and clears after triggering.
            Price alerts default to {repeat} repeats and a snooze of {snooze} hours. You can re-enable a completed alert during its {done-delay-weeks} retention period.

            **Prices and dates**
            Use a dot or comma for decimals, such as `0.025` or `0,025`.
            Your time zone is `{timezone}`. Use `{date-format}` in slash commands and `{text-date-format}` in text commands.
            `now+1.5` means 90 minutes from now. Change preferences with `/update settings`.

            Price alerts use closed Binance candles. The configured reminder check interval is {check-period} minutes.

            {delivery}

            Use `/spotbot selection:examples` to try an example or `/spotbot selection:commands` to browse all options.
            For text commands, mention {spotBot} before the command name.
            """;

    private static final String EXAMPLES_CONTENT = """
            Select the slash command and fill the named fields shown below.

            **Check the latest BTC/USDT price**
            `/quote exchange:binance pair:BTC/USDT`

            **Watch BTC/USDT between 60000 and 62000**
            `/range exchange:binance pair:BTC/USDT message:Watch this range low:60000 high:62000`

            **Watch a line from yesterday to now**
            `/trend create exchange:binance pair:BTC/USDT message:Watch this trend from_price:60000 from_date:now-24 to_price:62000 to_date:now`

            **Set a reminder for two hours from now**
            `/remainder pair:BTC/USDT message:Review the chart date:now+2`

            **Find and edit an alert**
            `/list selection:BTC/USDT`
            `/update alert selection:margin alert_id:42 value:250`
            Replace `42` with the ID shown by `/list`. The margin in this example is 250 USDT.
            """;

    private static final byte[] alertsPicture;

    static {
        try(var file = requireNonNull(SpotBotCommand.class.getResourceAsStream(ALERTS_PICTURE_PATH), "Missing file " + ALERTS_PICTURE_PATH)) {
            alertsPicture = file.readAllBytes();
        } catch (IOException e) {
            throw new IllegalStateException("Unable to load help picture file");
        }
    }

    public SpotBotCommand() {
        super(NAME, DESCRIPTION, options, RESPONSE_TTL_SECONDS);
    }

    @Override
    public void onCommand(@NotNull CommandContext context) {
        var arguments = arguments(context);
        LOGGER.debug("{} command - user {}, server {}, arguments {}", NAME, context.userId, context.serverId(), arguments);
        context.reply(spotBot(arguments.selection, context), responseTtlSeconds);
    }

    static Arguments arguments(@NotNull CommandContext context) {
        var arguments = new Arguments(context.args.getString(SELECTION_ARGUMENT).orElse(CHOICE_DOC));
        context.noMoreArgs();
        return arguments;
    }

    private List<Message> spotBot(@NotNull String selection, @NotNull CommandContext context) {
        return switch (selection) {
            case CHOICE_DOC -> List.of(doc(context));
            case CHOICE_COMMANDS -> commands();
            case CHOICE_EXAMPLES -> List.of(Message.of(embedBuilder("SpotBot examples", OK_COLOR, EXAMPLES_CONTENT)));
            default -> throw new IllegalArgumentException("Invalid argument : " + selection);
        };
    }
    private static Message doc(@NotNull CommandContext context) {
        Guild server = switch (context.clientType) {
            case DISCORD -> Optional.ofNullable(context.discordMember).map(Member::getGuild).orElse(null);
        };
        String selfMention = switch (context.clientType) {
            case DISCORD -> context.discord().spotBotUserMention();
        };
        EmbedBuilder builder = embedBuilder("SpotBot help", OK_COLOR, formattedContent(context, server, selfMention));
        builder.setImage("attachment://" + ALERTS_PICTURE_FILE);
        builder.setFooter(DOC_FOOTER);
        return Message.of(builder, File.of(ALERTS_PICTURE_FILE, alertsPicture));
    }

    private static String formattedContent(@NotNull CommandContext context, @Nullable Guild server, @NotNull String selfMention) {
        String dateFormat = Dates.LocalePatterns.getOrDefault(context.locale, Dates.DATE_TIME_FORMAT);
        return DOC_CONTENT.replace("{check-period}", Integer.toString(context.parameters().checkPeriodMin()))
                .replace("{date-format}", dateFormat)
                .replace("{text-date-format}", dateFormat.replace(" " + Dates.TIME_FORMAT, "-" + Dates.TIME_FORMAT)
                        .replace(" (optional timezone)", "-(optional timezone)"))
                .replace("{timezone}", context.timezone.getId())
                .replace("{repeat}", Short.toString(DEFAULT_REPEAT))
                .replace("{snooze}", Short.toString(DEFAULT_SNOOZE_HOURS))
                .replace("{done-delay-weeks}", DONE_ALERTS_DELAY_WEEKS + (DONE_ALERTS_DELAY_WEEKS > 1 ? " weeks" : " week"))
                .replace("{delivery}", delivery(context, server))
                .replace("{spotBot}", selfMention);
    }

    private static String delivery(CommandContext context, @Nullable Guild server) {
        if (server == null) {
            return "Alerts created in a direct message are sent to that conversation.";
        }
        String channelSetting = context.serverSettings.spotBotChannel();
        String roleSetting = context.serverSettings.spotBotRole();
        String adminRoleSetting = context.serverSettings.spotBotAdminRole();
        String channel = Discord.spotBotChannel(server, channelSetting)
                .map(Channel::getAsMention).orElse(MarkdownUtil.bold('#' + channelSetting));
        String role = Discord.spotBotRole(server, roleSetting)
                .map(Role::getAsMention).orElse(MarkdownUtil.bold('@' + roleSetting));
        String adminRole = Discord.spotBotRole(server, adminRoleSetting)
                .map(Role::getAsMention).orElse(MarkdownUtil.bold('@' + adminRoleSetting));
        return "Use " + channel + " for server alerts. Join " + role + " to get notified. "
                + "Server administrators and " + adminRole + " can manage member alerts.";
    }

    private static List<Message> commands() {
        record Command(String name, String description, SlashCommandData options) {}
        var commands = SPOTBOT_COMMANDS.stream()
                .map(command -> new Command(command.name(), command.description() ,command.options()));

        // split the list because it exceeds max discord message length
        return split(5, commands)
                .map(cmdList -> Message.of(embedBuilder(null, OK_COLOR, cmdList.stream()
                        .map(cmd -> ' ' + MarkdownUtil.bold(cmd.name) + "\n\n" + MarkdownUtil.quote(cmd.description +
                                Optional.ofNullable(optionsDescription(cmd.options, true)).map("\n"::concat).orElse("")))
                        .collect(joining("\n\n\n"))))).toList();
    }
}
