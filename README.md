# SpotBot

SpotBot sends Discord alerts when a Binance Spot pair reaches a price range or a trend line. It also sends scheduled reminders. Use it in your server's configured bot channel or in a direct message.

## Install and run

You need a JDK 21 and a Discord bot application. SpotBot uses Binance public market data and requires no Binance API key.

1. In the Discord Developer Portal, enable **Server Members Intent** on the bot. Invite it to your server with the `bot` and `applications.commands` scopes. Give it permission to view its channel, send messages, embed links, and attach files. Mention-based commands and DMs work with Discord's default message-content access. [Discord Gateway documentation](https://docs.discord.com/developers/events/gateway#gateway-intents)
2. Clone this repository. In the checkout, put the Discord bot token alone in `discord.token`. Keep the file local and restrict access to it.
3. Review `spotbot.properties`. The default configuration creates an embedded HSQLDB database under `db/`. To launch SpotBot, run the following from the repository root.

   ```sh
   ./gradlew run
   ```

   On Windows, use `gradlew.bat`. You can also download the packaged app or build a standalone launcher with `./gradlew installDist`. From the unpacked app folder or `build/install/SBOT`, put your token and configuration there, and run `bin/SBOT` (Windows `bin\SBOT.bat`). [GitHub Releases](https://github.com/charlesbr1/SpotBot/releases)

4. Create the default Discord channel `#bot`, or select a different channel using `@SpotBot setup channel #your-channel` as a server administrator. Run `@SpotBot setup` to view the current settings. You can also set `role`, `admin`, and `timezone` with the same command. Use Discord mentions to select channels and roles.

Run `./gradlew run --args="-help"` to see startup options. `-memory` uses temporary storage for development. Property values can be overridden on the command line, for example `-discord.token.file /path/to/discord.token`.

## Use the bot

| Command | What it does |
| --- | --- |
| `/spotbot` | Show help and the command list. |
| `/quote` | Check the latest price of a Binance pair, such as `BTC/USDT`. |
| `/range` | Watch a price interval. Enter one price to watch a single level. The start and end dates are optional. |
| `/trend create` | Watch a line defined by two price and date points. |
| `/trend price` | Calculate a saved trend alert's price at a date. |
| `/remainder` | Schedule a reminder with a pair label, a date, and your message. |
| `/list` | Browse alerts, exchanges, pairs, time zones, and locales. |
| `/update` | Change an alert or your preferences. |
| `/delete` | Delete alerts within your permissions. |
| `/migrate` | Move alerts between a server and DMs within your permissions. |
| `/uptime` | Show how long the bot has been running. |

- Enter prices as decimal text with a dot or comma, for example `0.00000123` or `0,00000123`.
- Use the date order from your locale and the displayed time zone. UTC is the default. For a day-first locale, use `31/12/2026 18:00` in a slash command or `31/12/2026-18:00` in a text command. `now+1.5` means 90 minutes from now.
- Set a margin with `/update` to get a pre-alert near a range or trend. The margin uses the quote currency and is cleared after it first triggers.
- Price alerts default to 10 repeats and an 8-hour snooze. Once repeats are exhausted, the alert is disabled. An alert created in DMs sends notifications to those DMs.
- The bot matches closed market candles. It checks for due reminders and reconciles subscriptions on the configured schedule. Alerts are delivered asynchronously.

## Operate and upgrade

Run one bot process per database. To move an existing HSQLDB installation, stop the bot, back up all files for the database together, and point `database.url` at the same database prefix. For example, `jdbc:hsqldb:file:db/spotbot.db;hsqldb.tx=mvcc` uses the prefix `db/spotbot.db`. The earlier public version used SQLite. To migrate that database, stop SpotBot, back up the SQLite file, then run the importer with the source file and a new HSQLDB prefix.

```sh
./gradlew run --args="--migrate-sqlite spotbot.db db/spotbot.db"
```

The importer opens SQLite read-only and copies settings, alerts, candle checkpoints, and queued notifications into the new database. Finish any pending SQLite journal or WAL writes before importing. If a row is incompatible, the importer rolls back the data and reports the failing row. Choose an unused destination prefix for each attempt and point `database.url` there after a successful import.

On restart, SpotBot requeues interrupted notification deliveries. A notification can be sent again if Discord accepted the message immediately before the process stopped.

## Build and test

```sh
./gradlew clean test installDist
```

Tests cover the decimal implementation, market-data decoding and matching, Discord commands, and memory and HSQLDB persistence. The suite runs without a Discord token. GitHub Actions builds the distribution and exercises its help command on JDK 21.

The mutable decimal stores a signed 64-bit coefficient and a signed byte power of ten. Exact operations report an unrepresentable result and leave the receiver unchanged. Rounded operations retain the finest representable precision, with ties rounded away from zero and overflow saturated. The buffer-based price parser accepts up to 18 significant digits and 128 fractional places. Decimal arithmetic and parsing reuse state after warm-up. Database calls, notification creation, and the underlying network libraries manage their own allocations.

## Contributions

Open an issue with the observed behavior and steps to reproduce it. Run the test suite before submitting changes.

## License

The project is licensed under the MIT License.
