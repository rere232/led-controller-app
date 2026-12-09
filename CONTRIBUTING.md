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

Chaque modèle de contrôleur a son **pilote** (`app/src/main/java/fr/ledlibre/protocol/drivers/`).
L'app ne connaît que des **commandes** (`LedCommand` : allumer, couleur, effet, horloge, horaire) et
des **capacités** ; le pilote dit comment reconnaître le modèle, comment s'y connecter et comment
traduire chaque commande en trames. Les pilotes sont compilés dans l'app : pas de code chargé à
l'exécution.

```kotlin
object MonModeleDriver : LedDriver {
    override val id = "mon_modele"                       // enregistré en base : ne jamais le changer
    override val maturity = DriverMaturity.UNTESTED      // VERIFIED une fois vérifié sur matériel
    override val connection = ConnectionSpec(
        service = UUID.fromString("…"),                  // null = chercher la caractéristique partout
        write = UUID.fromString("…"),
        writeType = WriteType.AUTO,                      // ou WITH_RESPONSE / WITHOUT_RESPONSE
        notify = null,                                   // caractéristique de retours d'état, si besoin
        initFrames = emptyList(),                        // trames envoyées à chaque connexion
    )
    override val capabilities = Capabilities(
        setOf(Feature.POWER, Feature.COLOR),             // HARDWARE_EFFECTS, CLOCK, CONTROLLER_SCHEDULES…
        EffectCatalog.NONE,
    )

    override fun match(scan: ScanInfo): Int =            // nom, services et données fabricant de l'annonce
        if (scan.name?.startsWith("MON_MODELE") == true) 100 else 0

    override fun encode(command: LedCommand): List<ByteArray> = when (command) {
        is LedCommand.Power -> listOf(byteArrayOf(/* … */))
        is LedCommand.Color -> listOf(byteArrayOf(/* … */))
        else -> emptyList()                              // pas su faire : rien n'est envoyé
    }
}
```

1. **Capture d'abord.** Active le « journal HCI Bluetooth » (Options pour les développeurs), pilote
   le contrôleur avec son app officielle en notant chaque action, puis extrais `btsnoop_hci.log`
   d'un rapport de bug. Ne le commite jamais (il est ignoré par git) : il peut contenir d'autres
   données Bluetooth.
2. **Écris le pilote** (modèle ci-dessus, ou étends `BjLedFamilyDriver` pour un cousin des BJ_LED) :
   - `match` : score > 0 si l'appareil est reconnu ; le plus haut score gagne (100 = certain,
     20 = simple indice comme un service annoncé) ;
   - `capabilities` : l'UI masque ce qu'aucun ruban de la cible ne sait faire ;
   - `encode` : une ou plusieurs trames par commande, dans l'ordre d'envoi ; liste vide pour ce que
     le modèle ne sait pas faire. `encode` ne doit jamais lever d'exception.
     `LedCommand.Effect.speed` va de 1 (lent) à 10 (rapide) : convertis-la dans l'échelle du modèle.
   - `connection` : `notify` active les notifications à la connexion (elles apparaissent dans le
     journal du Diagnostic, préfixées « Reçu ») ; `initFrames` part avant toute autre trame.
3. **Déclare-le** dans `Drivers.all`, et donne-lui un libellé dans `driverLabel()`
   (`ui/components/Labels.kt`) et dans les `strings.xml` (toutes les langues).
4. **Teste-le** : chaque trame doit être reproduite octet pour octet à partir de la capture (sur le
   modèle de `CapturedFramesTest` et `DriversTest`). `every_driver_encodes_what_it_claims` vérifie
   que les capacités annoncées correspondent aux trames produites. On ne modifie pas une trame sans
   test qui la justifie.
5. Si une trame est incertaine, documente-la dans `docs/CAHIER_DES_CHARGES.md` (section
   « Pilotes de contrôleurs ») plutôt que de la deviner, et laisse le pilote en `UNTESTED`.

L'utilisateur peut toujours forcer un pilote dans **Appareils → Détails → Type de contrôleur**.
Limites actuelles de la couche BLE : une seule caractéristique d'écriture par pilote, et les
notifications sont seulement journalisées (pas encore lues par le pilote).
