# VitaminMCP — tests automatisés Larry SMP

VitaminMCP ajoute un endpoint MCP au serveur Paper/Purpur pour qu'un agent compatible MCP puisse inspecter le serveur réel et, lorsque le protocole le permet, piloter de vrais bots Minecraft.

## Intégration Larry SMP

- Version intégrée au package réseau : **3.2.3**.
- JAR installé uniquement sur le backend **SMP** (`SMP/plugins/VitaminMCP.jar`), pas sur Velocity ni sur le Lobby.
- Source officielle : https://github.com/Backas03/VitaminMCP
- Release épinglée : https://github.com/Backas03/VitaminMCP/releases/tag/3.2.3
- SHA-256 attendu du JAR : `8d3d687d50cb89adda0cbd421d08e5c0f1ba29e1b66cafe9b5c971dea50beddc`.

Le workflow GitHub Actions télécharge le JAR depuis la release officielle et vérifie son SHA-256 avant de l'inclure dans le ZIP réseau.

## Compatibilité à connaître

Pour Paper 26.3, la version 3.2.3 permet à l'agent de se connecter et d'utiliser les fonctions d'inspection (informations serveur, plugins, commandes, permissions, état, événements, logs et exceptions). **Les bots Minecraft ne peuvent pas encore rejoindre les serveurs 26.2/26.3** avec le runner actuel. Ne pas déclarer les tests de gameplay par bots comme réussis tant que VitaminMCP n'annonce pas explicitement cette compatibilité.

Matrice officielle : https://github.com/Backas03/VitaminMCP#version-support et suivi du blocage bots : https://github.com/Backas03/VitaminMCP/issues/4.

## Installation du client MCP (sur le PC qui exécute Codex)

Le JAR est fourni dans le ZIP réseau. Pour installer le client MCP sur le PC qui exécute Codex, ouvrir PowerShell dans le dossier du projet et lancer :

```powershell
codex mcp add vitaminmcp -- npx -y vitaminmcp@3.2.3
```

Node.js et npm/npx doivent être installés. Redémarrer Codex ou recharger ses serveurs MCP après l'ajout. Cette commande configure le client Codex local : elle ne peut pas être exécutée par le workflow GitHub Actions à la place de l'utilisateur.

Si Codex et le serveur Minecraft sont sur deux machines différentes, suivre la documentation officielle VitaminMCP pour la configuration distante. Ne pas exposer l'endpoint MCP à Internet sans tunnel sécurisé et authentification.

## Première connexion

1. Arrêter proprement le SMP.
2. Installer/mettre à jour le JAR via le ZIP réseau généré par GitHub Actions.
3. Redémarrer le SMP et vérifier `SMP/logs/latest.log` pour confirmer le chargement de VitaminMCP.
4. Configurer le client MCP sur la machine qui peut joindre l'endpoint du serveur.
5. Dans Codex, demander d'abord une inspection en lecture seule : `server_info`, `logs_query`, `exceptions_recent`, `state_query` et `events_summary`.
6. Faire les tests de commandes ou les actions modifiant le monde uniquement sur une sauvegarde ou un serveur de test, après confirmation.

## Sécurité

- Garder le secret/token MCP privé; ne jamais le committer dans Git, un fichier de configuration public, Discord ou un rapport.
- Garder l'endpoint limité à l'interface locale par défaut quand l'agent tourne sur la même machine.
- Ne pas ouvrir le port MCP sur le routeur et ne pas le publier via le dashboard public.
- Les commandes exécutées via MCP peuvent disposer des privilèges console. Commencer en lecture seule et demander confirmation avant toute action destructive ou persistante.
- Ne jamais lancer de test de charge ou de scénario de combat sur le serveur de production sans fenêtre de maintenance et sauvegarde vérifiée.

## Portée actuelle des tests Larry SMP

| Domaine | Disponible sur Paper 26.3 |
|---|---|
| Informations Paper, TPS, joueurs, plugins | Oui |
| Logs, exceptions et événements Bukkit | Oui |
| État des joueurs, permissions, blocs et inventaires | Oui |
| Commandes console/joueur | Oui, avec prudence |
| Bots réels qui se connectent et jouent | **Non, runner 26.3 non compatible** |
| Tests réels Java/Bedrock/Education | À valider séparément; VitaminMCP ne remplace pas les clients Geyser/EduGeyser |

VitaminMCP ne prouve pas à lui seul la compatibilité Bedrock ou Education. Ces connexions doivent être testées avec de vrais clients correspondants.