# Cahier des charges — LED Libre v2

Dec 7, 2026 · @Rémi

## Contexte et contraintes

LED Libre v2 doit devenir une app de contrôle complète, multilingue et personnalisable pour les rubans BJ\_LED, sans jamais toucher au réseau. La v1 (Kotlin + Jetpack Compose, package `fr.ledlibre`) fournit déjà le scan, la connexion, ON/OFF, couleur, favoris, 22 effets matériels et 4 effets calculés par l'app.

**Existant à conserver**

- `BjProtocol.kt` : trames `69 96 <len> <cmd> <data>`, caractéristique `0000ee01-0000-1000-8000-00805f9b34fb` (service `0000eea0-…`), nom annoncé commençant par `BJ_LED` (ex. `BJ_LED_M`).
- `LedBle.kt` : file d'écriture conflatée par clé (`power`, `color`, `effect`).
- `LedViewModel.kt`, `LedScreen.kt`, `MainActivity.kt` : état et UI.
- Protocole de référence : [8none1/bj\_led](https://github.com/8none1/bj_led).

**Contraintes non négociables**

1. Le manifest fusionné final ne doit contenir **aucune permission réseau** (`INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `CHANGE_NETWORK_STATE`). Une dépendance qui en déclare une est acceptable si la permission est retirée du manifest final (cas de Glance via WorkManager) ; le test sur le manifest fusionné en est la garantie. Objectif : aucun pistage, aucun réseau.
2. Aucune télémétrie, aucun SDK tiers d'analytics, de crash reporting ou de pub.
3. Pas de localisation sur Android 12+ : `BLUETOOTH_SCAN` avec `neverForLocation`.
4. Toutes les données restent locales ; export/import uniquement via fichier choisi par l'utilisateur (SAF).
5. minSdk 26, targetSdk = dernière version stable, Kotlin + Compose uniquement (pas de XML de layout).
6. Licence open source (MIT ou GPL-3.0, à trancher) et compatible F-Droid : build reproductible, aucune dépendance propriétaire (pas de Google Play Services).

## Capacités du contrôleur

Le contrôleur sait faire plus que ce qu'utilise la v1 : une 2ᵉ famille d'effets, une horloge et des programmations qu'il exécute seul. Trames relevées dans les logs HCI de [8none1/bj\_led](https://github.com/8none1/bj_led/tree/main/bt_snoops) ; aucune réponse n'est jamais renvoyée par le contrôleur.

**Identification BLE**

| Élément | Valeur | Remarque |
| --- | --- | --- |
| Nom annoncé | commence par `BJ_LED` | Varie selon le modèle : `BJ_LED`, `BJ_LED_M` (relevé avec nRF Connect)… Filtre insensible à la casse. |
| Service | `0000eea0-0000-1000-8000-00805f9b34fb` | Contient la caractéristique d'écriture ; parfois présent dans l'annonce, ce qui permet de trouver un contrôleur au nom inattendu. |
| Caractéristique d'écriture | `0000ee01-0000-1000-8000-00805f9b34fb` | Cherchée d'abord dans le service EEA0, puis dans tous les services. |
| Adresse MAC | variable | Aucun préfixe fiable : `FF:FF:…` sur certains modèles, `BE:68:DA:00:1E:C5` sur un BJ_LED_M. Ne sert pas à filtrer. |

| Fonction | Trame | État | Lot |
| --- | --- | --- | --- |
| OFF | `69 96 02 01 00` | Utilisé en v1 | — |
| ON | `69 96 02 01 01` | Utilisé en v1 | — |
| ON avec couleur | `69 96 06 01 01 RR GG BB VV` | Confirmé : VV = luminosité (MohuanLED envoie `FF FF FF 7F`) | 2 |
| Couleur | `69 96 05 02 RR GG BB VV` | Confirmé (capture BJ_LED_M) : VV = luminosité, mémorisée par le contrôleur. La v1 n'envoyait pas VV : un BJ_LED_M restait noir | 2 |
| Effets famille A (22) | `69 96 03 03 <00–15> <vitesse 01–0A>` | Utilisé en v1 | — |
| Effets famille B (10) | `69 96 03 04 <00–09> <vitesse 01–0A>` | Confirmé, non utilisé | 2 |
| Réglage de l'horloge | `69 96 06 07 <timestamp Unix UTC, 4 octets gros-boutistes> <fuseau>` | Confirmé (capture) : dernier octet = 01 en France, décalage horaire en heures | 4 |
| Programmation intégrée | `69 96 06 05 <slot> <jours> <HH> <MM> <action>` | Capture : slot 00 + action 01 (allumage), slot 01 + action 00 (extinction) ; bit 7 des jours = activée | 4 |
| Micro intégré (mode musique) | inconnue | Existe à la télécommande, trame BLE à trouver | 3 |
| Ordre des canaux RVB | inconnue | Réglable dans MohuanLED d'après le manuel | 2 |

**À vérifier sur le vrai ruban avant d'implémenter**

- Programmation : l'octet « jours » est un masque (bit 7 probablement « activé », bits 0 à 6 les jours). Le sens du `01` (action ON/OFF ou numéro de slot ?) et du `00` final reste inconnu. Le nombre de programmations stockables aussi.
- Horloge : l'octet final `00` pourrait être un fuseau horaire. Tester en envoyant l'heure locale puis l'heure UTC.
- Les noms des 10 effets de la famille B sont à relever visuellement, effet par effet.
- Micro intégré et ordre RVB : capturer un log HCI pendant que MohuanLED active ces fonctions, une à la fois.
- L'écran Diagnostic (envoi de trames hex libres) sert d'outil pour toutes ces vérifications : il passe donc au lot 1.

## Pilotes de contrôleurs (en développement)

Chaque modèle de contrôleur a son **pilote**, compilé dans l'app (pas de code chargé à l'exécution). L'app choisit le pilote automatiquement ; l'utilisateur peut le forcer par ruban (Appareils → Détails → Type de contrôleur, choix enregistré en base). Dans un groupe mixte, chaque ruban reçoit les trames de son pilote, et l'UI masque ce qu'aucun ruban de la cible ne sait faire.

**Couche d'abstraction** (`protocol/drivers`, pur Kotlin, testée sans téléphone) :

| Élément | Rôle |
| --- | --- |
| `LedDriver` | `id` stable, `maturity` (vérifié / non testé), `connection`, `capabilities`, `match(ScanInfo)`, `encode(LedCommand)` |
| `ScanInfo` | Ce que montre l'annonce BLE : nom, services, données fabricant |
| `ConnectionSpec` | Service et caractéristique d'écriture, type d'écriture (auto, avec ou sans réponse), caractéristique de notifications, trames d'initialisation |
| `LedCommand` | Ce que l'app demande : `Power`, `Color`, `Effect` (vitesse 1 à 10), `SetClock`, `Schedule` |
| `Capabilities` | Fonctions (`Feature`) et catalogue d'effets intégrés ; union sur les rubans d'une cible |
| `Drivers` | Registre : détection (meilleur score), choix manuel, pilote par défaut, recherche de la connexion parmi les services GATT |

`encode` renvoie une liste de trames (une commande peut en demander plusieurs, envoyées dans l'ordre) ; une liste vide signifie « ne sait pas faire » et rien n'est envoyé. La couche BLE se connecte d'après la `ConnectionSpec` du pilote de chaque ruban (puis celles des autres pilotes si elle n'est pas trouvée), s'abonne aux notifications avant d'écrire, envoie les trames d'initialisation en tête de file, et journalise les notifications reçues dans le Diagnostic. Les pilotes BJ_LED produisent exactement les mêmes octets qu'avant cette couche (`DriversTest`, `CapturedFramesTest`).

| Pilote | Détection | Trames | Capacités | État |
| --- | --- | --- | --- | --- |
| BJ_LED_M | nom `BJ_LED_M*` ; pilote par défaut pour les autres `BJ_LED_*` et les appareils annonçant le service EEA0 | vérifiées par capture HCI (`CapturedFramesTest`) | ON/OFF, couleur avec luminosité, effets A et B, horloge, horaires contrôleur | Vérifié sur matériel |
| BJ_LED classique | nom exact `BJ_LED` | trames de la v1 (couleur sur 3 octets, 8none1/bj_led) | ON/OFF, couleur, effets A | Non revérifié |

Prévu : ELK-BLEDOM (porté depuis son intégration Home Assistant open source, source et commit cités pour chaque trame, `DriverMaturity.UNTESTED`). Reportés : LEDnetWF/Zengge (protocole avec séquences, sommes de contrôle et retours d'état, non géré par la couche BLE actuelle), profils déclaratifs JSON. Guide pour ajouter un pilote : `CONTRIBUTING.md`.

## Architecture cible

Avant toute nouvelle fonction, le code doit être découpé en couches : aujourd'hui `LedBle` vit dans le ViewModel et meurt avec l'écran.

&#91;embedded content: architecture cible · 5 couches\]

L'UI, les widgets et les intents appellent tous le même `LedController`. Le service garde la connexion BLE et fait tourner les effets, écran éteint compris. `protocol` ne dépend d'aucune API Android, pour être testé sans téléphone.

## Navigation et écrans

L'app passe d'un écran unique à 4 onglets en barre du bas, avec Appareils et Réglages ouverts depuis l'en-tête. Chaque onglet tient sur un écran sans défilement long ; le détail part dans des sous-pages.

&#91;embedded content: navigation · 4 onglets, 6 sous-pages\]

| Écran | Contenu |
| --- | --- |
| Accueil | Pastille de couleur actuelle, roue compacte, luminosité, 8 favoris, 4 scènes épinglées, effet en cours avec bouton Stop |
| Couleur avancée | Onglets Roue · RVB · Hex · Blanc (Kelvin), ajout aux favoris, réordonnancement des favoris |
| Effets | Trois sous-onglets : Contrôleur (familles A et B, 32 effets, grille avec aperçu animé + vitesse), Maison (liste, bouton Créer), Musique (micro du téléphone, micro intégré si trouvé) |
| Éditeur d'effet | Liste d'étapes, courbe, durée, boucle ou unique, aperçu, partage JSON |
| Scènes | Grille de cartes (nom, icône, couleur), tap = appliquer, appui long = modifier, bouton Créer depuis l'état actuel |
| Éditeur de scène | État par ruban ou groupe, icône, épingler sur l'accueil, export |
| Planning | Liste des horaires (badge « app » ou « contrôleur »), minuteur de sommeil, réveil lumineux |
| Éditeur d'horaire | Jours, heure, action ; choix entre exécution par l'app (scènes, effets maison) ou par le contrôleur (ON/OFF, fonctionne téléphone éteint) |
| Appareils et groupes | Liste avec statut et RSSI, scan, groupes ; détail par ruban : surnom, icône, calibration, ordre RVB, Faire clignoter, synchroniser l'horloge, Oublier |
| Réglages | Apparence, Langue, Comportement (reconnexion, service d'arrière-plan), Intégrations (intents), Sauvegarde (export/import global), Diagnostic, À propos (version, licence, sources) |

**Exigences techniques**

- Navigation Compose avec routes typées (`@Serializable`), un seul `NavHost`, état de chaque onglet conservé quand on change d'onglet.
- `NavigationBar` sur téléphone en portrait, `NavigationRail` en paysage et sur tablette (WindowSizeClass).
- Retour prédictif Android 14+, transitions courtes (150 à 250 ms), désactivées avec « Réduire les animations ».
- Deep links internes (`ledlibre://scene/{id}`, `ledlibre://effects`) utilisés par les widgets, la tuile et les raccourcis.
- Le sélecteur de ruban ou groupe de l'en-tête définit la cible de toutes les commandes, sur tous les onglets.

## Thèmes et couleurs

L'app doit suivre le thème du système par défaut et laisser l'utilisateur tout surcharger dans un écran Réglages > Apparence.

| Réglage | Valeurs | Défaut |
| --- | --- | --- |
| Mode | Système · Clair · Sombre · AMOLED (noir pur `#000000`) | Système |
| Palette | Material You (couleurs dynamiques, Android 12+) · palettes fixes · couleur d'accent perso | Material You si dispo, sinon palette « Néon » |
| Accent dynamique | L'accent de l'UI suit la couleur actuelle du ruban (on/off) | Off |
| Contraste | Standard · Élevé | Standard |
| Taille du texte | Suit le système, plus un facteur 0,85 à 1,3 | 1,0 |
| Densité | Confortable · Compacte | Confortable |

**Exigences**

- Thème centralisé dans un package `ui/theme` (`Color.kt`, `Theme.kt`, `Type.kt`, `Shapes.kt`), plus aucune couleur en dur dans les écrans.
- Au moins 5 palettes fixes : Néon, Océan, Forêt, Coucher de soleil, Monochrome. Chacune en clair et en sombre, générée à partir d'une couleur source (Material Color Utilities ou équivalent local).
- Sélecteur de couleur d'accent perso, réutilisant le composant de roue chromatique de l'écran principal.
- Changement de thème instantané, sans redémarrer l'activité.
- Barres système transparentes (edge-to-edge) avec icônes adaptées au mode.
- Icône adaptative (foreground + background vectoriels) et icône thématique Android 13 (`monochrome`).
- Écran de démarrage via l'API SplashScreen d'AndroidX.

## Langues

Toutes les chaînes passent par les ressources Android, et l'utilisateur choisit sa langue dans l'app indépendamment du téléphone.

- Extraire 100 % des textes de la v1 vers `res/values/strings.xml` (anglais = langue de base) et `res/values-fr/strings.xml`. Aucun texte en dur dans le code, vérifié par la règle lint `HardcodedText` en erreur.
- Langues livrées au lot 1 : anglais, français. Puis allemand, italien, espagnol (traductions relues par un humain, pas de machine brute).
- Langue par app : `res/xml/locales_config.xml` déclaré dans le manifest, plus `AppCompatDelegate.setApplicationLocales()` pour que le choix apparaisse aussi dans *Paramètres Android → Langues des applications*.
- Sélecteur dans Réglages > Langue : « Système » + chaque langue écrite dans sa propre langue (Deutsch, Español…).
- Pluriels avec `<plurals>`, nombres et heures formatés selon la locale (24 h en fr/de/it).
- Noms des 22 effets matériels et des effets maison traduits (aujourd'hui en dur dans `BjProtocol.EFFECTS` et `AppEffect.label`).
- Mise en page compatible RTL (`start`/`end`, jamais `left`/`right`), même sans langue RTL livrée.
- Contributions faciles : un `CONTRIBUTING.md` explique comment ajouter une langue ; compatible Weblate (fichiers `strings.xml` standard).

## Contrôle de la couleur, scènes et groupes

L'écran principal doit permettre de choisir n'importe quelle couleur en un geste, et de piloter plusieurs rubans comme un seul.

**Sélection de couleur**

- Roue chromatique (teinte en angle, saturation en rayon) en Canvas Compose, plus le slider de luminosité existant.
- Onglets de saisie : Roue · Sliders RVB · Code hex (`#RRGGBB`) · Température de blanc (2700 K à 6500 K, convertie en RVB).
- Correction gamma et calibration par ruban : facteurs R, G, B de 0,5 à 1,0 pour que le blanc soit vraiment blanc. Réglage de l'ordre des canaux (RGB, GRB, BRG…), car le manuel mentionne des erreurs d'ordre.
- Retour haptique léger sur la roue, et pas plus de 30 envois de trames par seconde (la file conflatée existante reste en place).
- Couleur actuelle visible en permanence dans une pastille d'en-tête.

**Favoris et scènes**

- Favoris réordonnables par glisser-déposer, avec un nom optionnel.
- Scène = un état complet (power, couleur ou effet, vitesse, luminosité) par ruban, avec nom et icône. Application en un tap.
- Export et import des favoris et scènes en JSON via le sélecteur de fichiers système.

**Plusieurs rubans**

- Liste d'appareils mémorisés, chacun avec un surnom, une icône et son adresse MAC.
- Groupes : une commande envoyée à un groupe part en parallèle vers chaque ruban connecté. Le nombre de connexions BLE simultanées varie selon le téléphone : tester la limite et afficher une alerte quand une connexion échoue pour cette raison.
- Reconnexion automatique avec backoff (1 s, 2 s, 5 s, 10 s, puis toutes les 30 s), et statut affiché par ruban.
- Identification : un bouton « Faire clignoter » envoie 3 flashs blancs pour reconnaître le ruban physique.

## Effets, musique et arrière-plan

Les effets maison doivent continuer à tourner écran éteint, et devenir éditables par l'utilisateur.

**Service en arrière-plan**

- Déplacer `LedBle` et la boucle des effets maison hors du ViewModel, dans un foreground service (`connectedDevice`) avec notification persistante : couleur actuelle, bouton ON/OFF, bouton Stop effet.
- Le service démarre seulement quand un effet maison, une programmation ou un groupe est actif, et s'arrête tout seul sinon.
- Gérer les restrictions d'Android 14+ sur les foreground services, et proposer de désactiver l'optimisation de batterie pour l'app (avec explication, jamais imposé).

**Éditeur d'effets maison**

- Un effet = une liste d'étapes (couleur, durée de transition, durée de maintien, courbe linéaire / ease / step), lue en boucle ou une seule fois.
- Aperçu en direct dans l'éditeur, avant envoi au ruban.
- Effets fournis d'origine : les 4 de la v1 plus Lever de soleil (rouge sombre vers blanc chaud sur 5 à 60 min), Coucher de soleil (inverse), Police (rouge/bleu), Feu de cheminée, Aurore boréale.
- Effets partageables en JSON, comme les scènes.

**Mode musique**

- Source micro du téléphone (permission `RECORD_AUDIO` demandée seulement à l'activation du mode).
- Analyse locale par FFT : basses vers luminosité, bande dominante vers teinte ; réglages de sensibilité, de lissage et de palette.
- Option sans micro : `Visualizer` sur la sortie audio du téléphone, si l'appareil le permet.
- Aucun son enregistré ni stocké ; l'indicateur micro d'Android reste la seule trace visible.

**Effets matériels**

- Garder les 22 effets avec leurs noms traduits, une grille d'aperçus animés (simulation dans l'UI) et le slider de vitesse.
- Rappeler dans l'UI que la luminosité ne s'applique pas aux effets matériels, car le protocole n'a pas de commande pour ça.

## Programmations et accès rapides

On doit pouvoir piloter les rubans sans ouvrir l'app, et les laisser s'allumer ou s'éteindre tout seuls.

**Programmations**

- Règle = heure + jours de la semaine + action (ON, OFF, scène, effet maison). Plusieurs règles par ruban ou par groupe.
- Déclenchement via `AlarmManager.setExactAndAllowWhileIdle` (permission `SCHEDULE_EXACT_ALARM`, demandée avec explication), puis connexion BLE au moment voulu.
- Minuteur de sommeil : extinction progressive sur 5 à 60 min, depuis l'écran principal.
- Réveil lumineux : le Lever de soleil démarre N minutes avant une heure donnée.
- Option « au coucher du soleil » : calculée localement à partir d'une position saisie à la main (ville ou lat/long), jamais via le GPS.

**Accès rapides**

- Tuile Paramètres rapides (`TileService`) : tap = ON/OFF du groupe par défaut, appui long = ouvre l'app.
- Widgets d'écran d'accueil en Glance : 1×1 ON/OFF, 4×1 scènes favorites, 4×2 couleurs favorites + luminosité.
- Raccourcis d'app (appui long sur l'icône) : les 3 scènes les plus utilisées.
- Intents publics documentés (`fr.ledlibre.action.SET_SCENE`, `SET_COLOR`, `POWER`) pour Tasker, Automate ou MacroDroid, protégés par une option « Autoriser les autres apps » désactivée par défaut.

## Qualité, accessibilité et livraison

Chaque lot doit compiler, passer les tests et produire un APK signé sans intervention manuelle.

**Robustesse BLE**

- États explicites : Bluetooth désactivé (bouton qui ouvre la demande d'activation), permission refusée (lien vers les paramètres de l'app), appareil introuvable, appareil déjà pris par une autre app.
- Gestion de l'erreur GATT 133 : fermer le GATT, attendre 600 ms, réessayer jusqu'à 3 fois.
- Un seul `BluetoothGatt` ouvert par appareil, fermé à chaque déconnexion.
- Écran « Diagnostic » : journal des trames envoyées (hex + horodatage), RSSI, UUID trouvés, et un champ pour envoyer une trame hex libre (utile pour découvrir d'autres commandes).

**Accessibilité**

- `contentDescription` sur chaque pastille et bouton-icône ; les pastilles de couleur annoncent un nom de couleur lisible (« rouge vif »).
- Cibles tactiles d'au moins 48 dp, contraste WCAG AA dans tous les thèmes.
- Les sliders en dégradé exposent une sémantique de progression et se règlent au clavier ou par TalkBack.
- Option « Réduire les animations » qui désactive les aperçus animés et les strobos dans l'UI.

**Architecture et tests**

- Couches : `protocol` (pur Kotlin), `ble`, `data` (DataStore + Room pour appareils, scènes, effets, programmations), `service`, `ui`. Injection avec Hilt ou un simple conteneur manuel.
- Remplacer les `SharedPreferences` par DataStore, avec migration des favoris v1.
- Tests unitaires : toutes les trames de `BjProtocol`, conversions couleur (HSV, Kelvin, gamma, ordre des canaux), moteur d'effets maison avec une horloge simulée.
- Tests UI Compose sur les écrans principaux, et un faux `LedBle` pour tester sans matériel.
- Test qui échoue si le manifest fusionné contient `INTERNET`.

**Livraison**

- Version catalog (`gradle/libs.versions.toml`), wrapper Gradle complet commité, `detekt` + `ktlint`.
- GitHub Actions : build, lint, tests à chaque push ; APK release signé attaché à chaque tag `v*`.
- R8 activé en release, taille cible de l'APK sous 8 Mo.
- Métadonnées Fastlane (descriptions fr/en, captures) pour F-Droid et Obtainium.

## Lots de livraison

Le travail se fait en 6 lots, chacun livré dans une branche et une PR séparées, compilable et utilisable seul.

| Lot | Contenu | Terminé quand | État |
| --- | --- | --- | --- |
| 0. Fondations | Couches `protocol` / `ble` / `data` / `effects` / `service` / `ui`, DataStore + Room avec migration v1, version catalog, wrapper, CI, test anti-`INTERNET`, chaînes en + fr | La v1 fonctionne à l'identique, CI verte | Fait |
| 1. Navigation, apparence, diagnostic | 4 onglets + Appareils + Réglages (pages vides mais navigables), thèmes, palettes, AMOLED, icône adaptative, splash, langue par app, écran Diagnostic avec envoi de trames hex, tests Room sur vrai SQLite | Toutes les pages s'ouvrent, thème et langue changent sans redémarrage, une trame hex libre allume le ruban | À faire |
| 2. Contrôle | Couleur avancée (roue, RVB, hex, Kelvin), calibration, ordre RVB, effets famille B, ON avec couleur, scènes, export/import | Une scène exportée puis réimportée redonne le même état ; les 32 effets fonctionnent | À faire |
| 3. Arrière-plan et effets | Foreground service, éditeur d'effets, nouveaux effets, mode musique (micro du téléphone, micro intégré si la trame est trouvée) | Un effet maison tourne 30 min écran éteint sans coupure | À faire |
| 4. Multi-rubans et automatisation | Appareils mémorisés, groupes, synchronisation de l'horloge, programmations app et contrôleur, minuteur, réveil, tuile, widgets, intents | Une programmation contrôleur à 7 h 00 allume le ruban à ± 1 min, téléphone éteint | À faire |
| 5. Finitions | Accessibilité, tests UI Compose, de/it/es, detekt + ktlint, R8, Fastlane, release signée | Passage TalkBack complet, APK signé sous 8 Mo publié sur un tag | À faire |

**Questions ouvertes**



## Consignes pour Claude Code

Colle ce bloc au début de chaque session, avec le numéro du lot visé.

```markdown
Tu travailles sur LED Libre, une app Android (Kotlin + Jetpack Compose) qui pilote
en BLE les contrôleurs LED "BJ_LED". Le cahier des charges complet est dans
docs/CAHIER_DES_CHARGES.md. Implémente uniquement le lot N.

Règles :
- Jamais de permission INTERNET ni de dépendance qui en ajoute une.
- Ne modifie pas les trames de BjProtocol sans test qui le justifie.
- Aucun texte en dur dans l'UI : tout passe par strings.xml (en + fr).
- Petits commits clairs ; ./gradlew build test lint doit passer avant chaque commit.
- Si une exigence est ambiguë, note-la dans docs/QUESTIONS.md et choisis
  l'option la plus simple, au lieu de t'arrêter.
- À la fin : résume ce qui est fait, ce qui reste, et comment tester
  sur un vrai téléphone.
```

Pour que Claude Code y ait accès, exporte ce document en Markdown et place-le dans `docs/CAHIER_DES_CHARGES.md` du dépôt.
