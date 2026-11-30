package org.sbot.commands;

import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import net.dv8tion.jda.api.utils.MarkdownUtil;
import org.jetbrains.annotations.NotNull;
import org.sbot.commands.context.CommandContext;
import org.sbot.commands.reader.SlashArgumentReader;
import org.sbot.entities.Message;
import org.sbot.services.dao.ServerSettingsDao;
import org.sbot.services.discord.Discord;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.Locale;
import java.util.Optional;

import static net.dv8tion.jda.api.interactions.commands.OptionType.STRING;
import static org.sbot.commands.SecurityAccess.isAdminMember;
import static org.sbot.commands.SetupCommand.Type.SETTINGS;
import static org.sbot.commands.SetupCommand.Type.VIEW;
import static org.sbot.utils.ArgumentValidator.SETTINGS_MAX_LENGTH;
import static org.sbot.utils.ArgumentValidator.requireSettingsMaxLength;

public final class SetupCommand extends CommandAdapter {


    public static final String NAME = "setup";
    static final String DESCRIPTION = "view or change the server timezone, channel and roles with a bot mention (admins only)";
    private static final int RESPONSE_TTL_SECONDS = 30;

    public static final String CHOICE_TIMEZONE = "timezone";
    public static final String CHOICE_CHANNEL = "channel";
    public static final String DISPLAY_CHANNEL = "bot channel";
    public static final String CHOICE_ROLE = "role";
    public static final String DISPLAY_ROLE = "member role";
    public static final String CHOICE_ADMIN_ROLE = "admin";
    public static final String DISPLAY_ADMIN_ROLE = "admin role";

    enum Type {
        VIEW, SETTINGS
    }

    private static final SlashCommandData options =
            Commands.slash(NAME, DESCRIPTION).addSubcommands(
                    new SubcommandData(VIEW.name().toLowerCase(Locale.ROOT), "check the current server settings"),
                    new SubcommandData(SETTINGS.name().toLowerCase(Locale.ROOT), "update a server settings ('" + CHOICE_TIMEZONE + "', '" + CHOICE_CHANNEL + "', '" + CHOICE_ROLE + "', '" + CHOICE_ADMIN_ROLE + "')").addOptions(
                            option(STRING, SELECTION_ARGUMENT, CHOICE_TIMEZONE + ", " + CHOICE_CHANNEL + ", " + CHOICE_ROLE + ", " + CHOICE_ADMIN_ROLE, true)
                                    .addChoice(CHOICE_TIMEZONE, CHOICE_TIMEZONE)
                                    .addChoice(DISPLAY_CHANNEL, CHOICE_CHANNEL)
                                    .addChoice(DISPLAY_ROLE, CHOICE_ROLE)
                                    .addChoice(DISPLAY_ADMIN_ROLE, CHOICE_ADMIN_ROLE),
                            option(STRING, VALUE_ARGUMENT, "a new value, accept name or mentions", true)
                                    .setRequiredLength(1, SETTINGS_MAX_LENGTH)));

    record Arguments(@NotNull Type type, String selection, String value) {}

    public SetupCommand() {
        super(NAME, DESCRIPTION, options, RESPONSE_TTL_SECONDS);
    }

    @Override
    public boolean isSlashCommand() {
        return false; // only a text command
    }

    @Override
    public void onCommand(@NotNull CommandContext context) {
        if (isPrivateChannel(context)) {
            context.reply(Message.of(embedBuilder(NAME, NOT_FOUND_COLOR, "Run the setup command in a server.")), responseTtlSeconds);
        } else if(!isAdminMember(context)) {
            context.reply(Message.of(embedBuilder(":clown:  " + context.userName, NOT_FOUND_COLOR, "You are not allowed to use this command")), responseTtlSeconds);
        } else {
            var arguments = arguments(context);
            LOGGER.debug("setup command - user {}, server {}, arguments {}", context.userId, context.serverId(), arguments);
            context.reply(setup(context, arguments), responseTtlSeconds);
        }
    }

    static Arguments arguments(@NotNull CommandContext context) {
        Type type = context.args instanceof SlashArgumentReader reader ?
                Type.valueOf(reader.getSubcommandName().toUpperCase(Locale.ROOT)) :
                context.args.getLastArgs("").map(v -> SETTINGS).orElse(VIEW);
        String selection = VIEW == type ? null : context.args.getMandatoryString(SELECTION_ARGUMENT).toLowerCase(Locale.ROOT);
        String value = VIEW == type ? null : requireSettingsMaxLength(context.args.getLastArgs(VALUE_ARGUMENT)
                .orElseThrow(() -> new IllegalArgumentException("Missing value for " + VALUE_ARGUMENT)));
        return new Arguments(type, selection, value);
    }

    private Message setup(@NotNull CommandContext context, @NotNull Arguments arguments) {
        return switch (arguments.type) {
            case VIEW -> view(context);
            case SETTINGS -> settings(context, arguments);
        };
    }

