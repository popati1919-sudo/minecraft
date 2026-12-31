# FClearLag 1.0.1

Installer un seul FClearLag.jar dans SMP/plugins et redémarrer Paper. Le réseau distribué inclut le plugin dans le SMP.

Chaque pile jetée volontairement par un joueur, même précieuse, expire après dix minutes réelles. Les objets de mort ne sont pas ciblés. Un ramassage arrête le suivi. Le délai reste enregistré sur l’entité lors des redémarrages et des déchargements. Une pile expirée en zone déchargée est traitée à son retour. Le joueur connecté reçoit des rappels à 1 minute, 30, 10, 5, 4, 3, 2 et 1 secondes puis le nombre supprimé. Les rappels exigent une zone chargée.

Les ressources ordinaires issues de blocs et créatures suivent le cycle séparé de config.yml avec annonces publiques. Le réglage automatique contrôle les deux systèmes. Les mondes exclus sont ignorés.

Tous peuvent utiliser /fcl status et /fcl help. La console, les OP, les admins LarpersCoin (larpers.admin) et les détenteurs de larrysmp.fclearlag.admin peuvent utiliser /fcl reload, /fcl clear et /fcl cancel. Ces deux dernières commandes concernent uniquement les ressources ordinaires.

Compiler avec Gradle et Java 25 via gradle clean build.
