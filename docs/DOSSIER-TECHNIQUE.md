# Larry SMP · Dossier technique

**Migration 26.4.1** — Les réglages ci-dessous ciblent la nouvelle version. Les liens de l’inventaire conservent la révision de référence avant migration.

Relevé du 28 décembre 2026 sur [main à la révision ecfa9e1](https://github.com/popati1919-sudo/minecraft/tree/ecfa9e1fc2b8035e421fb4e12008b63ef1707202). Les 62 fichiers inventoriés précèdent cet ajout. Les réglages décrivent les packs générés. Aucun accès à la machine de jeu, aux journaux de démarrage ni aux données des joueurs.

[Plugins](#plugins) · [Exploitation](#exploitation) · [Fichiers](#fichiers) · [Configurations](#configurations) · [Commandes et permissions](#commandes-et-permissions)

## Réseau et décisions à prendre

Le pack réseau reçoit Java sur Velocity TCP 25565. Le proxy essaie d’abord Lobby sur 127.0.0.1:25566, puis les joueurs peuvent rejoindre SMP sur 127.0.0.1:25567. Les deux Paper utilisent le transfert moderne avec un secret partagé. Le port annoncé pour Bedrock est 19132 UDP après configuration. Le script Windows ajoute aussi TCP 19132. Vérifier les écouteurs effectifs et le besoin de chaque règle sur l’installation.

| Sujet | Ce que prépare le dépôt | Contrôle sur une copie privée |
|---|---|---|
| Identité Java | Le modèle Velocity fixe `online-mode = false`. Le Lobby gère /register et /login et mémorise les IP. Le SMP fait confiance à l’authentification en amont. | Vérifier que le passage au SMP exige une session valide. Comparer les UUID et inventaires avant tout changement de mode. |
| Versions | Java 25, API Paper 26.4.1.build.+ et Paper 26.4.1 stable ou bêta. Les commentaires de Via ciblent les clients 26.4.1. | Relever les builds réels. Tester chaque client 26.3, 26.4 et 26.4.1 séparément. |
| Accueil | Boussole vers smp et authentification dans le Lobby. | Vérifier le monde vide, la position d’arrivée sans chute, les NPC, le PvP désactivé et le retour au Lobby. |
| Capacité | Lobby 500, SMP 100, affichage Velocity 100. NetworkQueue plafonne à 100. | Simuler la saturation en préproduction, vérifier l’ordre, les départs et la priorité du personnel. |
| Rangs | Le script de groupes affiche notamment admin et modo. | Comparer les permissions effectives aux quatre rôles souhaités OWNER, ADMIN, MOD et JOUEUR. Vérifier /modo help, /freeze, /vanish, /mute, /banip, /listban et le refus de /ram au joueur. |
| Économie | Larry Coins, /shop, /sell, /ah, /trade et /history. Taxe de base de 5 % via economy.sale-tax-percent, modifiable selon les avantages de clan. | Vendre pour 100 sans bonus au taux de base et vérifier un net de 95. Contrôler le solde après reconnexion, les recherches avec + et les exclusions élytres, netherite, débris antiques et balises. |
| Déplacement | CombatPolicy définit 20 s après combat et 30 s entre déplacements. | Tester /bed et /spawn avant et après expiration, puis /setspawn avec un administrateur. Vérifier la protection du spawn et la construction libre ailleurs. |
| Antitriche | Grim journalise et alerte. Le module interne est distinct et sa sanction automatique est désactivée dans le modèle SMP. | Contrôler les alertes staff, les éventuelles corrections de position et les journaux sur les trois éditions. |
| Administration | Interface SMP sur 127.0.0.1:8765. Rafraîchissement toutes les 2 s quand la vue est active. | Vérifier accès, RAM, liste réelle, vue de six joueurs et simulation de quatre. Le tunnel HTTPS est une action séparée. |

## Plugins

Pour PlaceholderAPI, GrimAC, WorldEdit et WorldGuard, le pack de test privilégie les versions publiées pour 26.4.1, puis 26.4, puis la dernière publication du chargeur sélectionné. Consulter COMPATIBILITE.txt avant tout essai. Une version sans prise en charge déclarée peut échouer au chargement.

| Composant | Pack réseau | Version ou sélection et fonction |
|---|---|---|
| Velocity | Proxy | Build stable sélectionné à la génération, routage |
| LarpersCoin | Lobby et SMP | 1.0.9, accueil, comptes, économie, modération et interface web |
| EduGeyser | Velocity | v2.28.0-edu, pont Bedrock et Education |
| EduFloodgate | Velocity et les deux Paper | v2.2.5-edu.13, identité des joueurs du pont |
| ViaVersion | Les trois | 5.13.2, adaptation des protocoles récents |
| ViaBackwards | Les trois | 5.13.2, clients plus anciens |
| LuckPerms | SMP | Téléchargement Bukkit dynamique, groupes et permissions |
| PlaceholderAPI | Lobby et SMP | Sélection Modrinth, variables |
| GrimAC | SMP | Sélection Modrinth, détections |
| WorldEdit | SMP | Sélection Modrinth, édition de terrain |
| WorldGuard | SMP | Sélection Modrinth, règles de région |

Le pack autonome place LarpersCoin, LuckPerms, GrimAC, WorldEdit, WorldGuard et les deux Via sur un seul Paper. Il sélectionne les dernières publications EduGeyser et EduFloodgate en variante Spigot. Aucun téléchargement explicite de PlaceholderAPI dans ce workflow. Les deux packs utilisent les variantes Edu. Les versions historiques de Geyser et Floodgate standards ne constituent pas un inventaire installé.

## Exploitation

1. Choisir le workflow réseau pour la topologie à trois processus. BUILD-PLUGIN.bat compile uniquement le plugin. Conserver le ZIP et la révision utilisés avec la liste exacte des JAR obtenus.
2. Sur une installation de test, lire LISEZ-MOI.txt et vérifier les EULA. Démarrer Velocity une première fois avec configure.bat option 1 puis l’arrêter après génération. configure.bat option 2 appelle CONFIGURER-EDU-BEDROCK.ps1 pour préparer le pont et les clés.
3. start.bat attend le Lobby, puis le SMP, avant Velocity. Plafonds Java initiaux de 1 Gio, 9 Gio et 1 Gio respectivement. Les fichiers larry-heap.args règlent les deux Paper. Vérifier les journaux de chaque processus et les groupes proposés par gestion.bat option 1.
4. Tester Java, Bedrock puis Education jusqu’au SMP et après reconnexion. Pour Education, relever en privé l’identifiant annoncé par EduGeyser. Consigner édition, version, heure, étape atteinte et erreur anonymisée. Un ping Java ne valide pas ce parcours.
5. Avant migration, arrêter proprement les écritures, copier les mondes, données des joueurs, comptes du Lobby, bases de données, permissions, configurations et clés. Conserver la sauvegarde hors du dépôt. Restaurer sur une copie isolée et comparer UUID, soldes, sanctions et spawn.
6. Vérifier les chemins de MAJ-PLUGIN.ps1 avant usage. Tester le nouveau JAR sur la copie, redémarrer et refaire les contrôles. Si les données divergent, arrêter la copie et restaurer ensemble les anciens binaires et les données correspondantes.

Le pack réseau contient start.bat, restart.bat, configure.bat et gestion.bat. Voir le [guide des commandes](../README.md#administration-du-smp-2641).

## Fichiers

| Source figée | Rôle |
|---|---|
| [`.github/workflows/build.yml`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/.github/workflows/build.yml) | Compile le plugin dans GitHub Actions |
| [`.github/workflows/network-package.yml`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/.github/workflows/network-package.yml) | Assemble Velocity, Lobby et SMP et génère leurs réglages |
| [`.github/workflows/server-package.yml`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/.github/workflows/server-package.yml) | Produit le pack Paper autonome |
| [`BUILD-PLUGIN.bat`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/BUILD-PLUGIN.bat) | Compile sous Windows et copie le JAR |
| [`CHANGELOG.md`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/CHANGELOG.md) | Historique Markdown |
| [`CHANGELOG.txt`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/CHANGELOG.txt) | Historique texte |
| [`DEMARRER-DASHBOARD-HTTPS.bat`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/DEMARRER-DASHBOARD-HTTPS.bat) | Lance le script HTTPS |
| [`DEMARRER-DASHBOARD-HTTPS.ps1`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/DEMARRER-DASHBOARD-HTTPS.ps1) | Ouvre un tunnel vers le tableau de bord local |
| [`INSTALLER-SAUVEGARDE-HORAIRE.ps1`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/INSTALLER-SAUVEGARDE-HORAIRE.ps1) | Planifie les sauvegardes Windows |
| [`OPTIMISER-16GO.ps1`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/OPTIMISER-16GO.ps1) | Applique le profil mémoire 16 Go |
| [`README.md`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/README.md) | Présentation et procédure de compilation |
| [`SAUVEGARDE-ARRET.ps1`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/SAUVEGARDE-ARRET.ps1) | Sauvegarde liée à l’arrêt |
| [`VERIFIER-SAUVEGARDE.ps1`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/VERIFIER-SAUVEGARDE.ps1) | Contrôle une sauvegarde |
| [`assets/server-icon.png`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/assets/server-icon.png) | Icône copiée sur les trois instances |
| [`docs/ANTICHEAT-PERMISSIONS.md`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/docs/ANTICHEAT-PERMISSIONS.md) | Droits et alertes de l’antitriche |
| [`docs/AUDIT-40-PRIORITAIRES-2026-11-28.md`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/docs/AUDIT-40-PRIORITAIRES-2026-11-28.md) | Revue des priorités de novembre |
| [`docs/AUDIT-ANTI-DUPLICATION.md`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/docs/AUDIT-ANTI-DUPLICATION.md) | Risques de duplication et contrôles |
| [`docs/CONFIGURATION.md`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/docs/CONFIGURATION.md) | Guide des réglages |
| [`docs/EDUCATION-SCHOOL-NETWORK.md`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/docs/EDUCATION-SCHOOL-NETWORK.md) | Connexion Education sur réseau scolaire |
| [`docs/MARCHE-ET-GUIDE-ADMIN.md`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/docs/MARCHE-ET-GUIDE-ADMIN.md) | Marché et administration |
| [`docs/PERFORMANCE-100-JOUEURS.md`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/docs/PERFORMANCE-100-JOUEURS.md) | Réglages pour la cible de 100 joueurs |
| [`docs/PHASE-1-SECURITE.md`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/docs/PHASE-1-SECURITE.md) | Mesures de sécurité de première phase |
| [`docs/PROMPT-IA-VIDEO-LARRY-SMP.md`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/docs/PROMPT-IA-VIDEO-LARRY-SMP.md) | Consignes créatives pour la vidéo |
| [`docs/PROPOSITION-ARBRE-COMPETENCES-CLAN.md`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/docs/PROPOSITION-ARBRE-COMPETENCES-CLAN.md) | Proposition de progression des clans |
| [`docs/PUBLICITE-LARRY-SMP.md`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/docs/PUBLICITE-LARRY-SMP.md) | Texte de présentation publique |
| [`docs/SPAWN-SMP.md`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/docs/SPAWN-SMP.md) | Gestion du point d’apparition |
| [`docs/STATUS.md`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/docs/STATUS.md) | État du projet au moment de la rédaction |
| [`docs/VOIX-OFF-PUBLICITE.md`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/docs/VOIX-OFF-PUBLICITE.md) | Narration promotionnelle |
| [`plugin-source/build.gradle`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/plugin-source/build.gradle) | Définit Java, API Paper, tests et version du JAR |
| [`plugin-source/settings.gradle`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/plugin-source/settings.gradle) | Définit le projet Gradle |
| [`plugin-source/src/main/java/ca/larperscoin/smp/AntiDuplication.java`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/plugin-source/src/main/java/ca/larperscoin/smp/AntiDuplication.java) | Contrôle les opérations susceptibles de dupliquer des objets |
| [`plugin-source/src/main/java/ca/larperscoin/smp/ChatEvents.java`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/plugin-source/src/main/java/ca/larperscoin/smp/ChatEvents.java) | Traite les événements de discussion |
| [`plugin-source/src/main/java/ca/larperscoin/smp/ClanSkills.java`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/plugin-source/src/main/java/ca/larperscoin/smp/ClanSkills.java) | Gère les compétences de clan |
| [`plugin-source/src/main/java/ca/larperscoin/smp/CombatPolicy.java`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/plugin-source/src/main/java/ca/larperscoin/smp/CombatPolicy.java) | Calcule les délais de combat et de déplacement |
| [`plugin-source/src/main/java/ca/larperscoin/smp/GrimAlertHook.java`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/plugin-source/src/main/java/ca/larperscoin/smp/GrimAlertHook.java) | Relie les alertes Grim au plugin |
| [`plugin-source/src/main/java/ca/larperscoin/smp/LarpersAntiCheat.java`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/plugin-source/src/main/java/ca/larperscoin/smp/LarpersAntiCheat.java) | Détections et interventions internes |
| [`plugin-source/src/main/java/ca/larperscoin/smp/LarpersAuth.java`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/plugin-source/src/main/java/ca/larperscoin/smp/LarpersAuth.java) | Gère inscription, connexion et mémorisation par IP |
| [`plugin-source/src/main/java/ca/larperscoin/smp/LarpersCoin.java`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/plugin-source/src/main/java/ca/larperscoin/smp/LarpersCoin.java) | Point d’entrée Paper et initialisation des modules |
| [`plugin-source/src/main/java/ca/larperscoin/smp/LarpersFeatures.java`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/plugin-source/src/main/java/ca/larperscoin/smp/LarpersFeatures.java) | Regroupe boutique, menus et fonctions communautaires |
| [`plugin-source/src/main/java/ca/larperscoin/smp/LarpersWebDashboard.java`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/plugin-source/src/main/java/ca/larperscoin/smp/LarpersWebDashboard.java) | Sert les pages et requêtes du tableau de bord |
| [`plugin-source/src/main/java/ca/larperscoin/smp/LarryLobby.java`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/plugin-source/src/main/java/ca/larperscoin/smp/LarryLobby.java) | Gère l’accueil et la navigation |
| [`plugin-source/src/main/java/ca/larperscoin/smp/LarryModeration.java`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/plugin-source/src/main/java/ca/larperscoin/smp/LarryModeration.java) | Commandes et sanctions de modération |
| [`plugin-source/src/main/java/ca/larperscoin/smp/LarryPersistence.java`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/plugin-source/src/main/java/ca/larperscoin/smp/LarryPersistence.java) | Gère la persistance des données |
| [`plugin-source/src/main/java/ca/larperscoin/smp/LarryServiceData.java`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/plugin-source/src/main/java/ca/larperscoin/smp/LarryServiceData.java) | Données des services du plugin |
| [`plugin-source/src/main/java/ca/larperscoin/smp/LarrySmpSpawn.java`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/plugin-source/src/main/java/ca/larperscoin/smp/LarrySmpSpawn.java) | Gère le point d’apparition du SMP |
| [`plugin-source/src/main/java/ca/larperscoin/smp/LarryTravel.java`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/plugin-source/src/main/java/ca/larperscoin/smp/LarryTravel.java) | Traite les téléportations |
| [`plugin-source/src/main/java/ca/larperscoin/smp/LpcMenuTheme.java`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/plugin-source/src/main/java/ca/larperscoin/smp/LpcMenuTheme.java) | Présentation commune des menus |
| [`plugin-source/src/main/java/ca/larperscoin/smp/MarketPolicy.java`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/plugin-source/src/main/java/ca/larperscoin/smp/MarketPolicy.java) | Calcule et borne les prix du marché |
| [`plugin-source/src/main/java/ca/larperscoin/smp/ModoGroup.java`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/plugin-source/src/main/java/ca/larperscoin/smp/ModoGroup.java) | Gère le groupe de modération |
| [`plugin-source/src/main/java/ca/larperscoin/smp/NetworkQueue.java`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/plugin-source/src/main/java/ca/larperscoin/smp/NetworkQueue.java) | Coordonne les demandes de passage au SMP |
| [`plugin-source/src/main/java/ca/larperscoin/smp/PlayerReceipt.java`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/plugin-source/src/main/java/ca/larperscoin/smp/PlayerReceipt.java) | Représente un reçu de joueur |
| [`plugin-source/src/main/java/ca/larperscoin/smp/RamCommand.java`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/plugin-source/src/main/java/ca/larperscoin/smp/RamCommand.java) | Commande de réglage mémoire |
| [`plugin-source/src/main/java/ca/larperscoin/smp/RecipeEconomy.java`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/plugin-source/src/main/java/ca/larperscoin/smp/RecipeEconomy.java) | Évalue les recettes pour l’économie |
| [`plugin-source/src/main/java/ca/larperscoin/smp/SecureTradeManager.java`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/plugin-source/src/main/java/ca/larperscoin/smp/SecureTradeManager.java) | Coordonne les échanges entre joueurs |
| [`plugin-source/src/main/java/ca/larperscoin/smp/StaffWatch.java`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/plugin-source/src/main/java/ca/larperscoin/smp/StaffWatch.java) | Surveillance par le personnel |
| [`plugin-source/src/main/java/ca/larperscoin/smp/TransactionBudget.java`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/plugin-source/src/main/java/ca/larperscoin/smp/TransactionBudget.java) | Limite les opérations de transaction |
| [`plugin-source/src/main/java/ca/larperscoin/smp/WebInputPolicy.java`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/plugin-source/src/main/java/ca/larperscoin/smp/WebInputPolicy.java) | Valide les entrées du tableau de bord |
| [`plugin-source/src/main/resources/plugin.yml`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/plugin-source/src/main/resources/plugin.yml) | Déclare commandes, dépendances et permissions Paper |
| [`plugin-source/src/test/java/ca/larperscoin/smp/AntiDuplicationTest.java`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/plugin-source/src/test/java/ca/larperscoin/smp/AntiDuplicationTest.java) | Teste les contrôles de duplication |
| [`plugin-source/src/test/java/ca/larperscoin/smp/WebInputPolicyTest.java`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/plugin-source/src/test/java/ca/larperscoin/smp/WebInputPolicyTest.java) | Teste la validation des entrées web |
| [`plugin-source/tools/CONFIGURER-EDU-BEDROCK.ps1`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/plugin-source/tools/CONFIGURER-EDU-BEDROCK.ps1) | Configure le pont Education et Bedrock et les clés |
| [`plugin-source/tools/MAJ-PLUGIN.ps1`](https://github.com/popati1919-sudo/minecraft/blob/ecfa9e1fc2b8035e421fb4e12008b63ef1707202/plugin-source/tools/MAJ-PLUGIN.ps1) | Met à jour le plugin sur une installation existante |

## Configurations

Extraits des modèles intégrés aux workflows. Les variables shell sont résolues lors de la fabrication du ZIP. Les fichiers générés au premier lancement par les plugins tiers et leurs éventuelles modifications locales restent à relever. Ne publier aucune clé, adresse personnelle, base de comptes ou valeur de jeton.

### network-package.yml

#### `$ROOT/SMP/plugins/GrimAC/config.yml`

```text
# Grim continue de détecter et d'envoyer les alertes au dashboard,
# mais ne les imprime plus une par une dans la console Paper.
alerts:
  print-to-console: false
verbose:
  print-to-console: false
```

#### `$ROOT/SMP/plugins/GrimAC/punishments.yml`

```text
Punishments:
  Movement:
    remove-violations-after: 300
    checks:
      - "Simulation"
      - "GroundSpoof"
      - "Timer"
      # TimerLimit désactivé: faux positifs répétitifs observés sur Paper 26.3.
      - "NoFall"
      - "Knockback"
      - "Explosion"
      - "Post"
      - "Vehicle"
      - "NoSlow"
      - "Sprint"
      - "Elytra"
    commands:
      - "1:1 [alert]"
      - "1:1 [log]"
  Combat:
    remove-violations-after: 300
    checks:
      - "Reach"
      - "Hitboxes"
      - "Interact"
      - "Aim"
      - "Killaura"
    commands:
      - "1:1 [alert]"
      - "1:1 [log]"
  Packets:
    remove-violations-after: 300
    checks:
      - "BadPackets"
      - "PacketOrder"
      - "Crash"
      - "Exploit"
      - "TransactionOrder"
    commands:
      - "1:1 [alert]"
      - "1:1 [log]"
  Other:
    remove-violations-after: 300
    checks:
      - "MultiActions"
      - "Place"
      - "Baritone"
      - "Break"
      - "Chat"
      - "Autoclicker"
    commands:
      - "1:1 [alert]"
      - "1:1 [log]"

```

#### `$ROOT/Velocity/velocity.toml`

```text
config-version = "2.7"
bind = "0.0.0.0:25565"
motd = "<gold>Larry SMP Network</gold>"
show-max-players = 100
online-mode = false
force-key-authentication = false
player-info-forwarding-mode = "modern"
forwarding-secret-file = "forwarding.secret"
announce-forge = false
kick-existing-players = false
ping-passthrough = "DISABLED"
sample-players-in-ping = false
enable-player-address-logging = false

[servers]
lobby = "127.0.0.1:25566"
smp = "127.0.0.1:25567"
try = ["lobby"]

[forced-hosts]

[advanced]
compression-threshold = 256
compression-level = -1
login-ratelimit = 5000
connection-timeout = 5000
read-timeout = 30000
haproxy-protocol = false
tcp-fast-open = false
bungee-plugin-message-channel = true
show-ping-requests = false
failover-on-unexpected-server-disconnect = true
announce-proxy-commands = true
log-command-executions = false
log-player-connections = true
accepts-transfers = false
enable-reuse-port = false

[query]
enabled = false
port = 25565
map = "Velocity"
show-plugins = false
```

#### `$ROOT/$SERVER/eula.txt`

```text
# Lire et accepter les conditions: https://aka.ms/MinecraftEULA
eula=false
```

#### `$ROOT/$SERVER/server.properties`

```text
enable-jmx-monitoring=false
enable-query=false
enable-rcon=false
level-name=$([ "$SERVER" = "Lobby" ] && echo larry_auth_void || echo world)
allow-nether=$([ "$SERVER" = "Lobby" ] && echo false || echo true)
gamemode=survival
difficulty=normal
hardcore=false
max-players=$([ "$SERVER" = "Lobby" ] && echo 500 || echo 100)
online-mode=false
enforce-secure-profile=false
pvp=$PVP
server-port=$PORT
server-ip=127.0.0.1
motd=Larry SMP $SERVER
view-distance=$([ "$SERVER" = "Lobby" ] && echo 3 || echo 6)
simulation-distance=$([ "$SERVER" = "Lobby" ] && echo 2 || echo 4)
network-compression-threshold=512
spawn-protection=0
allow-flight=true
white-list=false
```

#### `$ROOT/$SERVER/config/paper-global.yml`

```text
_version: 31
chunk-loading-basic:
  player-max-chunk-generate-rate: 8.0
  player-max-chunk-load-rate: 40.0
  player-max-chunk-send-rate: 40.0
player-auto-save:
  max-per-tick: 10
misc:
  max-joins-per-tick: 3
proxies:
  velocity:
    enabled: true
    online-mode: false
    secret: "$SECRET"
```

#### `$ROOT/SMP/config/paper-world-defaults.yml`

```text
_version: 31
chunks:
  max-auto-save-chunks-per-tick: 12
  delay-chunk-unloads-by: 5s
  prevent-moving-into-unloaded-chunks: true
environment:
  optimize-explosions: true
anticheat:
  anti-xray:
    enabled: true
    engine-mode: 3
    hidden-blocks:
      - copper_ore
      - deepslate_copper_ore
      - raw_copper_block
      - diamond_ore
      - deepslate_diamond_ore
      - gold_ore
      - deepslate_gold_ore
      - iron_ore
      - deepslate_iron_ore
      - raw_iron_block
      - lapis_ore
      - deepslate_lapis_ore
      - redstone_ore
      - deepslate_redstone_ore
    lava-obscures: false
    max-block-height: 64
    replacement-blocks:
      - chest
      - amethyst_block
      - andesite
      - budding_amethyst
      - calcite
      - coal_ore
      - deepslate_coal_ore
      - deepslate
      - diorite
      - dirt
      - emerald_ore
      - deepslate_emerald_ore
      - granite
      - gravel
      - oak_planks
      - smooth_basalt
      - stone
      - tuff
    update-radius: 2
    use-permission: false
```

#### `$ROOT/Lobby/bukkit.yml`

```text
settings:
  allow-end: false
worlds:
  larry_auth_void:
    generator: LarpersCoin:empty
```

#### `$ROOT/Lobby/plugins/LarpersCoin/config.yml`

```text
network:
  auth-only: true
auth:
  proxy-authenticated: false
  remember-ip: true
  connect-to-smp: true
  storage-file: plugins/LarpersCoin/auth.yml
lobby-return-compass:
  enabled: true
  server: smp
server-display:
  name: Larry SMP
  ip: Non configurée
```

#### `$ROOT/SMP/plugins/LarpersCoin/config.yml`

```text
network:
  auth-only: false
auth:
  proxy-authenticated: true
  remember-ip: false
  connect-to-smp: false
  storage-file: ../Lobby/plugins/LarpersCoin/auth.yml
lobby-return-compass:
  enabled: false
server-display:
  name: Larry SMP
  ip: Non configurée
anticheat:
  enabled: true
  education-no-setback: true
  auto-punish:
    enabled: false
web-admin:
  enabled: true
  bind: 127.0.0.1
  port: 8765
```

### server-package.yml

#### `package/LarrySMP-Server-Ready/plugins/GrimAC/config.yml`

```text
# Grim continue de détecter et d'envoyer les alertes au dashboard,
# mais ne les imprime plus une par une dans la console Paper.
alerts:
  print-to-console: false
verbose:
  print-to-console: false
```

#### `package/LarrySMP-Server-Ready/plugins/GrimAC/punishments.yml`

```text
Punishments:
  Movement:
    remove-violations-after: 300
    checks:
      - "Simulation"
      - "GroundSpoof"
      - "Timer"
      # TimerLimit désactivé: faux positifs répétitifs observés sur Paper 26.3.
      - "NoFall"
      - "Knockback"
      - "Explosion"
      - "Post"
      - "Vehicle"
      - "NoSlow"
      - "Sprint"
      - "Elytra"
    commands:
      - "1:1 [alert]"
      - "1:1 [log]"
  Combat:
    remove-violations-after: 300
    checks:
      - "Reach"
      - "Hitboxes"
      - "Interact"
      - "Aim"
      - "Killaura"
    commands:
      - "1:1 [alert]"
      - "1:1 [log]"
  Packets:
    remove-violations-after: 300
    checks:
      - "BadPackets"
      - "PacketOrder"
      - "Crash"
      - "Exploit"
      - "TransactionOrder"
    commands:
      - "1:1 [alert]"
      - "1:1 [log]"
  Other:
    remove-violations-after: 300
    checks:
      - "MultiActions"
      - "Place"
      - "Baritone"
      - "Break"
      - "Chat"
      - "Autoclicker"
    commands:
      - "1:1 [alert]"
      - "1:1 [log]"

```

#### `$ROOT/eula.txt`

```text
# Lis https://aka.ms/MinecraftEULA puis remplace eula=false par eula=true si tu acceptes.
eula=false
```

#### `$ROOT/config/paper-global.yml`

```text
chunk-loading-basic:
  player-max-chunk-generate-rate: 8.0
  player-max-chunk-load-rate: 40.0
  player-max-chunk-send-rate: 40.0
player-auto-save:
  max-per-tick: 10
misc:
  max-joins-per-tick: 3
```

#### `$ROOT/config/paper-world-defaults.yml`

```text
_version: 31
chunks:
  max-auto-save-chunks-per-tick: 12
  delay-chunk-unloads-by: 5s
  prevent-moving-into-unloaded-chunks: true
environment:
  optimize-explosions: true
anticheat:
  anti-xray:
    enabled: true
    engine-mode: 3
    hidden-blocks:
      - copper_ore
      - deepslate_copper_ore
      - raw_copper_block
      - diamond_ore
      - deepslate_diamond_ore
      - gold_ore
      - deepslate_gold_ore
      - iron_ore
      - deepslate_iron_ore
      - raw_iron_block
      - lapis_ore
      - deepslate_lapis_ore
      - redstone_ore
      - deepslate_redstone_ore
    lava-obscures: false
    max-block-height: 64
    replacement-blocks:
      - chest
      - amethyst_block
      - andesite
      - budding_amethyst
      - calcite
      - coal_ore
      - deepslate_coal_ore
      - deepslate
      - diorite
      - dirt
      - emerald_ore
      - deepslate_emerald_ore
      - granite
      - gravel
      - oak_planks
      - smooth_basalt
      - stone
      - tuff
    update-radius: 2
    use-permission: false
```

#### `$ROOT/server.properties`

```text
enable-jmx-monitoring=false
enable-query=false
enable-rcon=false
level-name=world
gamemode=survival
difficulty=normal
hardcore=false
max-players=100
online-mode=false
enforce-secure-profile=false
pvp=true
server-port=25565
server-ip=
motd=Bienvenue sur Larry SMP!
view-distance=6
simulation-distance=4
network-compression-threshold=512
spawn-protection=0
allow-flight=false
white-list=false
enforce-whitelist=false
```

#### `$ROOT/plugins/LarpersCoin/config.yml`

```text
auth:
  proxy-authenticated: false
  remember-ip: false
server-display:
  name: Larry SMP
  ip: Non configurée
anticheat:
  enabled: true
  education-no-setback: true
web-admin:
  enabled: true
  bind: 127.0.0.1
  port: 8765
```

### Clés du plugin

Accès directs à getConfig() avec une chaîne littérale. Le préfixe server-display. est complété dynamiquement. Les réglages absents des modèles peuvent prendre leur valeur dans le code.

| Clé | Source |
|---|---|
| `anticheat.alert-cooldown-seconds` | LarpersAntiCheat.java |
| `anticheat.checks.fly.enabled` | LarpersAntiCheat.java |
| `anticheat.checks.fly.repeated-upward-ticks` | LarpersAntiCheat.java |
| `anticheat.checks.fly.upward-limit-per-tick` | LarpersAntiCheat.java |
| `anticheat.checks.reach.enabled` | LarpersAntiCheat.java |
| `anticheat.checks.reach.max-distance` | LarpersAntiCheat.java |
| `anticheat.checks.speed.enabled` | LarpersAntiCheat.java |
| `anticheat.checks.speed.max-ground-blocks-per-tick` | LarpersAntiCheat.java |
| `anticheat.checks.xray.enabled` | LarpersAntiCheat.java |
| `anticheat.education-no-setback` | LarpersCoin.java |
| `anticheat.enabled` | LarpersAntiCheat.java |
| `anticheat.evidence-limit` | LarpersAntiCheat.java |
| `auth.connect-to-smp` | LarpersAuth.java |
| `auth.password-required-names` | LarpersAuth.java |
| `auth.proxy-authenticated` | LarpersAuth.java |
| `auth.remember-ip` | LarpersAuth.java |
| `auth.storage-file` | LarpersAuth.java |
| `economy.sale-tax-percent` | LarpersCoin.java, LarpersFeatures.java |
| `events.chat-reward` | LarpersFeatures.java |
| `lobby-return-compass.enabled` | LarpersAuth.java |
| `lobby-return-compass.server` | LarpersAuth.java |
| `moderation.mutes-file` | LarryServiceData.java |
| `network.auth-only` | LarpersAuth.java, LarpersCoin.java, LarpersFeatures.java, LarpersWebDashboard.java, LarryTravel.java, StaffWatch.java |
| `security.spawn.enabled` | LarpersCoin.java |
| `security.spawn.radius` | LarpersCoin.java |
| `security.spawn.world` | LarpersCoin.java |
| `server-display.` | LarpersFeatures.java |
| `server-display.ip` | LarpersCoin.java, LarpersFeatures.java |
| `server-display.name` | LarpersCoin.java, LarpersFeatures.java |
| `smp-spawn.enabled` | LarpersCoin.java |
| `smp-spawn.first-arrival` | LarrySmpSpawn.java |
| `smp-spawn.survival-world` | LarpersCoin.java, LarrySmpSpawn.java |
| `web-admin.bind` | LarpersWebDashboard.java |
| `web-admin.enabled` | LarpersWebDashboard.java |
| `web-admin.port` | LarpersWebDashboard.java |
| `web-admin.unrestricted-commands` | LarpersWebDashboard.java |

## Commandes et permissions

Déclarations de plugin.yml. Les droits effectifs dépendent aussi du code et de LuckPerms.

```yaml
name: LarpersCoin
version: 1.0.9
main: ca.larperscoin.smp.LarpersCoin
load: STARTUP
api-version: '26.4.1'
author: Larry SMP
description: "Plugin Larry SMP: économie, clans, quêtes, hôtel des ventes, modération et anti-triche."
softdepend: [floodgate, GrimAC, LuckPerms]
commands:
  holo:
    description: Classement holographique des fortunes
    permission: larpers.admin
    usage: /holo creer | retirer | actualiser
  fakeplayer:
    description: Mannequins temporaires dans le monde et le TAB du SMP
    permission: larpers.admin
    usage: /fakeplayer ajouter <nom> | retirer <nom> | liste | vider
  smp:
    description: Rejoindre la file d’attente du SMP depuis le lobby
    usage: /smp
  spawn:
    description: Rejoindre le village Larry SMP
    usage: /spawn
  setspawn:
    description: Définir le point de spawn du SMP à sa position
    usage: /setspawn
    permission: larpers.admin
  bed:
    description: Retourner à son lit de réapparition valide
    usage: /bed
  helps:
    description: Ouvre le guide des commandes joueur de Larry SMP
    usage: /helps
  ram:
    description: Régler la mémoire maximale de ce serveur Paper au prochain démarrage
    usage: /ram [GiB]
    permission: larpers.admin
  modo:
    aliases: [mode]
    usage: /modo [help]
    description: Entrer ou sortir de la surveillance du SMP
  tp:
    description: Rejoindre un joueur en surveillance
  mute:
    usage: /mute <joueur connecté> [raison]
    permission: larpers.moderate
  unmute:
    usage: /unmute <pseudo>
    permission: larpers.moderate
  banip:
    usage: /banip <joueur ou IP> [raison]
    permission: larpers.admin
  listban:
    usage: /listban [players|ips]
    permission: larpers.admin
  register:
    description: Crée un compte joueur
    usage: /register <motdepasse>
  login:
    description: Connecte un compte joueur
    usage: /login <motdepasse>
  balance:
    description: Affiche ton solde Larry
    aliases: [bal, money]
    usage: /balance [joueur]
  pay:
    description: Envoie des Larry à un joueur
    usage: /pay <joueur> <montant>
  baltop:
    description: Classement des fortunes Larry
    usage: /baltop
  top:
    description: Ouvre le menu des classements Larry
    usage: /top
  history:
    description: Historique des transactions Larry
    usage: /history [joueur]
  bounty:
    description: Menu des primes et placement sur un joueur
    usage: /bounty [list|<joueur> <montant>]
  eco:
    description: Administration des soldes Larry
    usage: /eco <give|take|set> <joueur> <montant>
    permission: larpers.admin
  lottery:
    description: Menu de loterie Larry; démarrage réservé aux administrateurs
    usage: /lottery [menu|buy <1-1000>|start [minutes]|draw]
  clan:
    description: Système de clans
    usage: /clan <create|invite|join|leave|transfer|disband|role|bank|top|allies|level|chest|audit|stats|leaderboard|skills|help>
  quest:
    description: Quêtes quotidiennes
    aliases: [quests]
    usage: /quests [claim|weekly [claim]]
  succes:
    description: Menu des succès et récompenses
    aliases: [success]
    usage: /succes
  check:
    description: Affiche la progression du chunk Overworld actuel
    usage: /check
  admin:
    description: Menu adapté au rôle du staff
    permission: larpers.staff
  rank:
    description: Choisir le grade d’un joueur connecté
    permission: larpers.admin
  vanish:
    description: Invisibilité du staff
    permission: larpers.staff
  invsee:
    description: Voir l'inventaire d'un joueur
    permission: larpers.staff
  freeze:
    description: Immobiliser un joueur
    permission: larpers.staff
  staffchat:
    description: Discussion privée du staff
    permission: larpers.staff
  ah:
    description: Hôtel des ventes avec recherche
    usage: /ah <list|search|sell|buy>
  shop:
    description: Boutique Larry avec achats, ventes et marché dynamique
    usage: /shop [search <objet>|buy <objet> [quantité]|sell [quantité]]
  sell:
    description: Interface de vente et vente totale avec confirmation
    usage: /sell [all]
  ac:
    description: "Détection anti-triche Larry sans sanctions automatiques"
    usage: /ac <status|alerts|info|top|log|reset|reload>
  trade:
    description: Échange sécurisé avec double confirmation
    usage: /trade <joueur> | /trade accept | /trade cancel
permissions:
  larpers.moderate:
    default: op
  larpers.modo:
    default: false
    children:
      larpers.staff: true
      larpers.moderate: true
      larpers.anticheat.mod: true
      larpers.anticheat.use: true
      larpers.anticheat.alerts: true
      grim.alerts: true
  larpers.staff:
    description: Accès aux outils du staff Larry
    default: op
  larpers.anticheat.bypass:
    description: Exempter un joueur de toutes les détections anti-triche
    default: false
  larpers.anticheat.alerts:
    description: Recevoir les alertes anti-triche
    default: op
  larpers.anticheat.use:
    description: Accès aux commandes de consultation anti-triche
    default: op
  larpers.anticheat.mod:
    description: Accès modérateur aux commandes de consultation anti-triche
    default: false
  larpers.admin:
    children:
      larpers.modo: true
    description: Administration complète Larry
    default: op

```

## Mise à jour du dossier

À chaque livraison, comparer les workflows, les modèles générés, les sources Java et plugin.yml avec cette révision. Actualiser l’index et noter séparément les résultats de terrain.

| Date | Révision et builds | Édition et version | Parcours testé | Résultat |
|---|---|---|---|---|
| — | — | — | — | En attente de tests sur serveur |
