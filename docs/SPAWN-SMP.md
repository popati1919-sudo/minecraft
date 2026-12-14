# Village naturel Larry SMP

Le village est construit directement dans l'Overworld du SMP (par défaut `world`). Aucun monde supplémentaire n'est créé. Le générateur recherche une zone de chunks jamais générés dans un rayon de 512 à 2048 blocs autour de l'ancien spawn. Si aucun site sûr n'est disponible, il refuse de construire. Les bâtiments existants ne doivent pas être écrasés.

La construction progressive réserve une zone de 209 × 209 blocs comprenant le village et une transition vers le terrain naturel. Après installation, le point de spawn du monde est déplacé dans la place centrale. Les quatre chemins permettent de quitter la zone protégée à pied. Aucune bordure mondiale ni règle globale de survie n'est modifiée.

`/spawn` téléporte vers la place après cinq secondes immobile. Les nouveaux joueurs authentifiés y arrivent automatiquement lorsque le village est prêt. La commande de retour séparée a été retirée.

Le fichier `smp-village-overworld.properties` garde la zone réservée et l'état de construction. Ne pas le supprimer ou modifier pendant la génération. Sauvegarder avant mise à jour. L'ancien monde `larry_spawn_v1`, si présent, n'est pas supprimé automatiquement. Tester les anciens joueurs qui s'y trouvaient avant la migration.

Configuration : `smp-spawn.enabled` (true), `smp-spawn.first-arrival` (true), `smp-spawn.survival-world` (world). Vérifier en jeu le rendu, les sorties, les protections et le temps de génération avant ouverture.

## Révision 2 — réparation du terrain
À la mise à jour, la zone déjà réservée est reconstruite automatiquement sur place (y compris les bâtiments du village). Sauvegarder le SMP avant installation : les modifications manuelles dans cette zone peuvent être remplacées. Aucun bloc n'est modifié au-delà de la zone réservée. La construction se met en pause si un joueur est dans la zone ; laisser le SMP vide pendant les travaux et surveiller la console jusqu'au message de fin. Les sorties utilisent des pentes vers le terrain naturel, des accotements plus larges et des entrées ouvertes. Un dénivelé extrême au bord peut encore nécessiter une retouche manuelle.

Le lobby d'authentification utilise désormais un monde void dédié `larry_auth_void` sans aucun bloc ni plateforme. Le vol reste activé. L'ancien monde du lobby est conservé.

## Conservation permanente du spawn
Le générateur ne reconstruit jamais un village existant, terminé ou non, lors d'une mise à jour, même si une ancienne configuration autorisait la reprise. Les retouches manuelles sont conservées dans les chunks du monde. Une réservation terminée est dupliquée dans le monde et le dossier du plugin; si les deux fichiers manquent sur un serveur existant, aucune génération n'est lancée. La création automatique est réservée à une première installation sans monde ni données antérieures. Utiliser `MAJ-PLUGIN.ps1` hors ligne pour sauvegarder tout le réseau, puis remplacer uniquement les JAR.
