# Village naturel Larry SMP

Le générateur crée le monde séparé `larry_spawn_v1` au démarrage du SMP. Le monde Lobby et le monde survie existant ne sont pas modifiés par la construction. Les nouveaux joueurs authentifiés sont invités au village, `/spawn` permet de le rejoindre, `/survie` de retourner à la position d'origine si elle est sûre ou au spawn du monde de survie. Les téléportations manuelles attendent cinq secondes et sont annulées en cas de déplacement ou dégâts en survie.

Dimensions : bordure de 176 blocs, place circulaire de 42 blocs, six maisons, quatre stands, arbres, bassins, ponts, cascades et logo. La construction est procédurale et inspirée des illustrations, pas une conversion exacte des pixels. Tester le rendu dans Paper et les quatre parcours de connexion avant production. Le monde généré peut occuper de l'espace supplémentaire après installation, mais pas dans le ZIP.

Configuration du SMP : `smp-spawn.enabled` (true), `smp-spawn.first-arrival` (true), `smp-spawn.survival-world` (world). Ne pas supprimer le monde si des joueurs y sont connectés ou y ont sauvegardé leur position. Sauvegarder le réseau avant mise à jour.
