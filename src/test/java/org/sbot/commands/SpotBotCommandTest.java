package org.sbot.commands;

import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.interactions.DiscordLocale;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.sbot.commands.context.CommandContext;
import org.sbot.entities.Message;
import org.sbot.entities.settings.ServerSettings;
import org.sbot.entities.settings.Settings;
import org.sbot.entities.settings.UserSettings;
import org.sbot.services.context.Context;
import org.sbot.services.context.Context.Parameters;
import org.sbot.services.context.Context.Services;
import org.sbot.services.discord.Discord;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;

import static net.dv8tion.jda.api.entities.MessageEmbed.DESCRIPTION_MAX_LENGTH;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;
import static org.sbot.commands.CommandAdapterTest.assertExceptionContains;
import static org.sbot.commands.SpotBotCommand.*;
import static org.sbot.commands.context.CommandContext.TOO_MANY_ARGUMENTS;
import static org.sbot.entities.settings.UserSettings.NO_USER;
import static org.sbot.utils.ArgumentValidator.SETTINGS_MAX_LENGTH;
import static org.sbot.utils.Dates.UTC;

class SpotBotCommandTest {

    @Test
    void onCommand() {
        MessageReceivedEvent messageReceivedEvent = mock(MessageReceivedEvent.class);
        when(messageReceivedEvent.getMessage()).thenReturn(mock());
        User user = mock();
        when(messageReceivedEvent.getAuthor()).thenReturn(user);
        ZonedDateTime now = ZonedDateTime.now().truncatedTo(ChronoUnit.MINUTES);
        Context context = mock(Context.class);
        when(context.clock()).thenReturn(Clock.fixed(now.toInstant(), UTC));
        Services services = mock();
        Discord discord = mock();
        when(services.discord()).thenReturn(discord);
        when(context.services()).thenReturn(services);
        Parameters parameters = mock();
        when(context.parameters()).thenReturn(parameters);
        when(parameters.checkPeriodMin()).thenReturn(15);
        var settings = new Settings(NO_USER, ServerSettings.PRIVATE_SERVER);

        var command = new SpotBotCommand();
        assertThrows(NullPointerException.class, () -> command.onCommand(null));

        var fc1 = spy(CommandContext.of(context, settings, messageReceivedEvent, SpotBotCommand.NAME + " badarg"));
        assertExceptionContains(IllegalArgumentException.class, "Invalid", () -> command.onCommand(fc1));

        var fc2 = spy(CommandContext.of(context, settings, messageReceivedEvent, SpotBotCommand.NAME + " " + CHOICE_DOC + " la"));
        assertExceptionContains(IllegalArgumentException.class, TOO_MANY_ARGUMENTS, () -> command.onCommand(fc2));

        // test doc
        var commandContext = spy(CommandContext.of(context, settings, messageReceivedEvent, SpotBotCommand.NAME + "  " + CHOICE_DOC));
        doNothing().when(commandContext).reply(anyList(), anyInt());
        when(discord.spotBotUserMention()).thenReturn("<@spotbot>");
        command.onCommand(commandContext);

        ArgumentCaptor<List<Message>> messagesReply = ArgumentCaptor.forClass(List.class);
        verify(commandContext).reply(messagesReply.capture(), anyInt());
        var messages = messagesReply.getValue();
        assertEquals(1, messages.size());
        assertEquals(1, messages.get(0).embeds().size());
        assertEquals(1, messages.get(0).files().size());
        var description = messages.getFirst().embeds().getFirst().build().getDescription();
        assertTrue(description.length() <= DESCRIPTION_MAX_LENGTH);
        assertTrue(description.contains("/spotbot selection:examples"));
        assertTrue(description.contains("closed candles from the selected exchange"));
        assertTrue(description.contains("/list selection:exchanges"));
        assertTrue(description.contains("check interval is 15 minutes"));
        assertTrue(description.contains("sent to that conversation"));
        assertTrue(description.contains("selection:locale value:fr"));
        assertTrue(description.contains("README.md"));

        // test doc max length
        var longTimezone = "America/Argentina/ComodRivadavia";
        var locale = "pt-BR";
        var longSettings = "0".repeat(SETTINGS_MAX_LENGTH);
        settings = new Settings(UserSettings.ofDiscordUser(123L, Locale.forLanguageTag(locale), ZoneId.of(longTimezone), now.toInstant().toEpochMilli()),
                ServerSettings.ofDiscordServer(123L, ZoneId.of(longTimezone), longSettings, longSettings, longSettings, now.toInstant().toEpochMilli()));

        Member member = mock();
        Guild guild = mock();
        when(member.getGuild()).thenReturn(guild);
        when(messageReceivedEvent.getMember()).thenReturn(member);
        commandContext = spy(CommandContext.of(context, settings, messageReceivedEvent, SpotBotCommand.NAME + "  " + CHOICE_DOC));
        doNothing().when(commandContext).reply(anyList(), anyInt());
        when(discord.spotBotUserMention()).thenReturn("<@spotbot>");
        command.onCommand(commandContext);

        messagesReply = ArgumentCaptor.forClass(List.class);
        verify(commandContext).reply(messagesReply.capture(), anyInt());
        messages = messagesReply.getValue();
        assertEquals(1, messages.size());
        assertEquals(1, messages.get(0).embeds().size());
        assertEquals(1, messages.get(0).files().size());
        description = messages.getFirst().embeds().getFirst().build().getDescription();
        assertTrue(description.length() <= DESCRIPTION_MAX_LENGTH);
        assertTrue(description.contains("/spotbot selection:examples"));
        assertTrue(description.contains(longTimezone));
        assertTrue(description.contains("#" + longSettings));
        assertTrue(description.contains("for server alerts"));

        commandContext = spy(CommandContext.of(context, settings, messageReceivedEvent, SpotBotCommand.NAME + " " + CHOICE_EXAMPLES));
        doNothing().when(commandContext).reply(anyList(), anyInt());
        command.onCommand(commandContext);
        verify(commandContext).reply(messagesReply.capture(), anyInt());

        var examples = messagesReply.getValue().getFirst().embeds().getFirst().build();
        assertEquals("SpotBot examples", examples.getTitle());
        assertTrue(examples.getDescription().length() <= DESCRIPTION_MAX_LENGTH);
        assertTrue(examples.getDescription().contains("/trend create"));
        assertTrue(examples.getDescription().contains("date:now+2"));
        assertTrue(command.options().getOptions().getFirst().getChoices().stream()
                .anyMatch(choice -> CHOICE_EXAMPLES.equals(choice.getAsString())));

        // test command
        commandContext = spy(CommandContext.of(context, settings, messageReceivedEvent, SpotBotCommand.NAME + "  " + CHOICE_COMMANDS));
        doNothing().when(commandContext).reply(anyList(), anyInt());
        command.onCommand(commandContext);
        verify(commandContext).reply(messagesReply.capture(), anyInt());
        messages = messagesReply.getValue();
        assertEquals(3, messages.size());
        for(var message : messages) {
            assertEquals(1, message.embeds().size());
            description = message.embeds().getFirst().build().getDescription();
            assertTrue(description.length() <= DESCRIPTION_MAX_LENGTH);
        }
    }

