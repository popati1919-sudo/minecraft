# Marché dynamique et guide administrateur

## Prix après 6 heures sans achat
- Par défaut, les prix d'achat et de vente de chaque famille de ressources augmentent de 1 % après six heures sans achat confirmé.
- Un achat réussi réinitialise le délai pour la famille (par exemple lingot, bloc, pépite). Le dernier achat est sauvegardé dans le même commit économique que le paiement.
- Les hausses sont composées : 1,0000 → 1,0100 → 1,0201 Larry. Vérification toutes les 15 secondes. Après un arrêt prolongé, une seule hausse est appliquée à la reprise, sans rattrapage de toutes les périodes hors ligne.
- Prix minimum 0,01 Larry net à la vente et à l'achat; quatre décimales. Plafond préventif de 1 000 000 Larry pour les prix unitaires de base lors d'une hausse. Les plafonds anti-arbitrage et les équivalences de ressources continuent à s'appliquer; ils peuvent limiter la hausse effective de vente.
- Les ventes massives déclenchent toujours les baisses immédiates. Le recalcul général conserve les hausses précédentes pour les ressources sans ventes.

## Commandes (admin/owner avec permission larpers.admin, ou console)
- `/admin market` : taux actuel.
- `/admin market increase 1` : hausse de 1 %.
- `/admin market increase 2.5` : hausse de 2,5 %.
- `/admin market increase 0` : désactive la hausse automatique.
- Taux autorisé : 0 à 100 %, quatre décimales. Sauvegarde dans features.yml et annulation si l'écriture échoue.

## Livre
`/admin help` ouvre le guide écrit de 11 pages sur le SMP (menu admin, marché, économie, boutique/primes, événements, comptes/grades, surveillance, modération, IP/anti-triche, RAM/dashboard, file/sauvegardes). La console reçoit les mêmes pages en texte. Les modos utilisent `/modo help`.

## Validation
Tests unitaires de délai, achat, hausse composée, plancher, taux et plafond. À vérifier sur une instance Paper : ouverture du livre (Java, Bedrock, Education), permissions, reprise de la base après arrêt, achat d'une ressource liée, et interaction avec les baisses massives.
