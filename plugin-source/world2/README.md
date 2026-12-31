# LarryWorld2

Plugin Paper independant pour le serveur Larry SMP. Il cree automatiquement un monde normal nomme `world2`, sans modifier le monde principal.

## Acces et commandes

- Acces reserve au groupe LuckPerms `owner` (et permission technique `larryworld2.admin`).
- `/world2` ou `/w2` : teleporter au spawn de World2.
- `/world2 spawn` : revenir au spawn de World2.
- `/world2 main` : revenir au spawn du monde principal `world`.
- `/world2 setspawn` : definir le spawn de World2 depuis sa position actuelle.
- `/world2 info` : afficher les informations du monde.

Les autres joueurs sont bloques a l'entree de World2, y compris par teleportation venant d'autres plugins. Le monde n'a pas de protection de construction ajoutee par ce plugin : le OWNER peut construire et modifier librement. Les autres protections globales installees sur le serveur restent toutefois actives.

## Inventaires

Les inventaires, armures, main secondaire et experience sont sauvegardes separement par monde dans `plugins/LarryWorld2/inventories/`. Le plugin ne supprime pas les donnees des joueurs ni le monde lors de sa desactivation.

## Compilation

Depuis le dossier `plugin-source/world2`, executer `gradle build`. Le JAR est genere dans `build/libs/LarryWorld2-1.0.0.jar`. Copier ce JAR dans le dossier `plugins` du serveur Paper SMP, avec LuckPerms deja installe.
