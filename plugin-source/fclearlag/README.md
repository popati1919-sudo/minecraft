# FClearLag

Placer FClearLag.jar dans SMP/plugins et redémarrer. Réglages dans plugins/FClearLag/config.yml.

- /fcl status affiche les TPS et le prochain passage.
- /fcl clear lance un compte à rebours de dix secondes.
- /fcl cancel annule le passage et réinitialise le délai.
- /fcl reload recharge les paramètres.
- Les trois dernières commandes exigent larrysmp.fclearlag.admin (op par défaut).

Le nettoyage s'applique aussi en mode manuel aux seules piles admissibles. Il suit les objets des événements BlockDropItemEvent et EntityDropItemEvent des créatures, jamais ceux jetés directement par les joueurs. Les objets déjà présents au démarrage ou rechargés après déchargement du chunk ne sont plus suivis. Les fusions avec une pile inconnue sont écartées. Aucun chargement forcé de chunk. Les durées sont en ticks de jeu. Le nettoyage ne restaure pas les objets retirés et ne résout pas toutes les causes de ralentissement.