    @Test
    void usesTheConfiguredFrenchLocaleForHelpAndExamples() {
        MessageReceivedEvent event = mock();
        when(event.getMessage()).thenReturn(mock());
        when(event.getAuthor()).thenReturn(mock());
        var instant = Instant.parse("2026-06-01T12:00:00Z");
        var settings = new Settings(UserSettings.ofDiscordUser(42L, Locale.FRENCH, ZoneId.of("Europe/Paris"),
                instant.toEpochMilli()), ServerSettings.PRIVATE_SERVER);
        Context context = mock();
        Discord discord = mock();
        Services services = mock();
        when(context.services()).thenReturn(services);
        when(services.discord()).thenReturn(discord);
        when(discord.spotBotUserMention()).thenReturn("<@42>");
        when(context.clock()).thenReturn(Clock.fixed(instant, UTC));
        when(context.parameters()).thenReturn(Parameters.of(null, "discord.token", 15, 3));

        var command = new SpotBotCommand();
        var guide = frenchReply(command, context, settings, event, CHOICE_DOC).getFirst().embeds().getFirst().build();
        assertEquals("Aide de SpotBot", guide.getTitle());
        assertEquals("Plage de prix et ligne de tendance", guide.getFooter().getText());
        assertTrue(guide.getDescription().contains("Créer une alerte"));
        assertTrue(guide.getDescription().contains("bougies clôturées de la plateforme choisie"));
        assertTrue(guide.getDescription().contains("/list selection:exchanges"));
        assertTrue(guide.getDescription().contains("Europe/Paris"));
        assertTrue(guide.getDescription().contains("fuseau horaire facultatif"));
        assertTrue(guide.getDescription().contains("message privé"));
        assertTrue(guide.getDescription().contains("selection:locale value:en-GB"));
        assertTrue(guide.getDescription().contains("README.fr.md"));
        assertFalse(guide.getDescription().contains("{delivery}"));

        var examples = frenchReply(command, context, settings, event, CHOICE_EXAMPLES).getFirst().embeds().getFirst().build();
        assertEquals("Exemples SpotBot", examples.getTitle());
        assertTrue(examples.getDescription().contains("Programmer un rappel dans deux heures"));
        assertTrue(examples.getDescription().contains("/remainder pair:BTC/USDT message:Revoir le graphique date:now+2"));

        var reference = frenchReply(command, context, settings, event, CHOICE_COMMANDS);
        assertEquals("Référence des commandes SpotBot", reference.getFirst().embeds().getFirst().build().getTitle());
        var slash = command.options();
        assertNotNull(slash.getDescriptionLocalizations().get(DiscordLocale.FRENCH));
        var selection = slash.getOptions().getFirst();
        assertNotNull(selection.getDescriptionLocalizations().get(DiscordLocale.FRENCH));
        assertEquals(List.of(CHOICE_DOC, CHOICE_COMMANDS, CHOICE_EXAMPLES),
                selection.getChoices().stream().map(choice -> choice.getAsString()).toList());
    }

