# Audit de 40 points prioritaires — 28 novembre 2026

Base : 948bd231cd9d9d17295be2144d5a52f503f27bc2. Le workflow Build Larry SMP 46091999613 est réussi. Audit statique, aucun exploit reproduit ni test de panne en jeu. Critique désigne un risque potentiel d'identité, de données ou d'intégrité économique; haute désigne un défaut important ou conditionnel. Les points ne sont pas 40 exploits confirmés.

## Authentification
1. Contrainte volontaire (pas un bug) — Larry SMP doit accepter Java premium, Java crack, Bedrock et Minecraft Education. Ne pas imposer online-mode=true globalement ni supprimer l'accès crack. Vérifier les quatre parcours de connexion avant toute modification. (network-package.yml:194)
2. Critique — protéger les identités et les comptes dans ce mode mixte : distinguer les identités premium vérifiées, les comptes Java offline avec mot de passe, et les identités Bedrock/Education validées par les passerelles. Empêcher l'usurpation de pseudo et préserver les comptes existants sans supprimer de catégorie de joueurs. (LarpersAuth:213-218,251-255)
3. Critique — disparition de auth.yml traitée comme base vide. Distinguer premier démarrage d'une perte de fichier. (105-111)
4. Haute — sessions existantes conservées lorsque accountsReadable=false. Définir comportement fail closed. (182-200)
5. Haute — callback automatique différé utilise mustReRegister capturé à l'arrivée; vérifier révocation et session au moment de l'exécution. (141-171)
6. Haute — compteurs de verrouillage volatils; prévoir persistance avec expiration. (62-68,244-249)
7. Haute — FileChannel.lock bloquant sur thread serveur. Utiliser un délai borné, I/O hors thread principal. (384-399)
8. Haute — cache mtime/taille insuffisant pour détecter tout remplacement concurrent. Utiliser version ou empreinte sous verrou. (105-111,389)
9. Haute — contrôle des commandes au niveau PlayerCommandPreprocessEvent seulement, plusieurs exécuteurs distincts. Ajouter contrôle métier pour les opérations sensibles. (LarpersAuth:444; LarpersFeatures:onCommand)
10. Haute — contrôle des dégâts directs avant authentification incomplet pour les sources indirectes hors protection lobby. (LarpersAuth:onDamage; LarpersCoin:143-149)

## Transactions
11. Critique — journal corrompu lu avant filtrage du propriétaire, déconnexion de joueurs sans rapport. Index des participants, mise en quarantaine ciblée. (SecureTradeManager:428-442,484-492)
12. Haute — deux handlers de reprise indépendants, ordre des fichiers non trié. Ordonner par séquence durable globale. (423-442,480-492)
13. Critique — reprises LOWEST avant authentification MONITOR; attendre identité vérifiée avant livraison. (SecureTradeManager:423,480; LarpersAuth:421)
14. Critique — reprise parcourt fichiers existants mais ne vérifie pas les commits sans fichier actif ou archive. Réconciliation bilatérale. (SecureTradeManager:378-392,428-431,484-487)
15. Haute — recherche du fichier joueur retourne le premier répertoire existant et non le fichier valide correspondant au monde. Tester les layouts Paper 26.3 et configurables. (363-373)
16. Haute — archives completed et aborted sans politique de rétention/limite disque. (350-353,378-389)
17. Haute — clearCommerceCommit/clearTradeCommit ignorent l'échec de saveData. Marqueurs orphelins et incohérence de reprise. (LarpersCoin:368,392-394)
18. Critique — StaffWatch restaure et archive après saveData sans reçu relu sur disque. Ajouter protocole de reprise vérifié. (StaffWatch:188-194)
19. Critique — aucune barrière globale de transactions pendantes entre commerce, échanges et autres mutations; une erreur de livraison peut nécessiter blocage ciblé jusqu'à reprise. (SecureTradeManager:456-472,494-515)
20. Haute — force du fichier mais pas du répertoire après déplacement, repli non atomique. Risque conditionnel de perte de métadonnées lors d'une coupure. (LarpersCoin:160-178; SecureTradeManager:355-361)

## Économie et clans
21. Critique — création de clan annonce succès malgré échec save(); identifiant bancaire généré en mémoire peut devenir orphelin si une opération économique suit puis redémarrage. (LarpersFeatures:660-664)
22. Critique — transfert de chef/rôle et départ annoncent succès malgré échec save(); autorisations financières peuvent diverger de l'état durable. (686-699,725-732)
23. Haute — dissolution n'efface pas les entrées du registre économique; anciennes identités legacy réutilisables et données orphelines à réconcilier. (160,701-715; LarpersCoin:309-328)
24. Haute — migration coffre ignore les positions au-delà de 54 et les marqueurs gris identifiés par nom; archiver les anomalies au lieu de les éliminer. (162-175)
25. Haute — clic coffre différé ne conserve pas la pile initialement sélectionnée; peut transférer une autre pile si l'état change avant exécution. (188-210,1778-1787)
26. Haute — confirmation de vente d'une pile n'utilise pas de devis/snapshot; lit le contenu actuel du slot. (1986-1990)
27. Haute — choix d'un prix AH utilise l'objet actuellement en main sans snapshot de l'objet montré au début. (447,1979-1984)
28. Haute — modèle de recettes exclut les recettes spéciales, échanges villageois et sous-produits; arbitrages possibles non reproduits. (1595-1632)
29. Haute — compteurs de ventes et historique enregistrés après commit commerce dans fichier différent. Perte de statistiques et prix incorrects après interruption. (1680,1704-1718)
30. Haute — nouveaux reçus de récompenses/claims conservés sans limite; croissance du fichier monétaire et des sauvegardes. (LarpersCoin:289-307)