    private Message view(@NotNull CommandContext context) {
        var settings = context.transactional(txCtx -> txCtx.serverSettingsDao().getServerSettings(context.clientType, context.serverId())
                .orElseThrow(() -> new IllegalStateException("No server settings found for client type " + context.clientType + " and server " + context.serverId())));
        boolean spotBotChannelOK = false, spotBotRoleOK = false, spotBotAdminRoleOK = false;
        switch (context.clientType) {
            case DISCORD:
                var server = Optional.ofNullable(context.discordMember).map(Member::getGuild).orElse(null);
                spotBotChannelOK = Discord.spotBotChannel(server, settings.spotBotChannel()).isPresent();
                spotBotRoleOK = Discord.spotBotRole(server, settings.spotBotRole()).isPresent();
                spotBotAdminRoleOK = Discord.spotBotRole(server, settings.spotBotAdminRole()).isPresent();
        }
        var color = spotBotRoleOK && spotBotAdminRoleOK ? OK_COLOR : DENIED_COLOR;
        var embed = embedBuilder(NAME, spotBotChannelOK ? color : NOT_FOUND_COLOR, "Current server settings :");
        embed.addField(CHOICE_TIMEZONE, settings.timezone().getId(), true);
        embed.addBlankField(true);
        embed.addField(DISPLAY_CHANNEL, withMissingStatus(settings.spotBotChannel(), spotBotChannelOK), true);
        embed.addField(DISPLAY_ROLE, withMissingStatus(settings.spotBotRole(), spotBotRoleOK), true);
        embed.addBlankField(true);
        embed.addField(DISPLAY_ADMIN_ROLE, withMissingStatus(settings.spotBotAdminRole(), spotBotAdminRoleOK), true);
        return Message.of(embed);
    }

    private static String withMissingStatus(@NotNull String value, boolean isOk) {
        return isOk ? value : value + " (missing)";
    }

    private record NamedValue(@NotNull String name, @NotNull String value) {}

    private Message settings(@NotNull CommandContext context, @NotNull Arguments arguments) {
        var nameValue = context.transactional(txCtx -> switch (arguments.selection) {
            case CHOICE_TIMEZONE -> updateTimezone(context, txCtx.serverSettingsDao(), arguments);
            case CHOICE_CHANNEL -> updateSpotBotChannel(context, txCtx.serverSettingsDao(), arguments);
            case CHOICE_ROLE -> updateSpotBotRole(context, txCtx.serverSettingsDao(), arguments, false);
            case CHOICE_ADMIN_ROLE -> updateSpotBotRole(context, txCtx.serverSettingsDao(), arguments, true);
            default -> throw new IllegalArgumentException("Invalid " + SELECTION_ARGUMENT + " : " + arguments.selection);
        });
        return Message.of(embedBuilder(NAME, OK_COLOR, "settings " + MarkdownUtil.bold(nameValue.name) + " updated to " + MarkdownUtil.bold(nameValue.value)));
    }

    @NotNull
    private NamedValue updateTimezone(@NotNull CommandContext context, @NotNull ServerSettingsDao serverSettingsDao, @NotNull Arguments arguments) {
        ZoneId timezone;
        try {
            timezone = ZoneId.of(arguments.value, ZoneId.SHORT_IDS);
        } catch (DateTimeException e) {
            throw new IllegalArgumentException("Unknown timezone " + arguments.value, e);
        }
        serverSettingsDao.updateServerTimezone(context.clientType, context.serverId(), timezone);
        return new NamedValue(CHOICE_TIMEZONE, timezone.getId());
    }

    @NotNull
    private NamedValue updateSpotBotChannel(@NotNull CommandContext context, @NotNull ServerSettingsDao serverSettingsDao, @NotNull Arguments arguments) {
        var channel = Discord.spotBotChannel(getGuild(context).orElse(null), arguments.value)
                .orElseThrow(() -> new IllegalArgumentException("Text channel " + arguments.value + " does not exist"));
        String mention = channel.getAsMention();
        serverSettingsDao.updateServerSpotBotChannel(context.clientType, context.serverId(), mention);
        return new NamedValue(DISPLAY_CHANNEL, mention);
    }

    @NotNull
    private NamedValue updateSpotBotRole(@NotNull CommandContext context, @NotNull ServerSettingsDao serverSettingsDao, @NotNull Arguments arguments, boolean admin) {
        var role = Discord.spotBotRole(getGuild(context).orElse(null), arguments.value)
                .orElseThrow(() -> new IllegalArgumentException("Role " + arguments.value + " is missing or cannot be used"));
        String mention = role.getAsMention();
        if (admin) {
            serverSettingsDao.updateServerSpotBotAdminRole(context.clientType, context.serverId(), mention);
        } else {
            serverSettingsDao.updateServerSpotBotRole(context.clientType, context.serverId(), mention);
        }
        return new NamedValue(admin ? DISPLAY_ADMIN_ROLE : DISPLAY_ROLE, mention);
    }

    private static Optional<Guild> getGuild(@NotNull CommandContext context) {
        return Optional.ofNullable(context.discordMember).map(Member::getGuild);
    }
}
