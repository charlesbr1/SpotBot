package org.sbot.entities.settings;

import org.junit.jupiter.api.Test;
import org.sbot.utils.Dates;

import java.time.ZoneId;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.sbot.entities.alerts.Alert.NO_DATE;
import static org.sbot.entities.settings.UserSettings.*;
import static org.sbot.utils.Dates.minusMinutes;

class UserSettingsTest {

    @Test
    void constructor() {
        var now = System.currentTimeMillis();
        assertThrows(NullPointerException.class, () -> new UserSettings(NO_ID, null, DEFAULT_TIMEZONE, now));
        assertThrows(NullPointerException.class, () -> new UserSettings(NO_ID, DEFAULT_LOCALE, null, now));
        assertThrows(IllegalArgumentException.class, () -> new UserSettings(NO_ID, DEFAULT_LOCALE, DEFAULT_TIMEZONE, NO_DATE));

        var userSettings = new UserSettings(123L, DEFAULT_LOCALE, DEFAULT_TIMEZONE, now);
        assertEquals(123L, userSettings.discordUserId());
        assertEquals(DEFAULT_LOCALE, userSettings.locale());
        assertEquals(DEFAULT_TIMEZONE, userSettings.timezone());
        assertEquals(now, userSettings.lastAccess());
    }

    @Test
    void ofDiscordUser() {
        var now = System.currentTimeMillis();
        assertThrows(NullPointerException.class, () -> UserSettings.ofDiscordUser(NO_ID, null, DEFAULT_TIMEZONE, now));
        assertThrows(NullPointerException.class, () -> UserSettings.ofDiscordUser(NO_ID, DEFAULT_LOCALE, null, now));
        assertThrows(IllegalArgumentException.class, () -> UserSettings.ofDiscordUser(NO_ID, DEFAULT_LOCALE, DEFAULT_TIMEZONE, NO_DATE));

        var userSettings = UserSettings.ofDiscordUser(321L, Locale.US, ZoneId.of("CET"), now);
        assertEquals(321L, userSettings.discordUserId());
        assertEquals(Locale.US, userSettings.locale());
        assertEquals(ZoneId.of("CET"), userSettings.timezone());
        assertEquals(now, userSettings.lastAccess());
    }

    @Test
    void withLocale() {
        var serverSettings = UserSettings.ofDiscordUser(321L, Locale.JAPANESE, Dates.UTC, System.currentTimeMillis());
        assertEquals(Locale.JAPANESE, serverSettings.locale());
        assertEquals(Locale.FRANCE, serverSettings.withLocale(Locale.FRANCE).locale());
    }

    @Test
    void withTimezone() {
        var serverSettings = UserSettings.ofDiscordUser(321L, Locale.JAPANESE, Dates.UTC, System.currentTimeMillis());
        assertEquals(Dates.UTC, serverSettings.timezone());
        assertEquals(ZoneId.of("Europe/Paris"), serverSettings.withTimezone(ZoneId.of("Europe/Paris")).timezone());
    }

    @Test
    void withLastAccess() {
        var now = System.currentTimeMillis();
        var serverSettings = UserSettings.ofDiscordUser(321L, Locale.JAPANESE, Dates.UTC, now);
        assertEquals(now, serverSettings.lastAccess());
        assertEquals(minusMinutes(now, 57L), serverSettings.withLastAccess(minusMinutes(now, 57L)).lastAccess());
    }
}