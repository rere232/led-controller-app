# Questions ouvertes

Exigences ambiguës rencontrées pendant le développement. Pour chacune, l'option la plus simple a été retenue ; à confirmer ou corriger.

## Lot 0 — Fondations (7 décembre 2026)

1. **Quel lot implémenter ?** La consigne disait « lot N » sans numéro.
   → Lot 0 retenu : rien n'était encore fait (pas de wrapper, pas de catalog, pas de tests) et le cahier des charges exige le découpage en couches « avant toute nouvelle fonction ».

2. **Textes en dur pendant le lot 0.** La règle de travail interdit tout texte en dur dans l'UI, alors que l'extraction des chaînes est prévue au lot 1.
   → Tous les textes existants sont passés en ressources (`values/` en anglais, `values-fr/`), y compris les noms des 22 effets et des 4 effets maison. Reste pour le lot 1 : sélecteur de langue, `locales_config.xml`, pluriels.

3. **`protocol` : module Gradle séparé ou simple package ?**
   → Simple package `fr.ledlibre.protocol` dans `:app`, sans aucun import Android et testé en JVM pur. Un module `:protocol` (plugin Kotlin JVM) garantirait la séparation à la compilation ; à faire si le besoin se confirme.

4. **Où stocker les favoris ?** Le cahier des charges cite DataStore et Room sans répartir les données.
   → Réglages et favoris dans DataStore, au format de la v1 (`"h,s;h,s"`), ce qui rend la migration triviale. Room ne contient que la table `devices` (appareils déjà connectés). Les favoris nommés et réordonnables du lot 2 pourront passer dans Room.

5. **Durée de vie de la connexion.** Le `LedController` vit maintenant avec l'application, plus avec l'écran.
   → Pour que « la v1 fonctionne à l'identique », quitter l'écran (retour arrière) déconnecte toujours le ruban et arrête l'effet maison, comme avant. Une rotation ne déconnecte plus. Le foreground service du lot 3 changera ce comportement.

6. **detekt et ktlint** apparaissent dans « Livraison », mais pas dans le tableau des lots.
   → Pas ajoutés au lot 0 : je propose de les mettre au lot 5. La CI lance déjà le lint Android.

7. **targetSdk « dernière version stable ».**
   → Gardé à 35 (valeur de la v1), ainsi qu'AGP 8.7.3 et Kotlin 2.0.21, pour ne pas changer le comportement pendant le refactor. Montée de version à prévoir dans un commit dédié, au lot 1 par exemple.

8. **Licence MIT ou GPL-3.0** : « à trancher » dans le cahier des charges.
   → Aucun fichier `LICENSE` ajouté. Décision à prendre par le mainteneur.

9. **Injection : Hilt ou conteneur manuel ?**
   → Conteneur manuel (`AppContainer`) : aucune dépendance ni processeur d'annotations en plus.

10. **Branche et PR.** Le dossier n'était pas un dépôt git.
    → `git init`, commit de la v1 sur `main`, puis travail sur la branche locale `lot-0-fondations`. Il n'y a pas de remote : la PR reste à ouvrir.

11. **Tests Room.** Le DAO Room n'est testé que par un faux (dans `LedControllerTest`). Le vrai SQL demanderait Robolectric ou des tests instrumentés.
    → Reporté. Le schéma est exporté dans `app/schemas/` pour les futures migrations.
