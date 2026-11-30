package org.sbot.commands.reader;

import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.sbot.utils.MutableDecimalParser;

import java.time.Clock;
import java.util.Locale;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.sbot.utils.Dates.UTC;

class SlashArgumentReaderTest {
    @Test
    void distinguishesMissingOptionsFromMalformedValues() {
        SlashCommandInteractionEvent event = mock();
        var reader = new SlashArgumentReader(event);

        assertTrue(reader.getDecimal("high").isEmpty());
        assertTrue(reader.getDateTime(Locale.UK, UTC, Clock.systemUTC(), "to_date").isEmpty());

        when(event.getOption(eq("high"), ArgumentMatchers.<Function<OptionMapping, String>>any()))
                .thenReturn("1234567890,12345678").thenReturn("123,4,5");
        assertEquals(MutableDecimalParser.parse("1234567890.12345678"), reader.getDecimal("high").orElseThrow());
        assertThrows(IllegalArgumentException.class, () -> reader.getDecimal("high"));

        when(event.getOption(eq("to_date"), ArgumentMatchers.<Function<OptionMapping, String>>any()))
                .thenReturn("later");
        assertThrows(IllegalArgumentException.class,
                () -> reader.getDateTime(Locale.UK, UTC, Clock.systemUTC(), "to_date"));
    }
}
