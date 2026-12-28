# Village Larry SMP · révision 3

La génération est désactivée au démarrage, y compris sur un monde neuf. Le point du monde reste disponible si le sol et le dégagement sont sûrs.

Dans le monde principal du SMP, un administrateur authentifié avec `larpers.admin` peut utiliser `/setspawn village`. La commande recherche automatiquement un emplacement, elle ne construit pas aux pieds du joueur. Une réservation existante ou un point manuel empêche toute nouvelle construction. Ne supprimez jamais les fichiers de réservation.

Le plugin examine au maximum 24 sites vierges par essai. Les petites irrégularités sont tolérées hors du centre et des quatre sorties. La zone de contrôle comprend une marge de 16 blocs pour éviter les terrains déjà générés. Le plugin vérifie le point d’arrivée avant de déplacer le spawn. En cas d’échec de la recherche, le point précédent reste en place.

Attendez « Village SMP terminé », puis testez `/spawn`. La commande `/setspawn` sans argument déplace uniquement le point de réapparition. Sauvegardez le monde et les données du plugin avant toute mise à jour. Une construction interrompue reste réservée et ne reprend pas automatiquement.
