package org.sbot.commands;

import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import org.sbot.entities.Message;
import org.sbot.services.discord.CommandListener;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static java.util.Map.entry;
import static java.util.Objects.requireNonNull;
import static org.sbot.commands.CommandAdapter.OK_COLOR;
import static org.sbot.commands.CommandAdapter.embedBuilder;
import static org.sbot.commands.Commands.SPOTBOT_COMMANDS;
import static org.sbot.entities.alerts.Alert.PRIVATE_MESSAGES;

final class SpotBotFrenchCommands {

    private static final Map<String, String> COMMANDS = Map.ofEntries(
            entry("spotbot", "Affiche le guide, la référence des commandes ou des exemples."),
            entry("alert", "Crée une alerte sur une plage de prix, une ligne de tendance ou une date."),
            entry("alert range", "Surveille une plage de prix ou un seuil unique."),
            entry("alert trend", "Surveille une ligne de tendance définie par deux prix datés."),
            entry("alert remainder", "Programme un rappel avec un message."),
            entry("list", "Recherche des alertes ou affiche vos préférences et les valeurs disponibles."),
            entry("update", "Modifie vos préférences ou une alerte."),
            entry("update settings", "Modifie votre langue ou votre fuseau horaire."),
            entry("update alert", "Modifie un champ de l’alerte. Pour un rappel, seuls le message, la date, les répétitions et leur délai sont modifiables."),
            entry("delete", "Supprime une alerte ou un ensemble d’alertes."),
            entry("delete id", "Supprime l’alerte qui porte cet identifiant."),
            entry("delete filter", "Supprime un ensemble d’alertes sélectionnées par paire, symbole ou type."),
            entry("range", "Surveille une plage de prix ou un seuil unique, éventuellement entre deux dates."),
            entry("trend", "Crée une alerte de tendance ou calcule la valeur d’une ligne à une date donnée."),
            entry("trend create", "Surveille une ligne de tendance définie par deux prix datés."),
            entry("trend price", "Calcule la valeur d’une ligne de tendance à la date demandée."),
            entry("remainder", "Programme un rappel avec un message."),
            entry("migrate", "Déplace une alerte ou un ensemble d’alertes vers un serveur ou vers les messages privés."),
            entry("migrate id", "Déplace l’alerte qui porte cet identifiant."),
            entry("migrate filter", "Déplace un ensemble d’alertes sélectionnées par paire, symbole ou type."),
            entry("quote", "Affiche la dernière cotation d’une paire sur une bougie d’une minute."),
            entry("setup", "Configure SpotBot sur le serveur. Cette commande texte est réservée aux administrateurs Discord."),
            entry("setup view", "Sans argument, affiche les réglages actuels."),
            entry("setup settings", "Met à jour le réglage indiqué."),
            entry("uptime", "Indique depuis combien de temps le bot fonctionne."));

