# Larry SMP – Education vers Discord

Arrêter le réseau avant installation. Extraire Larry-MAJ, copier Velocity/plugins/EduDiscord.jar uniquement dans Velocity/plugins. Mettre à jour LarryEdition.jar dans Velocity/plugins et BedrockProxy/plugins et LarpersCoin.jar dans Lobby/plugins et SMP/plugins pour activer ARRETER-TOUT.bat. Placer le BAT et le PS1 à côté de start.bat. Ne pas remplacer les données existantes. Utiliser start.bat pour que les quatre processus portent les marqueurs Larry. Le BAT attend les sauvegardes, sans fermer les autres JVM ni les terminaux laissés ouverts par cmd /k. Vérifier les consoles si un serveur a été lancé manuellement.

Le premier lancement crée Velocity/plugins/edudiscord/config.yml et education-icons. Dans Discord, paramètres du salon privé de l'organisation, Intégrations, Webhooks, créer un webhook et copier son URL uniquement dans webhook-url entre guillemets doubles. Garder le format fourni (une clé par ligne, sans commentaire en fin de ligne). Ne jamais partager ce fichier ni le mettre dans Git. Le logo local Velocity/server-icon.png est utilisé sauf si server-logo-url est fourni.

Dans la console Velocity utiliser edu joincode add pour chaque organisation sans code actif et suivre la connexion Microsoft en privé. Ne jamais transmettre les codes d'authentification. L'ID de connexion seul ne suffit pas. Les codes de quatre symboles seulement sont acceptés. Tous les messages vont dans le même salon, un par organisation, sans afficher le nom du compte. Limiter l'accès à ce salon.

Copier les 18 textures PNG originales transparentes locales (non incluses) dans education-icons ou le dossier icon-folder. Ordre de la grille, de gauche à droite puis de haut en bas, indices 0 à 17 de DiscoveryClient :

    Book.png Balloon.png Rail.png Alex.png Cookie.png Fish.png
    Agent.png Cake.png Pickaxe.png WaterBucket.png Steve.png Apple.png
    Carrot.png Panda.png Sign.png Potion.png Map.png Llama.png

Vérifier visuellement les noms. Le plugin contrôle les fichiers et leur décodage, pas leur authenticité. Il ne lit pas les jetons Microsoft. Adaptateur en lecture seule pour EduGeyser v2.28.0-edu, extension edu 3.7.0. Vérifier à nouveau après un changement de version.

Console sans barre ou permission larrysmp.edudiscord.admin dans Velocity :
- /edudiscord reload recharge les réglages
- /edudiscord test vérifie les 18 PNG et le webhook sans publier
- /edudiscord status affiche le dernier résultat
- /edudiscord update force le rafraîchissement
- /edudiscord recreate supprime puis republie les messages des codes actifs, leurs identifiants changent

Sauvegarder messages.properties avec le serveur, ne pas le supprimer. Une seule instance doit gérer le webhook. Si un POST est interrompu sans réponse certaine, vérifier le salon puis utiliser uniquement en console edudiscord recover REFERENCE ID_MESSAGE ou edudiscord recover REFERENCE absent après avoir confirmé son absence. La référence est indiquée dans le journal. En cas de changement de webhook, retirer manuellement les anciens messages puis archiver le fichier d'état serveur arrêté. Les codes inactifs conservent le dernier message. Un symbole manquant laisse intact le message concerné.
