package org.sbot.commands;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.channel.Channel;
import net.dv8tion.jda.api.interactions.DiscordLocale;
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
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import static java.nio.charset.StandardCharsets.UTF_8;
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
            Commands.slash(NAME, DESCRIPTION)
                    .setDescriptionLocalization(DiscordLocale.FRENCH, "Affiche le guide, les commandes ou les exemples de SpotBot")
                    .addOptions(option(STRING, SELECTION_ARGUMENT, "Select doc, commands, or examples. Defaults to doc.", false)
                            .setDescriptionLocalization(DiscordLocale.FRENCH, "Choisissez doc, commands ou examples. Par défaut, doc.")
                            .addChoices(List.of(new Choice(CHOICE_DOC, CHOICE_DOC),
                                    new Choice(CHOICE_COMMANDS, CHOICE_COMMANDS),
                                    new Choice(CHOICE_EXAMPLES, CHOICE_EXAMPLES))));

    record Arguments(String selection) {}

    private static final String ALERTS_PICTURE_FILE = "range2.png";
    private static final byte[] alertsPicture = readResource('/' + ALERTS_PICTURE_FILE);

    private enum HelpLanguage {
        ENGLISH("en", "SpotBot help", "SpotBot examples", "Price range and trend line",
                "optional timezone", "week", "weeks",
                "Alerts created in a direct message are sent to that conversation.",
                "Use %s for server alerts. Join %s to get notified. Server administrators and %s can manage member alerts."),
        FRENCH("fr", "Aide de SpotBot", "Exemples SpotBot", "Plage de prix et ligne de tendance",
                "fuseau horaire facultatif", "semaine", "semaines",
                "Les alertes créées en message privé sont envoyées dans cette conversation.",
                "Utilisez le salon %s pour les alertes du serveur. Rejoignez le rôle %s pour recevoir les notifications. "
                        + "Les administrateurs et le rôle %s peuvent gérer les alertes des membres.");

        final String guide;
        final String examples;
        final String guideTitle;
        final String examplesTitle;
        final String imageCaption;
        final String optionalTimezone;
        final String week;
        final String weeks;
        final String directDelivery;
        final String serverDelivery;

        HelpLanguage(String language, String guideTitle, String examplesTitle, String imageCaption,
                     String optionalTimezone, String week, String weeks, String directDelivery, String serverDelivery) {
            this.guide = new String(readResource("/help/" + language + "/guide.md"), UTF_8);
            this.examples = new String(readResource("/help/" + language + "/examples.md"), UTF_8);
            this.guideTitle = guideTitle;
            this.examplesTitle = examplesTitle;
            this.imageCaption = imageCaption;
            this.optionalTimezone = optionalTimezone;
            this.week = week;
            this.weeks = weeks;
            this.directDelivery = directDelivery;
            this.serverDelivery = serverDelivery;
        }

        static HelpLanguage forLocale(Locale locale) {
            return Locale.FRENCH.getLanguage().equals(locale.getLanguage()) ? FRENCH : ENGLISH;
        }
    }

    private static byte[] readResource(String path) {
        try (var resource = requireNonNull(SpotBotCommand.class.getResourceAsStream(path), "Missing resource " + path)) {
            return resource.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("Unable to read resource " + path, e);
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
        var language = HelpLanguage.forLocale(context.locale);
        return switch (selection) {
            case CHOICE_DOC -> List.of(doc(context, language));
            case CHOICE_COMMANDS -> language == HelpLanguage.FRENCH ? SpotBotFrenchCommands.reference() : commands();
            case CHOICE_EXAMPLES -> List.of(Message.of(embedBuilder(language.examplesTitle, OK_COLOR, language.examples)));
            default -> throw new IllegalArgumentException("Invalid argument : " + selection);
        };
    }
    private static Message doc(@NotNull CommandContext context, HelpLanguage language) {
        Guild server = switch (context.clientType) {
            case DISCORD -> Optional.ofNullable(context.discordMember).map(Member::getGuild).orElse(null);
        };
        String selfMention = switch (context.clientType) {
            case DISCORD -> context.discord().spotBotUserMention();
        };
        EmbedBuilder builder = embedBuilder(language.guideTitle, OK_COLOR, formattedContent(context, server, selfMention, language));
        builder.setImage("attachment://" + ALERTS_PICTURE_FILE);
        builder.setFooter(language.imageCaption);
        return Message.of(builder, File.of(ALERTS_PICTURE_FILE, alertsPicture));
    }

    private static String formattedContent(CommandContext context, @Nullable Guild server, String selfMention,
                                           HelpLanguage language) {
        String dateFormat = Dates.LocalePatterns.getOrDefault(context.locale, Dates.DATE_TIME_FORMAT);
        String textDateFormat = dateFormat.replace(" " + Dates.TIME_FORMAT, "-" + Dates.TIME_FORMAT)
                .replace(" (optional timezone)", "-(optional timezone)");
        String retention = DONE_ALERTS_DELAY_WEEKS + " " + (DONE_ALERTS_DELAY_WEEKS == 1 ? language.week : language.weeks);
        return language.guide.replace("{check-period}", Integer.toString(context.parameters().checkPeriodMin()))
                .replace("{date-format}", dateFormat.replace("optional timezone", language.optionalTimezone))
                .replace("{text-date-format}", textDateFormat.replace("optional timezone", language.optionalTimezone))
                .replace("{timezone}", context.timezone.getId())
                .replace("{repeat}", Short.toString(DEFAULT_REPEAT))
                .replace("{snooze}", Short.toString(DEFAULT_SNOOZE_HOURS))
                .replace("{done-delay-weeks}", retention)
                .replace("{delivery}", delivery(context, server, language))
                .replace("{spotBot}", selfMention);
    }

    private static String delivery(CommandContext context, @Nullable Guild server, HelpLanguage language) {
        if (server == null) {
            return language.directDelivery;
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
        return language.serverDelivery.formatted(channel, role, adminRole);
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
