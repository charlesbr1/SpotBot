# SpotBot

[English](README.md) · Français

SpotBot surveille les cours des marchés au comptant. Il envoie une alerte sur Discord quand le cours d’une paire entre dans une fourchette de prix ou franchit une ligne de tendance. Il peut aussi envoyer des rappels programmés. Utilisez-le dans le salon prévu à cet effet sur votre serveur ou en message privé.

[Exemples de commandes](#exemples-de-commandes) · [Installation](#installation) · [Administration et migration](#administration-et-migration) · [Compiler et tester](#compiler-et-tester)

## Exemples de commandes

Les exemples utilisent Binance. Lancez `/list selection:exchanges` pour voir les plateformes et les paires disponibles dans votre installation. Choisissez ensuite la plateforme dans `/quote`, `/range` ou `/trend create`.

Dans Discord, sélectionnez une commande slash, puis renseignez les champs indiqués. Remplacez les identifiants d’exemple par ceux que SpotBot vous donne à la création de vos alertes. Pour afficher le guide rapide dans Discord, utilisez `/spotbot selection:examples`.

### Consulter un cours et surveiller une fourchette

Consultez le cours de BTC/USDT, puis surveillez une fourchette comprise entre 60 000 et 62 000 USDT. Les prix sont donnés à titre d’exemple.

```text
/quote exchange:binance pair:BTC/USDT
/range exchange:binance pair:BTC/USDT message:Le BTC a atteint ma fourchette low:60000 high:62000
/list selection:BTC/USDT
```

Pour surveiller un seul prix, renseignez uniquement `low`. Pour limiter la période de surveillance, utilisez `from_date` et `to_date`. La date de début doit être dans le futur et la date de fin doit être à plus d’une heure.

### Créer une alerte de tendance et consulter son prix

L’exemple trace une ligne entre 60 000 USDT il y a deux heures et 62 000 USDT dans deux heures. Si SpotBot attribue l’identifiant `42` à cette alerte, la deuxième commande donne le prix de la ligne à l’instant présent.

```text
/trend create exchange:binance pair:BTC/USDT message:Le BTC a franchi ma ligne from_price:60000 from_date:now-2 to_price:62000 to_date:now+2
/trend price alert_id:42 date:now
```

### Programmer un rappel et modifier une alerte

La commande `/remainder` crée un rappel. La paire sert de libellé et la date doit être à plus d’une heure. Dans l’exemple, la deuxième commande ajoute une marge de préalerte de 100 USDT à une alerte de fourchette ou de tendance portant l’identifiant `42`.

```text
/remainder pair:BTC/USDT message:Revoir le graphique date:now+2
/update alert selection:margin alert_id:42 value:100
/update settings selection:timezone value:Europe/Paris
/list selection:settings
```

### Choisir la langue de l’aide

SpotBot utilise votre préférence de langue pour le guide Discord, la liste des commandes et les exemples. Choisissez le français ou l’anglais, puis ouvrez à nouveau `/spotbot`.

```text
/update settings selection:locale value:fr
/update settings selection:locale value:en-GB
```

### Prix, dates et notifications

- Saisissez les prix sans séparateur de milliers. Le point ou la virgule servent de séparateur décimal. Vous pouvez écrire `0.00000123` ou `0,00000123`.
- Pour une date absolue, respectez l’ordre jour/mois de vos paramètres régionaux et le fuseau affiché par SpotBot. En français, saisissez `15/06/2030 18:00` pour une commande slash ou `15/06/2030-18:00` pour une commande avec mention. `now+1.5` signifie « dans 90 minutes ».
- La marge d’une alerte s’exprime dans la devise de cotation, par exemple l’USDT pour BTC/USDT. SpotBot efface la marge dès le premier déclenchement de la préalerte ou de l’alerte principale.
- Par défaut, une alerte de prix autorise 10 répétitions avec un délai de 8 heures entre deux déclenchements. Une fois les répétitions épuisées, l’alerte est désactivée.
- SpotBot vérifie les conditions de prix sur les bougies clôturées. Il vérifie les rappels et actualise ses abonnements aux flux toutes les 15 minutes par défaut. Les notifications des alertes créées en privé arrivent en message privé.

| Commande | Utilisation |
| --- | --- |
| `/spotbot` | Ouvrir le guide. Utilisez `commands` pour la liste complète ou `examples` pour les exemples. |
| `/list` | Lister les alertes, plateformes, paires, fuseaux horaires ou paramètres régionaux. |
| `/update` | Modifier une alerte ou vos préférences. |
| `/delete id alert_id:42` | Supprimer une alerte si vous en avez l’autorisation. |
| `/migrate` | Déplacer des alertes d’un serveur vers les messages privés, ou l’inverse, selon vos permissions. |
| `/uptime` | Afficher la durée de fonctionnement du bot. |

## Installation

### Préparer Discord

1. Créez l’application et le bot dans le portail développeur de Discord. Activez **Server Members Intent**.
2. Invitez le bot avec les autorisations OAuth `bot` et `applications.commands`. Dans le salon choisi, autorisez le bot à voir le salon, envoyer des messages, intégrer des liens et joindre des fichiers.
3. Créez un salon `#bot` pour vos premières commandes. Un administrateur peut choisir un autre salon avec `@SpotBot setup channel #votre-salon`. Mentionnez le salon ou le rôle à sélectionner. La commande `@SpotBot setup` affiche le salon, le rôle des membres, le rôle des administrateurs et le fuseau du serveur. [Documentation de la passerelle Discord](https://docs.discord.com/developers/events/gateway#gateway-intents)

### Lancer la version distribuée

1. Installez Java 21 et décompressez le ZIP disponible sur GitHub. [Versions de SpotBot sur GitHub](https://github.com/charlesbr1/SpotBot/releases)
2. Dans le dossier extrait, créez un fichier `discord.token` contenant uniquement le jeton du bot. Conservez le fichier localement et limitez son accès.
3. Vérifiez `spotbot.properties`. Par défaut, les alertes, les paramètres et les notifications en attente sont conservés dans une base HSQLDB embarquée, sous `db/`.
4. Depuis ce dossier, exécutez `bin/SBOT` sous macOS ou Linux, ou `bin\SBOT.bat` sous Windows.

Le connecteur Binance Spot fourni utilise les données publiques de la plateforme sans clé d’API.

### Lancer depuis les sources

Installez le JDK 21, clonez le dépôt, puis placez le fichier `discord.token` à la racine du dépôt.

```sh
./gradlew run
./gradlew run --args="-help"
```

Sous Windows, utilisez `gradlew.bat`. Pour une instance locale temporaire, passez `-memory`. Les paramètres de la ligne de commande priment sur `spotbot.properties`. Par exemple, `-discord.token.file /chemin/vers/discord.token` permet de choisir un autre fichier de jeton.

## Administration et migration

Lancez une seule instance du bot par base. Pour déplacer une installation HSQLDB existante, arrêtez le bot, sauvegardez ensemble tous les fichiers de la base et faites pointer `database.url` vers leur préfixe commun. Par exemple, `jdbc:hsqldb:file:db/spotbot.db;hsqldb.tx=mvcc` utilise le préfixe `db/spotbot.db`.

### Migrer une ancienne base SQLite

Arrêtez l’ancien bot, terminez les écritures en attente dans les journaux SQLite et sauvegardez le fichier de la base. Lancez l’importateur avec ce fichier source et un préfixe HSQLDB encore inutilisé. Si vous utilisez la version distribuée, exécutez cette commande depuis le dossier extrait.

```sh
bin/SBOT --migrate-sqlite spotbot.db db/spotbot.db
```

Si vous utilisez les sources, lancez `./gradlew run --args="--migrate-sqlite spotbot.db db/spotbot.db"`. Sous Windows, utilisez `bin\SBOT.bat` ou `gradlew.bat`.

L’importateur ouvre SQLite en lecture seule et copie les paramètres, les alertes, les points de reprise des bougies et les notifications en attente. Si une ligne est incompatible, l’importateur annule les écritures et indique la ligne en cause. Choisissez un nouveau préfixe de destination à chaque tentative. Après un import réussi, faites pointer `database.url` vers ce préfixe.

### Reprise de l’envoi des notifications

Au redémarrage, SpotBot remet en file les notifications dont l’envoi a été interrompu. Une notification peut être renvoyée si Discord l’avait acceptée juste avant l’arrêt du bot.

## Compiler et tester

```sh
./gradlew clean test installDist
```

Le lanceur se trouve sous `build/install/SBOT`. Les tests couvrent le calcul décimal, le décodage des cours et la détection des déclenchements, les commandes Discord ainsi que la persistance en mémoire et dans HSQLDB. Ils s’exécutent sans jeton Discord. GitHub Actions assemble la distribution et vérifie la commande d’aide sous JDK 21.

Le type décimal mutable stocke un coefficient signé sur 64 bits et un exposant de dix sur un octet signé. Si le résultat d’une opération exacte ne peut pas être représenté, l’opération le signale et conserve la valeur de départ. Les opérations arrondies conservent la précision maximale représentable, arrondissent les valeurs à mi-chemin en s’éloignant de zéro et saturent en cas de dépassement des limites. Le parseur de prix accepte jusqu’à 18 chiffres significatifs et 128 décimales. Après échauffement, le calcul décimal et l’analyse des prix réutilisent leurs tampons. Les appels à la base de données, la création des notifications et les bibliothèques réseau gèrent leurs propres allocations.

## Contributions

Ouvrez un ticket en décrivant le comportement observé et les étapes pour le reproduire. Lancez les tests avant de proposer une modification.

## Licence

Le projet est distribué sous licence MIT.
