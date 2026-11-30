# SpotBot

English · [Français](README.fr.md)

SpotBot watches spot-market prices and sends Discord alerts when a trading pair enters a price range or crosses a trend line. It can also send scheduled reminders. Use it from your server’s bot channel or in a direct message.

[Command examples](#command-examples) · [Install](#install) · [Operate and upgrade](#operate-and-upgrade) · [Build and test](#build-and-test)

## Command examples

The examples use Binance. Run `/list selection:exchanges` to see the exchanges and trading pairs available in your installation. Select the exchange in `/quote`, `/range`, or `/trend create`.

Select each slash command in Discord and fill in its labeled options. Replace example alert IDs with the ID SpotBot gives you when it creates an alert. Open `/spotbot selection:examples` to read the short guide in Discord.

### Check a price and create a range alert

Look up BTC/USDT, then watch the range between 60,000 and 62,000 USDT. The prices are illustrative.

```text
/quote exchange:binance pair:BTC/USDT
/range exchange:binance pair:BTC/USDT message:BTC reached my range low:60000 high:62000
/list selection:BTC/USDT
```

With only `low`, the alert watches a single price level. Use `from_date` and `to_date` to limit the period. A start date must be in the future and an end date must be more than an hour away.

### Create a trend alert and check its price

This example draws a line from 60,000 USDT two hours ago to 62,000 USDT two hours from now. If that alert is saved as ID `42`, the second command checks the line’s price at the current time.

```text
/trend create exchange:binance pair:BTC/USDT message:BTC crossed my trend from_price:60000 from_date:now-2 to_price:62000 to_date:now+2
/trend price alert_id:42 date:now
```

### Set a reminder and adjust an alert

`/remainder` is the command for reminders. The pair is a label and the date must be more than an hour in the future. The update below adds a 100 USDT early-warning margin to a range or trend alert with ID `42`.

```text
/remainder pair:BTC/USDT message:Review the chart date:now+2
/update alert selection:margin alert_id:42 value:100
/update settings selection:timezone value:Europe/Paris
/list selection:settings
```

### Choose the help language

SpotBot uses your saved language preference for the Discord guide, command reference, and examples. Choose French or English, then reopen `/spotbot`.

```text
/update settings selection:locale value:fr
/update settings selection:locale value:en-GB
```

### Prices, dates, and delivery

- Enter prices without grouping separators, using a decimal dot or comma. Both `0.00000123` and `0,00000123` are accepted.
- Absolute dates follow your locale’s date order and the time zone shown by the bot. For a day-first locale, enter `15/06/2030 18:00` in a slash command or `15/06/2030-18:00` in a mention-based command. `now+1.5` means 90 minutes from now.
- A range or trend margin uses the quote currency, such as USDT in BTC/USDT. SpotBot clears it the first time the margin or the main alert triggers.
- Price alerts default to 10 repeats and an 8-hour snooze. When repeats are exhausted, the alert is disabled.
- SpotBot matches closed market candles. Reminder checks and subscription reconciliation use the configured interval, which defaults to 15 minutes. Alerts created in DMs deliver to those DMs.

| Command | What it does |
| --- | --- |
| `/spotbot` | Show the guide, or select `commands` for the full reference and `examples` for common workflows. |
| `/list` | Browse alerts, exchanges, pairs, time zones, and locales. |
| `/update` | Change an alert or your personal preferences. |
| `/delete id alert_id:42` | Delete an alert within your permissions. |
| `/migrate` | Move alerts between a server and DMs within your permissions. |
| `/uptime` | Show how long the bot has been running. |

## Install

### Prepare Discord

1. Create the application and bot in the Discord Developer Portal. Enable **Server Members Intent**.
2. Invite the bot with the `bot` and `applications.commands` scopes. In the bot’s channel, let it view the channel, send messages, embed links, and attach files.
3. Create a `#bot` channel and use it for the first command. To choose a different channel, a server administrator can run `@SpotBot setup channel #your-channel`. Use Discord mentions to select channels or roles. Run `@SpotBot setup` to inspect the channel, member role, admin role, and server time zone. [Discord Gateway documentation](https://docs.discord.com/developers/events/gateway#gateway-intents)

### Run a release

1. Install Java 21 and unpack the ZIP from the release page. [GitHub Releases](https://github.com/charlesbr1/SpotBot/releases)
2. From the unpacked folder, put your bot token alone in `discord.token`. Keep the file local and restrict access to it.
3. Review `spotbot.properties`. The default configuration stores alerts, settings, and pending notifications in an embedded HSQLDB database under `db/`.
4. From that folder, run `bin/SBOT` on macOS or Linux, or `bin\SBOT.bat` on Windows.

The bundled Binance Spot connector reads public market data without an API key.

### Run from source

Install JDK 21, clone the repository, put `discord.token` in the checkout, then run:

```sh
./gradlew run
./gradlew run --args="-help"
```

On Windows, use `gradlew.bat`. For a temporary local instance, pass `-memory`. Command-line parameters override `spotbot.properties`. For example, `-discord.token.file /path/to/discord.token` selects a different token file.

## Operate and upgrade

Run one bot process per database. When moving an existing HSQLDB installation, stop the bot, back up all files for the database together, and point `database.url` at the same database prefix. For example, `jdbc:hsqldb:file:db/spotbot.db;hsqldb.tx=mvcc` uses the prefix `db/spotbot.db`.

### Migrate a legacy SQLite database

Stop the old bot, finish any pending SQLite journal or WAL writes, and back up the SQLite file. Run the importer with that source file and an unused HSQLDB prefix. For a packaged release, run this from the unpacked folder:

```sh
bin/SBOT --migrate-sqlite spotbot.db db/spotbot.db
```

From a source checkout, use `./gradlew run --args="--migrate-sqlite spotbot.db db/spotbot.db"`. On Windows, substitute `bin\SBOT.bat` or `gradlew.bat`.

The importer opens SQLite read-only and copies settings, alerts, candle checkpoints, and queued notifications. If a row is incompatible, the importer rolls back the data and reports the failing row. Use an unused destination prefix for each attempt, and point `database.url` there after a successful import.

### Notification retries

On restart, SpotBot requeues interrupted notification deliveries. A notification can be sent again if Discord accepted it immediately before the process stopped.

## Build and test

```sh
./gradlew clean test installDist
```

The launcher is under `build/install/SBOT`. Tests cover decimal arithmetic, market-data decoding and matching, Discord commands, and memory and HSQLDB persistence. The suite runs without a Discord token. GitHub Actions builds the distribution and exercises its help command on JDK 21.

The mutable decimal stores a signed 64-bit coefficient and a signed byte power of ten. Exact operations report an unrepresentable result and leave the receiver unchanged. Rounded operations retain the finest representable precision, with ties rounded away from zero and overflow saturated. The buffer-based price parser accepts up to 18 significant digits and 128 fractional places. Decimal arithmetic and parsing reuse state after warm-up. Database calls, notification creation, and the underlying network libraries manage their own allocations.

## Contributions

Open an issue with the observed behavior and steps to reproduce it. Run the test suite before submitting changes.

## License

The project is licensed under the MIT License.