## Interface et stabilité
31. Haute — lecture des corps HTTP bornée en octets mais sans délai de lecture explicite; trois workers peuvent être occupés par des connexions lentes. (LarpersWebDashboard:113-117,205,315)
32. Haute — effacement des alertes peut s'exécuter après un timeout HTTP, sans annulation. (189-202)
33. Haute — suggestions expirées restent planifiées; longueur de query non bornée par application. (246-291)
34. Haute — token console conservé dans localStorage sans expiration; risque en cas de profil navigateur partagé. (555-558)
35. Haute — handler console enregistre les messages bruts des autres plugins, risque conditionnel de secrets ou commandes sensibles. (118-132)
36. Haute — menus économiques identifiés surtout par titre, pas par InventoryHolder; collision avec des inventaires tiers/customisés. (LarpersFeatures:1960-1990)
37. Haute — ouverture/fermeture des inventaires directement depuis InventoryClickEvent, comportement non garanti par Bukkit. (SecureTradeManager:227-233; LarpersFeatures:1967-1989)
38. Haute — chat de recherche peut traiter un événement déjà annulé; tâches différées sans validation systématique de session/connexion. (LarpersFeatures:2107-2200)
39. Haute — progression des blocs placés persistée avec saveSoon; panne et déplacements de blocs peuvent rendre l'historique incohérent. (1240-1245,1289-1313)
40. Haute — sérialisation YAML entière, fsync, lecture NBT et sauvegarde du joueur synchrones à chaque transfert; risque de lag sévère à charge élevée. (LarpersCoin:160-178; SecureTradeManager:394-409,456-478)

## Validation
Ajouter des tests d'intégration Paper pour identité premium/offline, authentification avant reprise, crash après chaque frontière de commit, journal manquant/corrompu, coffre et permissions, charge et latence des sauvegardes et du dashboard. Les tests unitaires précédents ne couvrent pas ces scénarios. Aucun fichier Java modifié lors de cet audit.


## Suivi des correctifs — profil 100 joueurs

Les changements sont implémentés sur main; les validations de compilation ne prouvent pas la résistance aux pannes réelles. Le point 1 est une contrainte et non un défaut.

| Point | État de l'implémentation |
|---|---|
| 1 | Mode mixte conservé, vérification du package réseau |
| 2 | Liaison UUID existante préservée; authentification premium sélective au proxy et protection de la première inscription restent à concevoir/tester |
| 3–5 | Base manquante ou illisible bloquée, version de révocation revalidée, ticket de transfert associé à la version |
| 6 | Verrouillage après cinq échecs sauvegardé; compteurs partiels encore en mémoire |
| 7–8 | tryLock non bloquant, comparaison SHA-256; lectures/écritures disque encore synchrones |
| 9–10 | Contrôles métier des commandes principales et du modo, dégâts projectiles; vérifier tous les autres exécuteurs et sources indirectes |
| 11–14 | Participants indexés dans le registre, reprise après login, ordre global, détection de journal manquant et réconciliation archive; anciens journaux sans participants peuvent encore bloquer plus largement |
| 15 | Recherche du fichier existant; tester la sélection du bon monde avec les layouts réels |
| 16–17 | Archives terminées/annulées sans commit conservées 90 jours; rollback en cas d'échec de suppression du marqueur |
| 18–19 | Reçu modo vérifié dans le fichier joueur, récupération après connexion vérifiée et garde des opérations économiques pendantes; tester les interactions avec les plugins tiers |
| 20 | Persistance du fichier conservée; fsync du répertoire et garanties multiplateformes restent à approfondir |
| 21–22 | Rollback des mutations de clan si save échoue |
| 23 | Données vides orphelines encore conservées; nettoyage/migration à prévoir |
| 24 | Migration refusée si plus de 54 positions; cas des anciens marqueurs à réconcilier |
| 25–27 | Pile et devis validés, actions de vente différées |
| 28 | Arbitrages complexes non exhaustifs; tests de recettes spéciales à ajouter |
| 29–30 | Statistiques du marché séparées, politique de rétention des reçus de récompenses encore à concevoir |
| 31–35 | Délai HTTP configuré, effacement/suggestions annulables, token non persistant, filtrage des logs sensibles; tester reverse proxy et format des logs tiers |
| 36–38 | InventoryHolder pour menus Larry, actions de transaction différées et vérification session chat; autres ouvertures de menu à auditer |
| 39 | Historique blocs et pistons reste à fiabiliser; sauvegarde de progression coalescée pour charge, fenêtre de perte en cas d'arrêt brutal à tester |
| 40 | Budget d'admission pour limiter les écritures lourdes, cache TAB, réglages Paper; migration complète des I/O économiques hors thread principal reste à réaliser |

### Validation performance
Voir [PERFORMANCE-100-JOUEURS.md](PERFORMANCE-100-JOUEURS.md). La suite de régression inclut 100 demandeurs de transaction simultanés, mais ce n'est pas un test avec 100 clients Minecraft connectés. Tester les quatre modes de connexion et les scénarios de crash avant mise en production.
