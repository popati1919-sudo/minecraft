# Larry SMP — port Education Java 26.4.1 (expérimental)

Ne pas installer sur le serveur principal. Branche isolée; le réseau Paper 26.3, les mondes, comptes et clés existants ne sont pas modifiés.

## Sources et modifications

- EduGeyser et EduFloodgate : commits épinglés dans upstream.env; les sources MIT sont récupérées et leurs licences conservées.
- EduFloodgate : reprise ciblée du correctif officiel Floodgate [822957f](https://github.com/GeyserMC/Floodgate/commit/822957f856c8321a8dd53c6a2902db9b17286a31) (renommage de méthode de connexion et configuration proxy Paper 26.4). Crédit GeyserMC/Floodgate. La version de la dépendance common est alignée sur le module Education compilé localement.
- EduGeyser : intégration initiale de la branche expérimentale [Geyser #7018](https://github.com/GeyserMC/Geyser/pull/7018), épinglée au commit du 21 décembre. Ce n'est PAS une simple modification du numéro de protocole. Si Git détecte des conflits, le workflow archive la liste et le diff; aucune résolution automatique qui supprimerait le support Education.
- Deux jobs indépendants : floodgate (correctif Paper 26.4 + EduGeyser Java 26.3 de référence, **pas natif 26.4**) et native (tentative de fusion complète du protocole 26.4.1). Aucun déploiement ni release automatique.

## Critères de validation avant toute migration

1. Compilation Java 25/27 et tests du core; résolution manuelle des conflits Geyser, des dépendances MCProtocolLib, des mappings et de la compression. Vérifier que le code Education reste présent et fonctionnel après fusion.
2. Lancer sur une copie vierge Paper 26.4.1 + Velocity, avec forwarding moderne et EduFloodgate sur le proxy et les backends. Pour le job floodgate, un test avec ViaBackwards est seulement une piste expérimentale.
3. Essais réels Java, Bedrock 26.71 et Education 26.34 avec authentification normale; vérifier les UUID stables, préfixes, transfert Lobby/SMP, skins, inventaires, blocs, entités, reconnexion. Ne jamais neutraliser les vérifications d'identité.
4. Tester GrimAC, ViaVersion/ViaBackwards, WorldEdit/WorldGuard et Larry SMP séparément. Aucun succès de compilation ne prouve la compatibilité en jeu.
5. Ne jamais déployer sur la production sans validation et sauvegarde complète.
