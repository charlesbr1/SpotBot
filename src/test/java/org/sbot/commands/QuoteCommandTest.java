package org.sbot.commands;

import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.sbot.commands.context.CommandContext;
import org.sbot.entities.Message;
import org.sbot.entities.chart.KLineTest;
import org.sbot.entities.settings.ServerSettings;
import org.sbot.entities.settings.Settings;
import org.sbot.entities.settings.UserSettings;
import org.sbot.exchanges.Exchange;
import org.sbot.exchanges.binance.BinanceClient;
import org.sbot.services.context.Context;
import org.sbot.utils.Dates;

import java.time.Clock;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;
import static org.sbot.commands.CommandAdapter.EXCHANGE_ARGUMENT;
import static org.sbot.commands.CommandAdapter.PAIR_ARGUMENT;
import static org.sbot.commands.CommandAdapterTest.assertExceptionContains;
import static org.sbot.commands.context.CommandContext.TOO_MANY_ARGUMENTS;
import static org.sbot.utils.Dates.UTC;

class QuoteCommandTest {

    @Test
    void onCommand() throws NoSuchFieldException, IllegalAccessException {
        MessageReceivedEvent messageReceivedEvent = mock(MessageReceivedEvent.class);
        when(messageReceivedEvent.getMessage()).thenReturn(mock());
        User user = mock();
        when(messageReceivedEvent.getAuthor()).thenReturn(user);
        ZonedDateTime now = ZonedDateTime.now().truncatedTo(ChronoUnit.MINUTES);
        Context context = mock(Context.class);
        when(context.clock()).thenReturn(Clock.fixed(now.toInstant(), UTC));
        var settings = new Settings(UserSettings.NO_USER, ServerSettings.PRIVATE_SERVER);

        var command = new QuoteCommand();
        assertThrows(NullPointerException.class, () -> command.onCommand(null));

        var finalCommandContext = spy(CommandContext.of(context, settings, messageReceivedEvent, QuoteCommand.NAME + "  badExchange btc/usd"));
        assertExceptionContains(IllegalArgumentException.class, "badExchange", () -> command.onCommand(finalCommandContext));

        Exchange binance = mock();
        when(binance.getPair("BTC/USDT")).thenReturn("BTC/USDT");
        var commandContext = spy(CommandContext.of(context, settings, messageReceivedEvent, QuoteCommand.NAME + "  " + BinanceClient.NAME + " btc/usdt"));
        var field = commandContext.getClass().getField("args");
        var args = spy(commandContext.args);
        field.setAccessible(true);
        field.set(commandContext, args);
        doAnswer(a -> {
            args.getMandatoryString(EXCHANGE_ARGUMENT);
            return binance;
        }).when(args).getMandatoryExchange(EXCHANGE_ARGUMENT);
        long nowEpoch = now.toInstant().toEpochMilli();
        long candleClose = nowEpoch - 1_000;
        var candle = KLineTest.of(nowEpoch - Dates.ONE_MINUTE_MILLIS, candleClose, 123, 123, 123, 123);
        when(binance.kLinesSince("BTC/USDT", nowEpoch - Dates.ONE_MINUTE_MILLIS)).thenReturn(List.of(candle));
        doNothing().when(commandContext).reply(anyList(), anyInt());
        command.onCommand(commandContext);

        verify(binance).kLinesSince("BTC/USDT", nowEpoch - Dates.ONE_MINUTE_MILLIS);
        ArgumentCaptor<List<Message>> messagesReply = ArgumentCaptor.forClass(List.class);
        verify(commandContext).reply(messagesReply.capture(), anyInt());
        var messages = messagesReply.getValue();
        assertEquals(1, messages.size());
        assertEquals(1, messages.get(0).embeds().size());
        var message = messages.get(0).embeds().get(0);
        assertTrue(message.getDescriptionBuilder().toString().contains("BTC/USDT"));
        assertTrue(message.getDescriptionBuilder().toString().contains(Dates.formatDiscordRelative(candleClose)));
    }

    @Test
    void arguments() {
        MessageReceivedEvent messageReceivedEvent = mock(MessageReceivedEvent.class);
        when(messageReceivedEvent.getMessage()).thenReturn(mock());
        when(messageReceivedEvent.getAuthor()).thenReturn(mock());
        Context context = mock(Context.class);
        var settings = new Settings(UserSettings.NO_USER, ServerSettings.PRIVATE_SERVER);

        CommandContext[] commandContext = new CommandContext[1];

        commandContext[0] = CommandContext.of(context, settings, messageReceivedEvent, QuoteCommand.NAME);
        assertExceptionContains(IllegalArgumentException.class, EXCHANGE_ARGUMENT,
                () -> QuoteCommand.arguments(commandContext[0]));

        commandContext[0] = CommandContext.of(context, settings, messageReceivedEvent, QuoteCommand.NAME + "  a message fe fe fe");
        assertExceptionContains(IllegalArgumentException.class, EXCHANGE_ARGUMENT,
                () -> QuoteCommand.arguments(commandContext[0]));

        commandContext[0] = CommandContext.of(context, settings, messageReceivedEvent, QuoteCommand.NAME + "  " + BinanceClient.NAME);
        assertExceptionContains(IllegalArgumentException.class, PAIR_ARGUMENT,
                () -> QuoteCommand.arguments(commandContext[0]));


        commandContext[0] = CommandContext.of(context, settings, messageReceivedEvent, QuoteCommand.NAME + "  " + BinanceClient.NAME + " feefefefefefefe");
        assertExceptionContains(IllegalArgumentException.class, PAIR_ARGUMENT,
                () -> QuoteCommand.arguments(commandContext[0]));

        commandContext[0] = CommandContext.of(context, settings, messageReceivedEvent, QuoteCommand.NAME + "  " + BinanceClient.NAME + " btc/usdt too");
        assertExceptionContains(IllegalArgumentException.class, TOO_MANY_ARGUMENTS,
                () -> QuoteCommand.arguments(commandContext[0]));


        commandContext[0] = CommandContext.of(context, settings, messageReceivedEvent, QuoteCommand.NAME + "  " + BinanceClient.NAME + " btc/usdt   " );
        var arguments = QuoteCommand.arguments(commandContext[0]);
        assertNotNull(arguments);
        assertEquals("BTC/USDT", arguments.pair());
        assertEquals(Exchange.BINANCE, arguments.exchange());
    }
}