**Créer une alerte**
• `/range` surveille une plage de prix. Renseignez uniquement le prix bas pour surveiller un seul niveau. Les dates de début et de fin sont facultatives.
• `/trend create` surveille une ligne définie par deux prix datés. Utilisez `/trend price` pour calculer sa valeur à une date donnée.
• `/remainder` envoie un rappel à la date choisie. La paire sert de libellé au rappel.

**Gérer les alertes**
Utilisez `/list` pour retrouver l’identifiant d’une alerte, `/update alert` pour la modifier et `/delete id` pour la supprimer.
Une marge déclenche un avertissement dans la devise de cotation de la paire. Elle est désactivée après le premier déclenchement.
Par défaut, une alerte de prix prévoit {repeat} répétitions espacées de {snooze} heures. Vous pouvez réactiver une alerte terminée avant la fin du délai de conservation de {done-delay-weeks}.

**Prix et dates**
Utilisez un point ou une virgule pour les décimales, comme `0.025` ou `0,025`.
Votre fuseau horaire est `{timezone}`. Le format est `{date-format}` pour les commandes slash et `{text-date-format}` pour les commandes par mention.
`now+1.5` signifie dans 90 minutes. Modifiez votre fuseau horaire et le format de date avec `/update settings`.

Les alertes de prix utilisent les bougies clôturées de la plateforme choisie. Utilisez `/list selection:exchanges` pour voir les plateformes et les paires disponibles. L’intervalle configuré pour vérifier les rappels est de {check-period} minutes.

{delivery}

Utilisez `/spotbot selection:examples` pour suivre un exemple ou `/spotbot selection:commands` pour voir les options. Pour les commandes textuelles, mentionnez {spotBot} avant le nom de la commande.

Pour passer à l’anglais, utilisez `/update settings selection:locale value:en-GB`. [Guide utilisateur en français](https://github.com/charlesbr1/SpotBot/blob/main/README.fr.md)
