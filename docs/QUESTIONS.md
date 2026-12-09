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

## Lot 4 — Multi-rubans et automatisation (7 décembre 2026)

1. **Glance et `ACCESS_NETWORK_STATE`** (à trancher). Glance dépend de WorkManager, qui déclare cette permission. Le cahier des charges exige à la fois Glance, « aucune permission ACCESS_NETWORK_STATE ni dépendance qui en ajoute une », et « pas de XML de layout ». Or des widgets sans Glance demanderaient des layouts XML (`RemoteViews`).
   → Glance est gardé et la permission est retirée du manifest fusionné (`tools:node="remove"`). WorkManager n'en a besoin que pour des tâches à contrainte réseau, que l'app ne crée jamais. `ManifestPermissionsTest` garantit qu'elle ne revient pas.
   → À trancher : accepter ce retrait, ou renoncer à Glance (et autoriser des layouts XML pour les widgets).

2. **Trames d'horloge et de programmation du contrôleur.** Elles ne sont que partiellement comprises.
   - Horloge : on suppose le timestamp en gros-boutiste, en heure locale, et le dernier octet à 00.
   - Programmation : on suppose l'octet d'action à 01 pour ON et 00 pour OFF, et le masque de jours avec lundi = bit 0 et bit 7 = activé.
   - Un seul horaire contrôleur est sûr : on ignore si le contrôleur en stocke plusieurs, et comment (numéro d'emplacement ?).
   → Tout est isolé dans `BjProtocol.setClock` / `schedule` / `scheduleDays`, avec un test. À vérifier sur le vrai ruban avec l'écran Diagnostic. Le critère du lot (allumage à 7 h ± 1 min téléphone éteint) en dépend.

3. **Cible des commandes.** « Ruban courant » désigne le dernier ruban utilisé. Changer de cible libère les rubans hors cible, car les connexions BLE simultanées sont limitées. Un horaire, la tuile ou un widget peut viser un autre ruban ou groupe : la cible de l'app change alors le temps de la commande.

4. **Scènes « par ruban ou groupe ».** Une scène reste un état unique, appliqué à toute la cible (chaque ruban avec sa calibration). Des états différents par ruban dans une même scène n'existent pas encore.

5. **Limite de connexions simultanées.** Elle n'est pas mesurée automatiquement. Quand une connexion échoue (GATT 133, 257…) alors que d'autres rubans sont connectés, un message l'évoque. Le nombre réel dépend du téléphone : à noter lors des essais.

6. **Erreur GATT 133.** L'app ferme, attend 600 ms, réessaie 3 fois, puis passe au backoff (1 s, 2 s, 5 s, 10 s, puis 30 s). La reconnexion s'arrête seulement quand l'utilisateur change de cible ou oublie le ruban.

7. **Coucher du soleil.** Il est calculé localement (algorithme NOAA, précis à 1 ou 2 min) depuis une ville de la liste intégrée ou des coordonnées saisies. Sans position, un horaire « au coucher du soleil » ne se déclenche pas.

8. **Alarmes exactes.** `SCHEDULE_EXACT_ALARM` est demandée avec explication, dans un bandeau du Planning. Sans elle, l'alarme est inexacte (`setAndAllowWhileIdle`, quelques minutes de retard possibles). `USE_EXACT_ALARM`, réservée aux réveils, n'est pas utilisée.

9. **Tuile, widgets, raccourcis, intents publics.** Ils agissent sur la « cible de la tuile et des widgets » (Réglages > Intégrations), par défaut le ruban courant. Les intents publics sont ignorés tant que « Autoriser les autres apps » est désactivé, ce qui est le réglage par défaut. Quand l'option est activée, n'importe quelle app peut les envoyer : il n'y a pas de permission personnalisée, c'est le plus simple pour Tasker.

10. **Démarrage du service depuis l'arrière-plan.** Les horaires passent par une alarme exacte, une exemption d'Android. La tuile, les widgets et les intents peuvent être refusés par Android 14+ dans certains cas ; la commande s'exécute quand même tant que le processus vit. À vérifier sur le téléphone.

11. **Nouvelles permissions** : `SCHEDULE_EXACT_ALARM`, `RECEIVE_BOOT_COMPLETED` (reposer les alarmes après un redémarrage).

## Correctif — trames du BJ_LED_M (7 décembre 2026)

Capture HCI de MohuanLED sur un BJ_LED_M (fichier local, non commité). Elle a révélé et corrigé ces trames, chacune verrouillée par `CapturedFramesTest` :

1. **Couleur** : `69 96 05 02 RR GG BB VV`. La v1 n'envoyait que 3 octets alors que la longueur (05) en annonce 4. Le BJ_LED_M lisait une luminosité nulle, la mémorisait et restait noir, même après une coupure de courant.
   → VV = maximum de R, G, B, comme MohuanLED. **À vérifier** : un contrôleur « BJ_LED » plus ancien accepte-t-il aussi ce 4ᵉ octet ? La longueur 05 le laisse penser.
2. **ON avec couleur** : le dernier octet est la luminosité. Il valait 0 par défaut, ce qui rallumait en noir ; il vaut maintenant le maximum de R, G, B.
3. **Horloge** : timestamp Unix **UTC** + décalage horaire en heures. L'app envoyait l'heure locale et 00.
4. **Programmation** : `<slot> <jours> <HH> <MM> <action>`. L'app inversait slot et action : un horaire « allumer » aurait programmé l'emplacement d'extinction.
   → Reste à vérifier : la correspondance bits ↔ jours de la semaine, et si d'autres emplacements existent.
5. **Effets A et B** : trames identiques à celles de MohuanLED.
6. **Secours** : Diagnostic → raccourci « Blanc (secours) » = `69 96 05 02 FF FF FF FF`.

## Correctif — mode musique « son joué par le téléphone » (7 décembre 2026)

1. **Visualizer sur la session 0** (exigé par le cahier des charges) : obsolète depuis Android 10 et muet sur beaucoup de téléphones récents. Il ne capte rien, en particulier quand le lecteur utilise la lecture « offload ».
   → Sur Android 10+, la source « son du téléphone » utilise l'API prévue : la capture de lecture (`AudioPlaybackCapture`). Android affiche alors sa fenêtre d'autorisation de partage, à chaque démarrage. Visualizer reste utilisé sur Android 8 et 9.
   → Limite : les apps qui interdisent la capture (certains services de streaming) restent muettes. L'app le signale après 4 s de silence et propose le micro.
2. **Type du foreground service** : les deux sources passent par RECORD_AUDIO, donc le type « microphone » vaut désormais pour les deux. Avant, la source « son du téléphone » était coupée écran éteint. S'y ajoute le type « mediaProjection » pendant une capture de lecture.
3. **Nouvelle permission** : `FOREGROUND_SERVICE_MEDIA_PROJECTION` (Android 14+), sans rapport avec le réseau.

## Pilotes de contrôleurs et décisions du mainteneur (9 décembre 2026)

1. **Décisions du mainteneur.**
   - Le retrait de `ACCESS_NETWORK_STATE` apporté par Glance est accepté : l'objectif est « aucun pistage, aucun réseau ».
   - Les critères des lots ont été vérifiés sur le vrai ruban (BJ_LED_M).
2. **Pilotes par contrôleur** (demande du mainteneur). Chaque modèle a un pilote compilé dans l'app : détection, trames, capacités. Il n'y a pas de code chargé à l'exécution, pour la sécurité et pour F-Droid. Le choix est automatique, avec une option manuelle par ruban (Room v5). Le guide est dans `CONTRIBUTING.md`.
3. **Pilotes livrés.**
   - **BJ_LED_M** : trames vérifiées par capture, effets A et B, horaires contrôleur. C'est le pilote par défaut pour les autres `BJ_LED_*` et pour les appareils trouvés par leur service EEA0.
   - **BJ_LED classique** (nom exact) : trames d'origine de la v1 (couleur sur 3 octets), effets A seulement, pas d'horaires contrôleur, faute de capture.
   → À vérifier avec un vrai BJ_LED classique : accepte-t-il les effets B, les horaires, la couleur sur 4 octets ? Une capture le dira, et le pilote s'enrichira.
4. **Groupes mixtes.** Chaque ruban reçoit les trames de son pilote. Les capacités affichées (effets B, horaires contrôleur) sont l'union de celles de la cible : un effet B n'est envoyé qu'aux rubans qui savent le jouer.
5. **Démarrage.** Le contrôleur attend la première lecture des appareils (pilotes et calibrations) avant d'envoyer quoi que ce soit, pour qu'un ruban classique ne reçoive jamais les trames du pilote par défaut.
6. **`CONTRIBUTING.md`** : ajouté. Il explique comment ajouter une langue (exigence du lot 1, oubliée jusqu'ici) et un pilote.

## Lot 5 — Finitions (9 décembre 2026)

1. **Allemand, italien, espagnol.** Le cahier des charges exigeait des traductions « relues par un humain, pas de machine brute ».
   → **Tranché par le mainteneur : traductions faites par l'IA (Claude), livrées dans l'app.** Une relecture par un locuteur natif reste bienvenue, mais elle n'est pas bloquante. Les fichiers le signalent en en-tête.
   → Avant écriture, un script vérifie pour chaque langue : toutes les clés présentes, des marqueurs identiques à l'anglais (`%1$s`, `%d`, `%%`), et les quantités de pluriel exigées (one/other en allemand, one/many/other en italien et en espagnol). Le lint (`MissingTranslation`) et `AppLanguagesTest` le garantissent ensuite.
   → Le tutoiement est gardé comme en français (du, tu, tú). Les noms de couleurs pour TalkBack suivent l'ordre de chaque langue : « dunkles Blau », « blu scuro », « azul oscuro ».
   → Fiches Fastlane ajoutées en allemand, italien et espagnol.
2. **Passage TalkBack.** Il est automatisé par `AccessibilityTest` (Robolectric, rendu natif) sur 8 écrans : tout élément actionnable a un libellé, et toute cible cliquable fait au moins 48 dp.
   → Le test a révélé 11 curseurs sans libellé et des cibles trop petites, tous corrigés. Il ne remplace pas un essai réel avec TalkBack, à faire sur le téléphone (critère du lot).
3. **Curseurs Material.** Leur sémantique de réglage est portée par la piste interne (44 dp). La zone de geste est le composant entier, porté à 48 dp par `LabeledSlider`. Le test vérifie donc la taille des éléments cliquables, et le libellé de tous les éléments actionnables.
4. **R8.** L'APK release passe de 8,5 à 3,2 Mo. Les noms d'enums et les sérialiseurs sont conservés, car l'app enregistre des noms d'enums et du JSON.
   → Les tests unitaires ne tournent pas sur l'APK réduit. **Il faut essayer la release sur le téléphone** avant de publier : connexion, couleur, scène, horaire, sauvegarde et restauration.
5. **Signature.** La clé reste chez le mainteneur : secrets GitHub en CI, variables d'environnement en local. Sans elles, la release locale est construite non signée, et le workflow de release échoue explicitement.
6. **detekt et ktlint.** Ils sont branchés sur `build`, avec des baselines pour l'existant (57 et 867 remarques, surtout du style), ce qui permet de les réduire progressivement. Le style suit `android_studio`, avec des lignes de 140 caractères au maximum.
7. **Captures Fastlane.** Elles sont à prendre sur un vrai téléphone (`fastlane/metadata/android/*/images/phoneScreenshots/`).
8. **targetSdk.** Toujours 35, la valeur de la v1. Passer à la dernière version stable demande de monter AGP et Kotlin : je propose un lot dédié, à cause des risques de régression.
9. **États Bluetooth** (exigence de robustesse) :
   - Bluetooth désactivé : carte avec bouton d'activation.
   - Permission bloquée : lien vers les réglages.
   - Ruban introuvable : message existant.
   - Ruban pris par une autre app : Android ne le distingue pas d'un ruban absent, donc après plusieurs échecs sans autre ruban connecté, un message unique évoque les deux causes.

## Couche d'abstraction des pilotes

- **Pilote du ruban introuvable à la connexion** : si la caractéristique attendue par le pilote d'un ruban n'existe pas, la couche BLE essaie les connexions des autres pilotes (comme avant), mais les trames restent celles du pilote du ruban. Option la plus simple ; à revoir si un pilote réel en a besoin.
- **Notifications** : seulement journalisées dans le Diagnostic, pas encore transmises au pilote (aucun pilote actuel n'en reçoit). Si l'abonnement ne répond pas en 1,5 s, la connexion est utilisée quand même.
- **Commande en plusieurs trames** : chaque trame a sa clé (`color`, `color.1`…) dans la file conflatée ; une nouvelle commande remplace l'ancienne trame par trame. Suffisant pour des trames indépendantes ; un protocole à séquence (LEDnetWF) demandera une file dédiée.
- **BJ_LED classique** marqué « non testé » (`UNTESTED`) : ses trames viennent de la v1 et de 8none1/bj_led, pas revérifiées sur un vrai BJ_LED.

## Présentation au premier lancement

- **Qui la voit** : une nouvelle installation. Une installation qui connaît déjà un ruban (mise à jour) ne la voit pas. Une fois terminée ou passée, elle ne revient que par Réglages → « Revoir la présentation ».
- **Ordre** : la présentation passe avant la demande de permission Bluetooth, qui reste l'écran actuel (PermissionGate). « Connecter mon ruban » ouvre ensuite Appareils et lance un scan ; « Passer » et « Plus tard » mènent à l'accueil sans rien demander de plus.
- **Pas d'illustrations** (images, animations) : un ruban arc-en-ciel dessiné et des icônes Material, pour ne pas alourdir l'APK.

## Réveil avec mon alarme

- **Quelle alarme** : `AlarmManager.getNextAlarmClock()`, la prochaine alarme « réveil » du téléphone, quelle que soit l'app qui l'a posée (Horloge le plus souvent). L'écran l'affiche pour que ce soit visible.
- **Alarme trop proche** (moins de minutes que la durée du lever) : pas de lever raccourci, on attend l'alarme suivante. Option la plus simple ; l'écran le dit.
- **Cible** : celle de la tuile et des widgets (Réglages → Intégrations), pour ne pas ajouter un sélecteur de plus.
- **Alarme déplacée ou supprimée** : Android diffuse `NEXT_ALARM_CLOCK_CHANGED` (exemptée des restrictions de diffusion implicite) et l'alarme du lever est reposée ; au déclenchement, on revérifie que l'alarme est toujours dans la fenêtre.

## Suivre l'écran

- **Où** : en tête de l'onglet Effets → Musique (même famille : le ruban suit une source en direct), sans nouvel onglet.
- **Couleur** : moyenne pondérée par la saturation et la luminosité, bandes noires ignorées, lissage fixe (0,6). Pas de réglage exposé pour l'instant : option la plus simple, à ajuster après essais.
- **Un seul mode de capture à la fois** : « suivre l'écran » et « son du téléphone » utilisent chacun leur autorisation de capture ; lancer l'un arrête l'autre.
- **Non vérifié sur téléphone** : Android 14+ peut proposer de ne partager qu'une app ; la capture d'écran est absente des tests Robolectric (seul le calcul de couleur et l'envoi au ruban sont testés).
