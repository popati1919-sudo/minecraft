# Village naturel Larry SMP

Le village est construit directement dans l'Overworld du SMP (par défaut `world`). Aucun monde supplémentaire n'est créé. Le générateur recherche une zone de chunks jamais générés dans un rayon de 512 à 2048 blocs autour de l'ancien spawn. Si aucun site sûr n'est disponible, il refuse de construire. Les bâtiments existants ne doivent pas être écrasés.

La construction progressive réserve une zone de 209 × 209 blocs comprenant le village et une transition vers le terrain naturel. Après installation, le point de spawn du monde est déplacé dans la place centrale. Les quatre chemins permettent de quitter la zone protégée à pied. Aucune bordure mondiale ni règle globale de survie n'est modifiée.

`/spawn` téléporte vers la place après cinq secondes immobile. Les nouveaux joueurs authentifiés y arrivent automatiquement lorsque le village est prêt. La commande de retour séparée a été retirée.

Le fichier `smp-village-overworld.properties` garde la zone réservée et l'état de construction. Ne pas le supprimer ou modifier pendant la génération. Sauvegarder avant mise à jour. L'ancien monde `larry_spawn_v1`, si présent, n'est pas supprimé automatiquement. Tester les anciens joueurs qui s'y trouvaient avant la migration.

Configuration : `smp-spawn.enabled` (true), `smp-spawn.first-arrival` (true), `smp-spawn.survival-world` (world). Vérifier en jeu le rendu, les sorties, les protections et le temps de génération avant ouverture.
