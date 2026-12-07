# LED Libre

Une app Android open source pour piloter les rubans LED « BJ_LED » (ceux qui utilisent normalement l'app MohuanLED, de Shenzhen Bojia).

- **Aucune permission internet** : l'app ne peut physiquement rien envoyer sur le réseau.
- **Pas de localisation** sur Android 12 et plus (seulement « Appareils à proximité »).
- Fonctions : ON/OFF, couleur (teinte, saturation, luminosité), favoris, les 22 effets du contrôleur avec réglage de vitesse, et 4 effets calculés par l'app (arc-en-ciel doux, cycle des favoris, bougie, respiration).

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
| `effects` | Moteur des effets maison, testable sur horloge simulée |
| `service` | `LedController` : point d'entrée unique pour piloter le ruban, vit avec l'application |
| `ui` | Compose : `navigation` (onglets, routes typées), `theme` (palettes, AMOLED, contraste), écrans par fonction, `diagnostic` |

L'écran **Réglages → Diagnostic** sert à explorer le contrôleur : journal des trames envoyées, signal, services GATT, et envoi d'une trame hex libre (par exemple `69 96 02 01 01` pour allumer).

Les tests unitaires (`app/src/test`) couvrent les trames, les conversions, les effets, le contrôleur (avec un faux `LedLink`), et vérifient que le manifest fusionné ne contient aucune permission réseau. Room et la navigation sont testés sous Robolectric (vrai SQLite, toutes les pages ouvertes une à une).

## Utilisation

1. **Ferme complètement l'app MohuanLED** : le contrôleur n'accepte qu'une seule connexion à la fois.
2. Appuie sur *Scanner*, puis touche le `BJ_LED` qui apparaît.
3. Les fois suivantes, l'app se reconnecte toute seule au dernier contrôleur utilisé.

## Protocole (caractéristique `0000ee01-0000-1000-8000-00805f9b34fb`)

| Action | Trame |
|---|---|
| ON | `69 96 02 01 01` |
| OFF | `69 96 02 01 00` |
| Couleur | `69 96 05 02 RR GG BB` |
| Effet | `69 96 03 03 ID VITESSE` (ID de 00 à 15, vitesse de 01 = rapide à 0A = lent) |

Le contrôleur n'a pas de commande de luminosité : on réduit simplement les valeurs RVB.
