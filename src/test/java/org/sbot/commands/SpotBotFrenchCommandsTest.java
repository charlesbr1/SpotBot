package org.sbot.commands;

import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import static net.dv8tion.jda.api.entities.MessageEmbed.DESCRIPTION_MAX_LENGTH;
import static org.junit.jupiter.api.Assertions.*;
import static org.sbot.commands.Commands.SPOTBOT_COMMANDS;

class SpotBotFrenchCommandsTest {

    private static final Pattern HEADING = Pattern.compile("(?m)^\\*\\*`([^`]+)`\\*\\*$");

    @Test
    void referenceCoversRegisteredCommandsAndOptionsWithinDiscordEmbedLimits() {
        Map<String, String> sections = new LinkedHashMap<>();
        var pages = SpotBotFrenchCommands.reference();
        assertFalse(pages.isEmpty());
        for (var page : pages) {
            assertEquals(1, page.embeds().size());
            var embed = page.embeds().getFirst().build();
            assertEquals("Référence des commandes SpotBot", embed.getTitle());
            String text = embed.getDescription();
            assertNotNull(text);
            assertTrue(text.length() <= DESCRIPTION_MAX_LENGTH);
            var headings = HEADING.matcher(text).results().toList();
            assertFalse(headings.isEmpty());
            assertEquals(0, headings.getFirst().start());
            for (int i = 0; i < headings.size(); i++) {
                var heading = headings.get(i);
                int end = i + 1 < headings.size() ? headings.get(i + 1).start() : text.length();
                assertNull(sections.put(heading.group(1), text.substring(heading.end(), end).strip()));
            }
        }

        for (var command : SPOTBOT_COMMANDS) {
            String invocation = (command.isSlashCommand() ? "/" : "@SpotBot ") + command.name();
            String section = sections.remove(invocation);
            assertOptions(invocation, section, command.options().getOptions());
            for (var subcommand : command.options().getSubcommands()) {
                if (!command.isSlashCommand() && subcommand.getName().equals("view")) {
                    assertTrue(section.contains("Sans argument, affiche les réglages actuels."));
                } else {
                    String usage = command.isSlashCommand() ? invocation + ' ' + subcommand.getName() :
                            invocation + " <sélection> <valeur>";
                    assertOptions(usage, sections.remove(usage), subcommand.getOptions());
                }
            }
        }
        assertTrue(sections.isEmpty(), () -> "Unexpected sections " + sections.keySet());
    }

    private static void assertOptions(String invocation, String section, List<OptionData> options) {
        assertNotNull(section, invocation);
        assertFalse(section.isBlank(), invocation);
        var lines = section.lines().filter(line -> line.startsWith("• ")).toList();
        assertEquals(options.size(), lines.size(), invocation);
        for (int i = 0; i < options.size(); i++) {
            OptionData option = options.get(i);
            String line = lines.get(i);
            assertTrue(line.startsWith("• `" + option.getName() + "` ("), invocation + ": " + line);
            assertTrue(line.contains(option.isRequired() ? ", obligatoire) " : ", facultatif) "), invocation + ": " + line);
            for (var choice : option.getChoices()) {
                assertTrue(line.contains("`" + choice.getAsString() + "`"), invocation + ": " + line);
            }
        }
    }
}