    private static List<Message> frenchReply(SpotBotCommand command, Context context, Settings settings,
                                             MessageReceivedEvent event, String selection) {
        var commandContext = spy(CommandContext.of(context, settings, event, NAME + " " + selection));
        doNothing().when(commandContext).reply(anyList(), anyInt());
        command.onCommand(commandContext);
        ArgumentCaptor<List<Message>> reply = ArgumentCaptor.forClass(List.class);
        verify(commandContext).reply(reply.capture(), anyInt());
        return reply.getValue();
    }

    @Test
    void arguments() {
        MessageReceivedEvent messageReceivedEvent = mock(MessageReceivedEvent.class);
        when(messageReceivedEvent.getMessage()).thenReturn(mock());
        when(messageReceivedEvent.getAuthor()).thenReturn(mock());
        Context context = mock(Context.class);
        var settings = new Settings(NO_USER, ServerSettings.PRIVATE_SERVER);

        CommandContext[] commandContext = new CommandContext[1];

        commandContext[0] = CommandContext.of(context, settings, messageReceivedEvent, SpotBotCommand.NAME + "  selection too");
        assertExceptionContains(IllegalArgumentException.class, TOO_MANY_ARGUMENTS,
                () -> SpotBotCommand.arguments(commandContext[0]));


        commandContext[0] = CommandContext.of(context, settings, messageReceivedEvent, SpotBotCommand.NAME + "  selection " );
        var arguments = SpotBotCommand.arguments(commandContext[0]);
        assertNotNull(arguments);
        assertEquals("selection", arguments.selection());

        commandContext[0] = CommandContext.of(context, settings, messageReceivedEvent, SpotBotCommand.NAME + "   " );
        arguments = SpotBotCommand.arguments(commandContext[0]);
        assertNotNull(arguments);
        assertEquals(CHOICE_DOC, arguments.selection());
    }
}