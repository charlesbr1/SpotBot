These examples use Binance. Run `/list selection:exchanges` to see the exchanges and pairs available to you. Select the slash command and fill the named fields shown below.

**Check the latest BTC/USDT price**
`/quote exchange:binance pair:BTC/USDT`

**Watch BTC/USDT between 60000 and 62000**
`/range exchange:binance pair:BTC/USDT message:Watch this range low:60000 high:62000`

**Watch a line from yesterday to now**
`/trend create exchange:binance pair:BTC/USDT message:Watch this trend from_price:60000 from_date:now-24 to_price:62000 to_date:now`

**Set a reminder for two hours from now**
`/remainder pair:BTC/USDT message:Review the chart date:now+2`

**Find and edit an alert**
`/list selection:BTC/USDT`
`/update alert selection:margin alert_id:42 value:250`
Replace `42` with the ID shown by `/list`. The margin in this example is 250 USDT.
