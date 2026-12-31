# FClearLag 1.1.0

Remplacer le JAR dans SMP/plugins et redémarrer Paper. Seul le réglage automatique est encore utilisé.

Toutes les dix minutes à partir du démarrage, le SMP supprime ensemble toutes les entités Item chargées dans tous ses mondes, y compris les objets précieux, les butins de mort et les objets de fermes ou jetés à la dernière seconde. Les inventaires et coffres restent intacts. Les zones déchargées sont ignorées. La disparition naturelle par âge est suspendue pendant le mode automatique.

Tous les joueurs reçoivent les rappels à 1 minute, 30, 10, 5, 4, 3, 2 et 1 secondes puis le total supprimé.

/fcl status et /fcl help sont publics. Les administrateurs Larry SMP, les OP et les détenteurs de larrysmp.fclearlag.admin peuvent lancer /fcl clear avec préavis de dix secondes, reporter via /fcl cancel et recharger via /fcl reload. Chaque intervention réinitialise le cycle après exécution.

Compiler avec Java 25 et Gradle via gradle clean build.
