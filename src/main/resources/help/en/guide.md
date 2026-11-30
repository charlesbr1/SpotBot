**Create an alert**
• `/range` watches an interval. Enter only a low price to watch a single level. Start and end dates are optional.
• `/trend create` watches a line drawn through two dated prices. Use `/trend price` to calculate its value at a date.
• `/remainder` sends a reminder at a future date. The pair is a label for your reminder.

**Manage alerts**
Use `/list` to find an alert ID. Use `/update alert` to edit it or `/delete id` to remove it.
A margin sends an early warning in the pair's quote currency and clears after triggering.
Price alerts default to {repeat} repeats and a snooze of {snooze} hours. You can re-enable a completed alert during its {done-delay-weeks} retention period.

**Prices and dates**
Use a dot or comma for decimals, such as `0.025` or `0,025`.
Your time zone is `{timezone}`. Use `{date-format}` in slash commands and `{text-date-format}` in text commands.
`now+1.5` means 90 minutes from now. Change time zone and date preferences with `/update settings`.

Price alerts use closed candles from the selected exchange. Use `/list selection:exchanges` to see available exchanges and pairs. The configured reminder check interval is {check-period} minutes.

{delivery}

Use `/spotbot selection:examples` to try an example or `/spotbot selection:commands` to browse all options.
For text commands, mention {spotBot} before the command name.

To switch to French, use `/update settings selection:locale value:fr`. [English user guide](https://github.com/charlesbr1/SpotBot/blob/main/README.md)
