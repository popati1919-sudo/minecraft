# Phase 1 — Sécurité avant ouverture
Audit complémentaire du 7 décembre 2026. Ne constitue pas une certification de production.

## Corrections
- Exemption complète Grim uniquement pour un joueur + identifié par Floodgate.
- Suppression du préfixe VIP hérité.
- Retrait des permissions vanilla de sanctions du rôle modo; banip/listban réservés aux admins. Vérifier aussi les permissions historiques dans LuckPerms (y compris héritage et wildcard).
- Reset auth conserve l'UUID. Un ancien compte sans UUID doit être vérifié manuellement avant reset. IP auto-login désactivé pour les privilèges détectés dans le Lobby et les noms configurés dans auth.password-required-names (inclut 12felix122 par défaut; ajouter tous les admins/modos).
- Sauvegarde intégrale hors ligne avec manifeste SHA256.

## Sauvegarde et restauration
1. Bloquer les nouvelles connexions, arrêter proprement les trois JVM via leur console stop.
2. Depuis PowerShell : `powershell -NoProfile -File .\SAUVEGARDE-ARRET.ps1 -ServerRoot "D:\LarrySMP-Network" -BackupRoot "E:\LarryBackups"` (adapter les chemins).
3. Ne pas redémarrer avant la fin. Stocker les copies et les secrets sur un disque privé, idéalement chiffré. Prévoir une seconde copie isolée, au minimum quotidienne et avant chaque mise à jour.
4. Restaurer une copie dans un dossier isolé, comparer tous les fichiers avec le manifeste, ne jamais écraser le serveur courant sans en faire une nouvelle copie. N'exposer aucun port de ce serveur de test.
5. Après démarrage vérifier soldes, inventaires, coffres, AH, clans, données auth et journaux pendants. Le script ne planifie ni arrêt ni sauvegarde automatique. INSTALLER-SAUVEGARDE-HORAIRE.ps1 installe une tâche horaire hors ligne facultative; si une JVM tourne elle échoue volontairement, donc elle ne remplace pas un snapshot cohérent à chaud.

## Tests bloquants
- Java premium, offline, Bedrock, Education : inscription, login, reconnexion, reset, changement IP, transfert Lobby/SMP. Tester même nom de compte et refus d'un UUID différent. Le proxy est offline en mode mixte : la possession d'un compte premium n'est pas prouvée par son UUID offline. Réserver et provisionner les identités staff hors ouverture, et choisir une authentification premium sélective avant de promettre une vérification Microsoft.
- Vérifier qu'un joueur non authentifié ne peut utiliser aucun menu, transférer ou récupérer une transaction. Tester un compte admin/membre staff dont les permissions sont sur SMP mais pas Lobby : utiliser password-required-names sur le Lobby.
- Tester tout alias/namespaced command et les permissions héritées; aucun modo ne doit avoir OP, wildcard ou permission console. Vérifier que le journal modo ne fuit pas les coordonnées. Tester les commandes de modération nécessaires avant production.
- Vérifier ports 25566/25567 et 8765 privés, secret forwarding unique, tunnel admin avec authentification supplémentaire, secrets et webhook privés. Vérifier règles routeur/pare-feu et protection anti-DDoS auprès de l'hébergeur.
- Rejouer trade, shop, AH, coffre, récompenses, loterie et primes avec deux comptes, arrêt brutal à chaque frontière de commit uniquement sur copie isolée. Comparer quantité totale/solde et vérifier reprise idempotente. Contrôler recettes spéciales et ventes.
- Vérifier YAML corrompu/manquant, journaux absents et erreurs disque. Ne jamais supprimer un journal pendant un incident.
- Voir AUDIT-ANTI-DUPLICATION.md et AUDIT-40-PRIORITAIRES-2026-11-28.md : garanties de panne, arbitrages et latence restent à valider.
- Tester sauvegarde et restauration sur Windows, espace disque, accès privé et rétention.
- Protéger seulement le spawn via WorldGuard, sans ajouter de claims joueurs.

## Critère GO/NO GO
NO GO tant que les tests critiques d'identité, permissions, conservation des biens et restauration ne sont pas exécutés et réussis. CI verte = compilation/tests existants, pas preuve de sécurité du réseau réel.

## Audit des injections — 7 décembre 2026
- Les 23 fichiers Java de production et build.gradle ont été examinés pour les références JDBC et SQL usuelles; aucune requête directe détectée. Le contrôle CI refuse les introductions détectables de JDBC/SQL direct jusqu'à revue. Ce contrôle n'est pas une preuve exhaustive et ne couvre pas les plugins tiers (LuckPerms/H2 notamment).
- Les identifiants de clans pour join/allies sont limités aux lettres, chiffres et underscores (3–16 caractères) avant accès YAML.
- Les commandes du dashboard refusent les caractères de contrôle et de format invisibles; le token reste indispensable, la console est volontairement privilégiée.
- Dashboard sur loopback seulement, protection contre framing, filtrage renforcé des logs; accès distant recommandé derrière Cloudflare Access ou VPN.
- Protection intégrée du spawn (rayon par défaut 32) contre construction, explosions, PvP, pistons et fluides; configurer également WorldGuard selon la carte pour les interactions indirectes.
- Les sauvegardes hors ligne et leur vérification SHA256 sont incluses dans le pack réseau; tester le planificateur et la restauration sur Windows avant ouverture.
- Les tests de panne réels, sauvegardes à chaud et protection DDoS de l'hébergeur restent des prérequis non validés.