    private static final Map<String, String> OPTIONS = Map.ofEntries(
            entry("alert_id", "Identifiant de l’alerte, visible dans `/list`."),
            entry("exchange", "Plateforme d’échange, par exemple `binance`."),
            entry("pair", "Paire au format `BTC/USDT`."),
            entry("message", "Message affiché dans la notification."),
            entry("low", "Borne basse de la plage. Utilisez un point ou une virgule pour les décimales."),
            entry("high", "Borne haute de la plage. Si elle est omise, l’alerte surveille le prix `low` seul."),
            entry("from_price", "Prix du premier point. Utilisez un point ou une virgule pour les décimales."),
            entry("to_price", "Prix du deuxième point. Utilisez un point ou une virgule pour les décimales."),
            entry("from_date", "Date et heure du premier point."),
            entry("to_date", "Date et heure du deuxième point."),
            entry("range.from_date", "Date et heure de début de surveillance, à partir de maintenant."),
            entry("range.to_date", "Date et heure de fin de surveillance, au moins une heure dans le futur."),
            entry("alert range.from_date", "Date et heure de début de surveillance, à partir de maintenant."),
            entry("alert range.to_date", "Date et heure de fin de surveillance, au moins une heure dans le futur."),
            entry("date", "Date et heure du rappel, au moins une heure dans le futur."),
            entry("trend price.date", "Date et heure auxquelles calculer la valeur de la ligne."),
            entry("owner", "Propriétaire des alertes, pour les administrateurs autorisés."),
            entry("ticker_pair", "Filtre par symbole (`BTC`) ou par paire (`BTC/USDT`)."),
            entry("delete filter.ticker_pair", "Symbole, paire ou `all` pour sélectionner toutes les alertes accessibles au filtre."),
            entry("migrate filter.ticker_pair", "Symbole, paire ou `all` pour sélectionner toutes les alertes accessibles au filtre."),
            entry("server_id", "Identifiant du serveur de destination, dont le bot et le propriétaire sont membres. Utilisez `" + PRIVATE_MESSAGES + "` pour déplacer les alertes en privé."),
            entry("type", "Type d’alerte. Valeurs possibles `range`, `trend` et `remainder`."),
            entry("offset", "Nombre de résultats à ignorer. Une page contient au plus " + ListCommand.MESSAGE_LIST_CHUNK + " alertes."),
            entry("spotbot.selection", "`doc` pour le guide, `commands` pour cette référence, `examples` pour les exemples. Par défaut, `doc`."),
            entry("list.selection", "`settings`, `locales`, `timezones` ou `exchanges`. Pour les alertes, saisissez un identifiant, une liste d’identifiants, un type, un symbole, une paire, une mention d’utilisateur ou `all`. Par défaut, `all`."),
            entry("update settings.selection", "`locale` pour la langue et le format de date ou `timezone` pour le fuseau horaire."),
            entry("update settings.value", "Code de langue tel que `fr` ou `en-GB`, ou fuseau horaire tel que `Europe/Paris`."),
            entry("update alert.selection", "Champ à modifier parmi `message`, `from_price`, `to_price`, `from_date`, `to_date`, `margin`, `repeat`, `snooze` et `enable`."),
            entry("update alert.value", "Nouvelle valeur du champ. `snooze` est un délai en heures, `repeat` est un nombre de répétitions et `enable` accepte `true` ou `false`."),
            entry("setup settings.selection", "`timezone` pour le fuseau horaire, `channel` pour le salon, `role` pour le rôle à notifier ou `admin` pour le rôle qui gère les alertes."),
            entry("setup settings.value", "Fuseau horaire, nom de salon ou de rôle, ou mention Discord correspondante."));

    private SpotBotFrenchCommands() {}

    static List<Message> reference() {
        List<Message> pages = new ArrayList<>();
        var page = new StringBuilder();
        for (CommandListener command : SPOTBOT_COMMANDS) {
            String section = section(command);
            if (!page.isEmpty() && page.length() + 2 + section.length() > MessageEmbed.DESCRIPTION_MAX_LENGTH) {
                pages.add(page(page));
                page.setLength(0);
            }
            if (!page.isEmpty()) {
                page.append("\n\n");
            }
            page.append(section);
        }
        if (!page.isEmpty()) {
            pages.add(page(page));
        }
        return List.copyOf(pages);
    }

    private static Message page(StringBuilder description) {
        return Message.of(embedBuilder("Référence des commandes SpotBot", OK_COLOR, description.toString()));
    }

    private static String section(CommandListener command) {
        String name = command.name();
        String invocation = (command.isSlashCommand() ? "/" : "@SpotBot ") + name;
        var section = new StringBuilder();
        appendHeading(section, invocation, translation(COMMANDS, name));
        var data = command.options();
        appendOptions(section, name, data.getOptions());
        for (var subcommand : data.getSubcommands()) {
            String path = name + ' ' + subcommand.getName();
            section.append("\n\n");
            if (path.equals("setup view")) {
                section.append(translation(COMMANDS, path));
            } else {
                String usage = path.equals("setup settings") ? invocation + " <sélection> <valeur>" :
                        invocation + ' ' + subcommand.getName();
                appendHeading(section, usage, translation(COMMANDS, path));
            }
            appendOptions(section, path, subcommand.getOptions());
        }
        return section.toString();
    }

    private static void appendHeading(StringBuilder section, String invocation, String description) {
        section.append("**`").append(invocation).append("`**\n").append(description);
    }

    private static void appendOptions(StringBuilder section, String path, List<OptionData> options) {
        for (OptionData option : options) {
            String name = option.getName();
            String description = OPTIONS.get(path + '.' + name);
            if (description == null) {
                description = translation(OPTIONS, name);
            }
            section.append("\n• `").append(name).append("` (").append(typeName(option.getType()))
                    .append(option.isRequired() ? ", obligatoire) " : ", facultatif) ")
                    .append(description);
        }
    }

    private static String typeName(OptionType type) {
        return switch (type) {
            case STRING -> "texte";
            case INTEGER -> "nombre entier";
            case NUMBER -> "nombre";
            case USER -> "utilisateur";
            default -> "valeur";
        };
    }

    private static String translation(Map<String, String> translations, String key) {
        return requireNonNull(translations.get(key), () -> "Missing French command reference translation for " + key);
    }
}
