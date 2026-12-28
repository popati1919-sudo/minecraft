# Profil Larry SMP — 100 joueurs / 16 GiB

Objectif : 100 joueurs connectés sur un réseau Velocity + Lobby + SMP Paper 26.4.1 Java 25, avec Java premium, Java crack, Bedrock et Education. Il s'agit d'un objectif de capacité, non d'un résultat mesuré en jeu. Le processeur, le SSD, le nombre de chunks actifs, les entités et les extensions restent déterminants.

## RAM (maximum heap)

| Processus | Heap maximum |
|---|---:|
| SMP | 9 GiB |
| Lobby | 1 GiB |
| Velocity + passerelles | 1 GiB |
| Marge théorique OS, JVM native, cache et tunnels | 5 GiB |

Total heap 11 GiB. Pour une machine Windows affichant moins de 16 GiB utilisables, recalculer la marge. Le mode Paper autonome (sans réseau) utilise 10 GiB par défaut. Ne pas lancer le serveur autonome en plus du réseau sur la même machine. Les lanceurs gardent G1GC et Java 25.

## Réglages intégrés dans les nouveaux ZIP

- 100 places sur le SMP, visibilité 6 chunks, simulation 4 chunks; lobby visibilité 3 et simulation 2.
- Génération 8 chunks/s/joueur, chargement et envoi 40 chunks/s/joueur.
- Limiter les connexions à 3 par tick et les sauvegardes périodiques de joueurs à 10 par tick.
- Sauvegardes des chunks étalées à 12 par tick, déchargement différé 5 s, prévention de l'entrée en chunks non chargés.
- Optimisation des explosions, anti-xray actif, protection anti-duplication conservée. Les limites de chunks peuvent rendre l'exploration plus lente. Aucun changement automatique des taux d'apparition des mobs ou de la redstone.
- Transactions objets limitées à une par tick sur le SMP, délai de 250 ms par joueur, sans supprimer les sauvegardes durables.
- TAB rafraîchi toutes les 5 secondes et paquets inchangés évités; état partagé mis en cache.
- Rafraîchissement dashboard toutes les 2 secondes; lecture HTTP et suggestions bornées.

Référence des paramètres Paper : https://docs.papermc.io/paper/reference/global-configuration/ et https://docs.papermc.io/paper/reference/world-configuration/.

## Installation existante

1. Arrêter les trois processus et faire une sauvegarde intégrale des mondes, des inventaires et de tous les plugins.
2. Mettre à jour le JAR sur les deux backends à partir du même build, ne pas recopier une base économique vide.
3. Exécuter depuis le dossier racine du réseau sur Windows : `powershell -ExecutionPolicy Bypass -File .\OPTIMISER-16GO.ps1`. Le script modifie seulement les trois propriétés et les fichiers de heap, en sauvegardant les originaux. Il ne modifie pas le secret Velocity. S'il existe déjà une configuration Java personnalisée, il s'arrête.
4. Fusionner les sections ci-dessous dans les fichiers Paper existants sans dupliquer les clés ni supprimer les autres réglages. Ne pas écraser le fichier global existant : il contient notamment les paramètres de forwarding.

```yaml
# config/paper-global.yml, Lobby et SMP
chunk-loading-basic:
  player-max-chunk-generate-rate: 8.0
  player-max-chunk-load-rate: 40.0
  player-max-chunk-send-rate: 40.0
player-auto-save:
  max-per-tick: 10
misc:
  max-joins-per-tick: 3
```

```yaml
# SMP/config/paper-world-defaults.yml
chunks:
  max-auto-save-chunks-per-tick: 12
  delay-chunk-unloads-by: 5s
  prevent-moving-into-unloaded-chunks: true
environment:
  optimize-explosions: true
```

5. Redémarrer Lobby puis SMP et Velocity avec les lanceurs Larry. Vérifier les quatre clients.
6. Pré-générer les zones explorées sur une copie de test ou pendant une maintenance, avec un outil compatible tel que Chunky. Choisir le rayon en fonction de la taille de la carte et du disque; ne pas lancer la pré-génération pendant un test de charge. Aucun changement de bordure de monde n'est imposé.

## Test de capacité progressif

Utiliser une instance privée de test et des clients de test autorisés. À 25, 50, 75 puis 100 joueurs, mesurer 10 minutes de jeu représentatif (exploration, farms, commerce, PvP, Bedrock et Education). Utiliser `/spark tps` et `/spark profiler start --timeout 60` si la version de spark installée expose ces commandes. Objectif 20 TPS, MSPT p95 inférieur à 50 ms (idéalement < 40 ms), pas d'augmentation soutenue de la mémoire native, ni de swap, ni d'erreur de récupération. Les 100 requêtes simultanées testées dans AntiDuplicationTest sont un test d'admission de transactions, pas des clients Minecraft réels.

Si le tick dépasse 50 ms, réduire d'abord la simulation et profiler les entités/chunks/plugins avant d'augmenter le heap. Les 16 Go ne garantissent pas 100 joueurs : privilégier un CPU rapide par cœur et un SSD NVMe, réseau stable et machine dédiée. Les écritures économiques YAML synchrones restent un point de mesure; une migration vers une base transactionnelle avec worker durable est un chantier distinct.


## File d'attente et marché

- Réseau : 100 joueurs maximum pour l'admission ordinaire sur le SMP, 500 places techniques dans le Lobby. Après authentification, la boussole inscrit le joueur dans la file FIFO et le transfère automatiquement dès réservation. Le staff (OWNER, ADMIN, MOD) est prioritaire et peut dépasser 100; la permission est résolue côté SMP via LuckPerms ou le statut opérateur. Les bans et l'authentification restent appliqués.
- Les deux backends doivent utiliser le même plugin et partager le dossier d'authentification. Les demandes et réservations sont temporaires. L'instance autonome n'a pas de lobby ni de file.
- Prix par unité à l'achat et à la vente : minimum 0,01 Larry, y compris le net après taxe. Si une recette permettrait un arbitrage avec ce plancher, la vente concernée est suspendue plutôt que rémunérée sous le minimum. La taxe peut donc être réduite pour les articles au plancher.
- Après chaque tranche de 512 unités normalisées vendues dans une fenêtre de 5 minutes, baisse immédiate de 12 % par tranche, limitée à 60 % sous le prix de base et au minimum de 0,01 Larry. Le recalcul normal de 6 heures reste actif. Les confirmations d'achat et de vente vérifient le prix courant avant exécution.
- Tester la file avec 100 joueurs, les déconnexions, reconnexions, les réservations simultanées, les grades hors ligne, les bans et les quatre types de clients. L'ajout de staff au-delà de 100 et les distances 6/4 augmentent la charge; la RAM de 16 GiB ne garantit pas 20 TPS.
