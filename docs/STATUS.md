# État du projet Larry SMP 26.4.1

Dernière mise à jour: 2026-12-28 — branche `larry-corrections`, version 1.1.2.

## Cible et paquets
- [x] Paper 26.4.1 (canal stable si disponible, sinon bêta 26.4.1) pour les serveurs Lobby et SMP.
- [x] Java 25 et Gradle 9.2.1.
- [x] Build GitHub Actions du plugin Paper 26.4.1 réussi sur la branche de correction.
- [x] Paquet serveur autonome `LarrySMP-Server-Ready` généré avec Paper 26.4.1, LarpersCoin, LuckPerms, EduGeyser/EduFloodgate, ViaVersion/ViaBackwards et GrimAC sélectionné pour 26.4.1.
- [x] Configuration Education testée par le workflow Windows.
- [ ] Paquet réseau Velocity + Lobby + SMP: workflow en cours de génération.
- [ ] Validation de connexion et gameplay avec Java, Bedrock et Minecraft Education sur un serveur de test réel.

## Fonctions présentes sur `larry-corrections`
- [x] Économie Larry persistante, paiements, classements, historique, primes, loterie et administration.
- [x] Boutique, hôtel des ventes, échanges, clans, coffre partagé, quêtes et menus GUI.
- [x] Anti-triche et outils de modération.
- [x] `/fakeplayer` (`/fakeplayers`): mannequins persistants, affichage TAB, sauvegarde des positions et santé, inventaires individuels et commandes de gestion.
- [x] `/holo`: création, retrait et actualisation des hologrammes de classement; le texte est modifié seulement lorsqu'il change.
- [x] Suggestions TAB contextuelles et suggestions de bots/hologrammes.
- [x] Soldes Larry affichés en nombres entiers; précision interne et données persistées conservées.
- [x] Dashboard web avec console, données de serveur et suggestions de commandes; un panneau graphique de gestion des bots reste à ajouter.

## Restant à tester ou développer
- [ ] Pack de ressources Bedrock/Education spécifique: aucun pack dédié n'est encore intégré au dépôt.
- [ ] Panneau graphique du dashboard pour créer, déplacer et retirer les faux joueurs.
- [ ] Essais en jeu de `/fakeplayer`, `/holo`, inventaires, économie et TAB.
- [ ] Validation Java premium, Java non premium, Bedrock et Education sur le réseau réel.
- [ ] Calibrage de l'anti-triche sur des connexions avec latence variable.
- [ ] Vérifier les prix et la blacklist finale de tous les articles rares/admin dans la boutique avant l'ouverture publique.

## Préservation des données
Les workflows construisent des paquets neufs; ils ne démarrent aucun serveur et ne modifient pas les mondes ni les données de joueurs existantes. Avant de remplacer un dossier serveur déjà utilisé, arrêter le serveur et sauvegarder intégralement `world*`, `plugins/LarpersCoin/`, `plugins/LuckPerms/`, `plugins/EduFloodgate/`, `plugins/Geyser/` et les fichiers de configuration. Copier le nouveau `paper.jar` et les JAR validés, sans écraser les dossiers de données.

## Hors périmètre
- Aucun claim ni protection de terrain.
- Aucun système VIP.
- Ne pas remplacer les commandes vanilla ni les sélecteurs vanilla.
- Les backends Paper du réseau doivent rester privés derrière Velocity.
