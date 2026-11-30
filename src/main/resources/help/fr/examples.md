Ces exemples utilisent Binance. Lancez `/list selection:exchanges` pour voir les plateformes et les paires disponibles. Sélectionnez la commande slash et remplissez les champs indiqués.

**Consulter le dernier prix de BTC/USDT**
`/quote exchange:binance pair:BTC/USDT`

**Surveiller BTC/USDT entre 60 000 et 62 000 USDT**
`/range exchange:binance pair:BTC/USDT message:Surveiller cette plage low:60000 high:62000`

**Surveiller une tendance entre hier et maintenant**
`/trend create exchange:binance pair:BTC/USDT message:Surveiller cette tendance from_price:60000 from_date:now-24 to_price:62000 to_date:now`

**Programmer un rappel dans deux heures**
`/remainder pair:BTC/USDT message:Revoir le graphique date:now+2`

**Retrouver et modifier une alerte**
`/list selection:BTC/USDT`
`/update alert selection:margin alert_id:42 value:250`
Remplacez `42` par l’identifiant affiché par `/list`. Dans cet exemple, la marge est de 250 USDT.
