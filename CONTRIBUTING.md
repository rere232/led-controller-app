# Contribuer à LED Libre

Merci ! Deux contributions sont particulièrement utiles : une **langue** et un **pilote de contrôleur**.
Dans tous les cas : `./gradlew build test lint` doit passer, et aucune dépendance ne doit ajouter
de permission réseau (un test le vérifie).

## Ajouter une langue

Les textes sont des ressources Android standard (compatibles Weblate).

1. Copie `app/src/main/res/values/strings.xml` et `effects.xml` (anglais, langue de base) vers
   `app/src/main/res/values-<code>/` (par exemple `values-de`).
2. Traduis chaque `<string>`, `<plurals>` et `<string-array>`. Ne traduis pas ceux marqués
   `translatable="false"`. Garde les `%1$s`, `%1$d`… et échappe les apostrophes (`\'`).
   Pour les pluriels, fournis les quantités de ta langue (`one`, `few`, `many`, `other`…).
3. Ajoute la langue dans `app/src/main/res/xml/locales_config.xml` **et** dans
   `AppLanguages.SUPPORTED` (`ui/settings/AppLanguages.kt`). Un test vérifie qu'ils concordent.
4. Une traduction doit être relue par une personne qui parle la langue : pas de traduction
   automatique brute.

Le lint fait échouer le build s'il manque une traduction (`MissingTranslation`).

## Ajouter un pilote de contrôleur

Chaque modèle de contrôleur a son **pilote** (`app/src/main/java/fr/ledlibre/protocol/drivers/`) :
comment le reconnaître, où écrire, quelles trames envoyer, ce qu'il sait faire. Les pilotes sont
compilés dans l'app : pas de code chargé à l'exécution.

1. **Capture d'abord.** Active le « journal HCI Bluetooth » (Options pour les développeurs), pilote
   le contrôleur avec son app officielle en notant chaque action, puis extrais `btsnoop_hci.log`
   d'un rapport de bug. Ne le commite jamais (il est ignoré par git) : il peut contenir d'autres
   données Bluetooth.
2. **Écris le pilote** : une classe qui implémente `ControllerDriver` (ou étend
   `BjLedFamilyDriver` pour un cousin des BJ_LED). Renseigne :
   - `id` : identifiant stable, enregistré en base, **à ne jamais changer** ;
   - `match(name, services)` : score > 0 si l'appareil est reconnu (nom annoncé, services de l'annonce) ;
   - `capabilities` : familles d'effets, horaires exécutés par le contrôleur ;
   - les trames ; renvoie `null` pour ce que le modèle ne sait pas faire (rien n'est envoyé).
3. **Déclare-le** dans `Drivers.all`, et donne-lui un libellé dans `driverLabel()`
   (`ui/components/Labels.kt`) et dans `strings.xml` (en + fr).
4. **Teste-le** : chaque trame doit être reproduite octet pour octet à partir de la capture (sur le
   modèle de `CapturedFramesTest` et `DriversTest`). On ne modifie pas une trame sans test qui la justifie.
5. Si une trame est incertaine, documente-la dans `docs/CAHIER_DES_CHARGES.md` (section
   « Capacités du contrôleur ») plutôt que de la deviner.

L'utilisateur peut toujours forcer un pilote dans **Appareils → Détails → Type de contrôleur**.
