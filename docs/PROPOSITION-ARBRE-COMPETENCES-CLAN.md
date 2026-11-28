# Arbre de compétences des clans

Implémentation : 12 compétences, 5 niveaux chacune, aucun Duelliste, aucune Rivalité, aucune catégorie normale/légendaire. Coût uniforme choisi : un point par niveau de compétence.

Points = niveau du clan - 1 + points des quêtes collectives - somme des niveaux acquis. Les clans existants gardent leur niveau et leurs améliorations de coffre payées. Le chef seul confirme les achats, qui sont sauvegardés avec annulation en cas d'échec. Les membres consultent le menu.

| Compétence | Effet par niveau |
|---|---|
| Marchand | -0,5 point de pourcentage de taxe du shop |
| Entrepôt | +1 palier de coffre, maximum 54 cases (cumul avec paliers payés) |
| Recruteur | +5 membres au-delà de 100 |
| Guerrier | +10 % XP de clan pour kills PvP admissibles, hors alliés/clan |
| Mineur | +10 % XP de clan au minage à la pioche |
| Bûcheron | +10 % XP de clan pour bûches naturelles à la hache |
| Agriculteur | +10 % XP de clan pour récoltes mûres |
| Pêcheur | +10 % XP de clan pour prises valides |
| Quêtes | +1 choix d'objectif collectif hebdomadaire |
| Trésorier | +1 million Larry de plafond de dépôts, base 1 million |
| Diplomate | +2 alliances, base 5 |
| Prestige | +1 couleur de clan sélectionnable |

Les soldes de banque et alliances existants au-delà du nouveau plafond restent intacts; seuls nouveaux dépôts/alliances sont bloqués jusqu'à retour sous la limite ou amélioration. Pas de bonus de dégâts, de drops ou de multiplication d'objets. Anti-arbitrage et prix minimum du shop conservés.

Commandes : `/clan skills` (menu), `/clan skills upgrade <compétence>` (confirmation), `/clan skills quests` (progression), `/clan skills color <0-5>` (couleur selon Prestige). Les quêtes collectives tournent chaque semaine ISO, avec 2 points au premier objectif terminé, maximum une récompense par semaine et par clan. Objectifs proposés : 1000 blocs naturels, 200 créatures, 500 cultures mûres, 100 poissons, 500 blocs minés, 500 bûches, 20 kills PvP admissibles.

Validation : tests des règles de points, de limites, de bonus, de récompense hebdomadaire. Les menus et transactions doivent encore être testés sur Paper avec les quatre clients.