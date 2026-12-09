# LED Libre

Une app Android open source pour piloter les rubans LED « BJ_LED » (ceux qui utilisent normalement l'app MohuanLED, de Shenzhen Bojia).

- **Aucune permission internet** : l'app ne peut physiquement rien envoyer sur le réseau.
- **Pas de localisation** sur Android 12 et plus (seulement « Appareils à proximité »).
- Fonctions : ON/OFF, couleur (roue, RVB, hex, blanc de 2700 à 6500 K), favoris nommés et réordonnables, scènes, les 32 effets du contrôleur avec réglage de vitesse, 4 effets calculés par l'app, calibration par ruban (blanc, ordre des canaux, gamma), export/import JSON.
- Thèmes (Material You, 5 palettes, AMOLED, contraste élevé), français, anglais, allemand, italien et espagnol, écran Diagnostic.
- Effets maison qui continuent écran éteint (notification avec ON/OFF et Stop), éditeur d'effets avec aperçu, Lever/Coucher de soleil, Police, Feu de cheminée, Aurore boréale, mode musique (analyse locale, rien n'est enregistré).
- Plusieurs rubans et groupes (reconnexion automatique), programmations (app ou contrôleur), réveil lumineux, coucher du soleil calculé sans GPS, minuteur de sommeil, tuile Paramètres rapides, widgets, raccourcis, intents pour Tasker.

Le protocole a été décodé par [8none1/bj_led](https://github.com/8none1/bj_led).

## Compiler

1. Installe [Android Studio](https://developer.android.com/studio).
2. *File → Open* et choisis le dossier `LedLibre`. Laisse Gradle synchroniser (le premier lancement télécharge les dépendances).
3. Branche ton téléphone avec le débogage USB activé, puis clique sur ▶ *Run*.
   Ou bien *Build → Build App Bundle(s) / APK(s) → Build APK(s)*, et récupère l'APK dans `app/build/outputs/apk/debug/`.

Ou en ligne de commande (JDK 17 et SDK Android requis, chemin du SDK dans `local.properties`) :

```sh
./gradlew build test lint        # compile, lance les tests et le lint
./gradlew installDebug           # installe sur le téléphone branché
```

## Architecture

| Package | Rôle |
|---|---|
| `protocol` | Trames BJ_LED et conversions de couleur, en pur Kotlin (aucune API Android) |
| `ble` | `LedLink` (interface) et `LedBle` : scan, connexion, file d'écriture conflatée |
| `data` | Réglages et favoris (DataStore, migrés depuis les SharedPreferences v1), appareils connus (Room) |
| `effects` | Moteur des effets maison et effets à étapes, testables sur horloge simulée |
| `music` | Analyse du son (FFT) et sources audio du mode musique |
| `service` | `LedController` (point d'entrée unique, vit avec l'application) et `LedService` (foreground service des effets) |
| `ui` | Compose : `navigation` (onglets, routes typées), `theme` (palettes, AMOLED, contraste), écrans par fonction, `diagnostic` |

L'écran **Réglages → Diagnostic** sert à explorer le contrôleur : journal des trames envoyées, signal, services GATT, et envoi d'une trame hex libre (par exemple `69 96 02 01 01` pour allumer).

Les tests unitaires (`app/src/test`) couvrent les trames, les conversions, les effets, le contrôleur (avec un faux `LedLink`), et vérifient que le manifest fusionné ne contient aucune permission réseau. Room et la navigation sont testés sous Robolectric (vrai SQLite, toutes les pages ouvertes une à une).

## Utilisation

1. **Ferme complètement l'app MohuanLED** : le contrôleur n'accepte qu'une seule connexion à la fois.
2. Appuie sur *Scanner*, puis touche le contrôleur qui apparaît (nom commençant par `BJ_LED`, par exemple `BJ_LED_M`).
3. Les fois suivantes, l'app se reconnecte toute seule au dernier contrôleur utilisé.

## Protocole (service `0000eea0-0000-1000-8000-00805f9b34fb`, caractéristique `0000ee01-0000-1000-8000-00805f9b34fb`)

| Action | Trame |
|---|---|
| ON | `69 96 02 01 01` |
| OFF | `69 96 02 01 00` |
| Couleur | `69 96 05 02 RR GG BB VV` (VV = luminosité, mémorisée par le contrôleur) |
| Effet famille A (22) | `69 96 03 03 ID VITESSE` (ID de 00 à 15, vitesse de 01 = rapide à 0A = lent) |
| Effet famille B (10) | `69 96 03 04 ID VITESSE` (ID de 00 à 09) |
| ON avec couleur | `69 96 06 01 01 RR GG BB VV` (VV = luminosité) |

Le contrôleur n'a pas de commande de luminosité : on réduit simplement les valeurs RVB.

## Intents pour Tasker, Automate, MacroDroid

Désactivés par défaut : active d'abord **Réglages → Intégrations → Autoriser les autres apps**. Les commandes s'appliquent à la cible choisie sur la même page. Envoie une diffusion (broadcast) vers le paquet `fr.ledlibre` :

| Action | Extras |
|---|---|
| `fr.ledlibre.action.POWER` | `on` (booléen, facultatif : sans lui, bascule ON/OFF) |
| `fr.ledlibre.action.SET_COLOR` | `color` (texte `#RRGGBB`), `brightness` (entier 0–100, facultatif) |
| `fr.ledlibre.action.SET_SCENE` | `scene_id` (long) ou `scene_name` (texte, sans tenir compte des majuscules) |

Exemple avec adb : `adb shell am broadcast -a fr.ledlibre.action.SET_COLOR -p fr.ledlibre --es color "#FF8000"`

## Publier une version

Les versions sont construites par GitHub Actions à chaque tag `v*` (workflow « Release ») : tests, lint, puis APK release optimisé (R8) et **signé**, attaché à la release GitHub.

**Une seule fois : la clé de signature.** Garde la clé et ses mots de passe en lieu sûr ; si tu la perds, les mises à jour ne s'installeront plus par-dessus l'app existante.

```sh
keytool -genkeypair -v -keystore ledlibre-release.jks -alias ledlibre -keyalg RSA -keysize 4096 -validity 10000
base64 -w0 ledlibre-release.jks > ledlibre-release.jks.b64   # contenu à coller dans le secret
```

Dans GitHub → *Settings → Secrets and variables → Actions*, crée : `LEDLIBRE_KEYSTORE_BASE64` (le contenu du `.b64`), `LEDLIBRE_KEYSTORE_PASSWORD`, `LEDLIBRE_KEY_ALIAS` (`ledlibre`), `LEDLIBRE_KEY_PASSWORD`. Ne commite jamais la clé.

**Chaque version :** mets à jour `versionCode` / `versionName` (`app/build.gradle.kts`) et les notes `fastlane/metadata/android/*/changelogs/<versionCode>.txt`, puis :

```sh
git tag -a v0.6.0 -m "LED Libre 0.6.0" && git push origin v0.6.0
```

**Release en local** (pour essayer la version optimisée par R8 sur ton téléphone) : définis les mêmes variables d'environnement (`LEDLIBRE_KEYSTORE_FILE` = chemin du `.jks`, et les trois mots de passe / alias), puis `./gradlew assembleRelease` ; l'APK est dans `app/build/outputs/apk/release/`.

## Qualité

`./gradlew build` lance aussi **detekt** et **ktlint**. Le code existant est accepté par des baselines (`config/detekt/baseline.xml`, `config/ktlint/baseline.xml`) ; tout nouveau problème fait échouer le build. `./gradlew ktlintFormat` corrige automatiquement le style.
