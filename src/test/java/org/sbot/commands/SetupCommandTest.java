package org.sbot.commands;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import org.junit.jupiter.api.Test;
import org.sbot.commands.context.CommandContext;
import org.sbot.entities.settings.ServerSettings;
import org.sbot.entities.settings.Settings;
import org.sbot.entities.settings.UserSettings;
import org.sbot.services.context.Context;
import org.sbot.services.dao.ServerSettingsDao;

import java.util.List;

import static org.mockito.Mockito.*;
import static org.sbot.entities.alerts.ClientType.DISCORD;

class SetupCommandTest {
    @Test
    void requiresDiscordAdministratorAndStoresTheSelectedRoleId() {
        Guild guild = mock();
        when(guild.getIdLong()).thenReturn(123L);
        Role role = mock();
        when(role.getAsMention()).thenReturn("<@&555>");
        when(guild.getRolesByName("Trading Admin", false)).thenReturn(List.of(role));
        Member member = mock();
        when(member.getGuild()).thenReturn(guild);
        User user = mock();
        when(user.getEffectiveName()).thenReturn("operator");
        MessageReceivedEvent event = mock();
        when(event.getMember()).thenReturn(member);
        when(event.getAuthor()).thenReturn(user);
        when(event.getMessage()).thenReturn(mock());

        Context context = mock();
        Context.DataServices dataServices = mock();
        ServerSettingsDao settingsDao = mock();
        when(context.dataServices()).thenReturn(dataServices);
        when(dataServices.serverSettingsDao()).thenReturn(handler -> settingsDao);
        var settings = new Settings(UserSettings.NO_USER, ServerSettings.PRIVATE_SERVER);
        var command = new SetupCommand();

        var denied = spy(CommandContext.of(context, settings, event, "setup admin Trading Admin"));
        doNothing().when(denied).reply(anyList(), anyInt());
        command.onCommand(denied);
        verifyNoInteractions(settingsDao);

        when(member.hasPermission(Permission.ADMINISTRATOR)).thenReturn(true);
        var allowed = spy(CommandContext.of(context, settings, event, "setup admin Trading Admin"));
        doNothing().when(allowed).reply(anyList(), anyInt());
        command.onCommand(allowed);
        verify(settingsDao).updateServerSpotBotAdminRole(DISCORD, 123L, "<@&555>");
    }
}
