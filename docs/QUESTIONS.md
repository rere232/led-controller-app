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
   → Tranché : le dépôt GitHub contient déjà un `LICENSE` MIT.

9. **Injection : Hilt ou conteneur manuel ?**
   → Conteneur manuel (`AppContainer`) : aucune dépendance ni processeur d'annotations en plus.

10. **Branche et PR.** Le dossier n'était pas un dépôt git.
    → `git init`, commit de la v1 sur `main`, puis travail sur la branche locale `lot-0-fondations`. Il n'y a pas de remote : la PR reste à ouvrir.

11. **Tests Room.** Le DAO Room n'est testé que par un faux (dans `LedControllerTest`). Le vrai SQL demanderait Robolectric ou des tests instrumentés.
    → Reporté. Le schéma est exporté dans `app/schemas/` pour les futures migrations.

## Lot 1 — Navigation, apparence, diagnostic (7 décembre 2026)

1. **Schéma de navigation absent.** Le Markdown exporté contient `[embedded content: navigation · 4 onglets, 6 sous-pages]` sans le schéma.
   → Onglets déduits du tableau des écrans : Accueil, Effets, Scènes, Planning. Sous-pages retenues : Couleur avancée, Éditeur d'effet, Éditeur de scène, Éditeur d'horaire, Appareils (+ détail d'un ruban) et Réglages (+ ses 7 sous-pages).

2. **Sélecteur de ruban ou groupe dans l'en-tête.** Il n'y a pas encore de groupes (lot 4).
   → L'en-tête montre la pastille de couleur et l'état de la connexion, et ouvre Appareils. Le vrai sélecteur arrivera au lot 4.

3. **Contenu de l'Accueil** (roue compacte, 8 favoris, 4 scènes épinglées).
   → Pour ne rien perdre de la v1 : sliders teinte/saturation/luminosité, tous les favoris, ON/OFF, effet en cours avec Stop. La roue et les scènes arrivent au lot 2.

4. **Bouton Stop d'un effet du contrôleur.** Le protocole n'a pas de commande « arrêter l'effet ».
   → Stop renvoie la couleur choisie.

5. **Accent perso « réutilisant la roue chromatique ».** La roue n'existe qu'au lot 2.
   → Mêmes curseurs teinte/saturation que l'accueil, à remplacer par la roue au lot 2.

6. **Palettes « Material Color Utilities ou équivalent local ».**
   → Équivalent local en pur Kotlin : tons CIELAB (L\* = ton Material), sans dépendance. Le contraste WCAG AA (7:1 en contraste élevé) est vérifié par un test pour chaque palette et chaque mode.

7. **Accent dynamique « (on/off) ».**
   → Interprété comme un interrupteur. L'accent suit la couleur choisie dans l'app : le contrôleur ne renvoie jamais son état réel.

8. **Material You + contraste élevé.** Le système ne fournit pas de variante contrastée.
   → Le thème est régénéré à partir de la couleur primaire du système, avec les tons contrastés.

9. **Densité compacte.**
   → Seuls les espacements diminuent ; les cibles tactiles restent à 48 dp (exigence d'accessibilité).

10. **Changement de langue « sans redémarrage ».** AppCompat recrée l'activité, c'est ainsi qu'Android applique une langue.
    → L'app ne redémarre pas, et l'état (connexion, couleur, effet) est conservé, car il vit dans le `LedController`. Le thème, lui, change sans recréer l'activité.

11. **Liens internes `ledlibre://scene/{id}` et `ledlibre://effects`.** Ils ne doivent servir qu'aux widgets, à la tuile et aux raccourcis.
    → Aucun intent-filter : ils passent par un intent explicite vers `MainActivity`. `scene/{id}` ouvre l'éditeur de scène, car les scènes n'existent pas encore. Les liens reçus quand l'app est déjà ouverte (`onNewIntent`) seront gérés au lot 4.

12. **Taille de l'APK.** La release non signée fait 8,5 Mo sans R8 (AppCompat, Navigation, Room), au-dessus de la cible de 8 Mo.
    → Tranché par le mainteneur : la limite de 8 Mo n'est pas prioritaire. R8 reste prévu au lot 5.

13. **Robolectric** (tests Room et navigation) tourne sur le SDK 34 : le SDK 35 sous Robolectric exige Java 21, alors que le projet compile en Java 17.

14. **Trame hex libre.** Limitée à 20 octets (MTU par défaut, sans négociation). Une trame qui suit la précédente de quelques millisecondes la remplace (file conflatée, clé `raw`). Le journal montre ce qui a réellement été écrit.

## Lot 2 — Contrôle (7 décembre 2026)

1. **« ON avec couleur » (`69 96 06 01 01 RR GG BB WW`).** Le sens de l'octet WW est inconnu (canal blanc ? luminosité ?).
   → La trame est construite et testée (`BjProtocol.powerOnWithColor`, WW = 0) et un raccourci « ON + rouge » permet de l'essayer depuis le Diagnostic. Les scènes envoient pour l'instant ON puis la couleur, deux trames dont le fonctionnement est sûr. On passera à la trame unique une fois WW vérifié.

2. **Noms des 10 effets de la famille B.** Ils sont à relever sur le vrai ruban.
   → Noms provisoires « Effet B1 » à « Effet B10 » (`res/values*/effects.xml`), à remplacer.

3. **Ordre des canaux.** La trame BLE est inconnue.
   → L'app permute elle-même les octets avant l'envoi (6 ordres). Si la vraie commande est trouvée, on pourra la préférer.

4. **Calibration et effets du contrôleur.** Le contrôleur calcule lui-même ses effets : la calibration ne peut pas s'y appliquer. Elle s'applique aux couleurs fixes, aux scènes et aux effets maison.

5. **Gamma.** Interrupteur par ruban (gamma 2,2), désactivé par défaut pour garder le rendu de la v1.

6. **Scène « par ruban ou groupe ».** Il n'y a pas encore de groupes (lot 4).
   → Une scène contient un seul état, appliqué au ruban courant. Le modèle (`SceneState`) pourra devenir une liste d'états par cible au lot 4.

7. **Import.** Fusionner ou remplacer ?
   → Le plus simple : l'import remplace favoris et scènes, après une confirmation qui annonce les nombres. L'export se fait depuis Réglages > Sauvegarde ; pas d'export d'une scène seule pour l'instant.

8. **Une scène « éteinte »** n'envoie que OFF, mais retient couleur, luminosité et vitesse pour le prochain allumage.

9. **Accueil : « roue compacte ».** La roue complète est dans Couleur avancée ; l'accueil garde les sliders (plus compacts) et 8 favoris.

10. **Grille d'effets avec aperçu animé** (écran Effets). Non faite au lot 2 : les 32 effets sont des puces nommées. Je propose de la faire au lot 3, avec l'éditeur d'effets et l'option « Réduire les animations ».

11. **30 trames par seconde.** La v1 espaçait les écritures de 12 ms (jusqu'à environ 80 par seconde). Elles sont maintenant espacées d'au moins 34 ms. Les effets maison (une trame toutes les 40 ms) ne changent pas.

12. **Migration Room v1 → v2** automatique (`AutoMigration`), testée. Les schémas sont copiés dans les assets de l'APK de debug seulement, pour ce test.

## Lot 3 — Arrière-plan et effets (7 décembre 2026)

1. **« Un effet maison tourne 30 min écran éteint sans coupure ».** Ce critère ne se vérifie que sur un vrai téléphone.
   → Le service tient un wake lock partiel, limité à 15 min et renouvelé toutes les 10 min, pendant tout effet. Les tests Robolectric vérifient le démarrage, la notification, les actions, le wake lock et l'arrêt automatique, mais pas la durée réelle.

2. **Coupure BLE pendant un effet.** La reconnexion automatique avec backoff est prévue au lot 4.
   → Si le ruban se déconnecte écran éteint, l'effet continue d'être calculé mais les trames ne partent plus, jusqu'à la reconnexion manuelle. Il faudra peut-être avancer la reconnexion si le critère des 30 min échoue sur le terrain.

3. **Effets d'origine.** Police, Feu de cheminée et Aurore boréale sont des effets calculés (aléatoire et sinus), pas des listes d'étapes : ils ne sont donc pas modifiables dans l'éditeur. Lever et Coucher de soleil sont des effets à étapes générés, d'une durée réglable de 5 à 60 min (20 min par défaut).

4. **Vitesse et effets de l'éditeur.** Le curseur de vitesse ne s'applique pas aux effets de l'éditeur : leurs durées sont celles des étapes. La luminosité, elle, s'applique en direct.

5. **Scène avec un effet de l'éditeur.** Pas encore possible. Une scène exportée ne peut pas désigner un effet par son identifiant local ; il faudrait embarquer l'effet dans la scène. À trancher : embarquer, ou référencer par nom ?

6. **Aperçus animés des effets du contrôleur.** Le contrôleur ne renvoie rien : l'aperçu est une simulation d'après le nom de l'effet. La famille B (noms inconnus) pulse en gris.

7. **Mode musique.**
   - L'analyse se fait sur 5 bandes : les basses (20 à 250 Hz) donnent la luminosité, la bande la plus forte donne la teinte dans la palette choisie (arc-en-ciel, chaude, froide). Le gain est automatique, avec un plafond qui décroît lentement.
   - « Son du téléphone » utilise `Visualizer` sur la session 0. Android exige aussi RECORD_AUDIO pour cette source. Certains téléphones refusent, et un message s'affiche alors.
   - Le micro intégré du contrôleur n'est pas proposé : sa trame BLE est inconnue (à capturer dans un log HCI).

8. **Permission de notification** (Android 13+). Elle est demandée au premier lancement d'un effet. Refusée, l'effet tourne quand même, sans notification.

9. **Optimisation de batterie.** L'app ouvre la liste système des optimisations (`ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS`), qui ne demande aucune permission. Elle n'utilise pas la demande directe, qui exige `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`.

10. **Nouvelles permissions** (aucune réseau ; le test du manifest passe toujours) : `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_CONNECTED_DEVICE`, `FOREGROUND_SERVICE_MICROPHONE`, `WAKE_LOCK`, `POST_NOTIFICATIONS`, `RECORD_AUDIO`, `MODIFY_AUDIO_SETTINGS`.
