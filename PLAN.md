# Lumio TV : plan du projet

## 1. Le projet

**En une phrase.**
Lumio TV permet à Moussa de regarder son abonnement IPTV sur sa Mi Box, en ne chargeant que les langues qu'il utilise. L'application démarre et change de chaîne bien plus vite que Smarters Pro.

**Qui l'utilise.**
- Moussa seul, sur sa Xiaomi Mi Box (Android TV), à la télécommande.

**Le scénario idéal.**
1. Premier lancement : Moussa ajoute un compte, soit en Xtream (serveur, identifiant, mot de passe), soit avec un lien M3U.
2. L'application télécharge uniquement la liste des catégories et repère leur langue dans leur nom (« FR | Sport », « [AR] News »…). Moussa coche FR et EN.
3. Seuls les contenus FR et EN sont téléchargés et gardés sur la box. Les autres langues ne sont jamais chargées.
4. Lancements suivants : l'accueil affiche en moins de 2 secondes les espaces Direct, Films et Séries, avec une rangée Favoris.
5. Il ouvre « FR Sport », lance beIN 1, puis passe à beIN 2 avec la flèche bas sans quitter le lecteur. Un bandeau indique le programme en cours et le suivant.
6. Il lance un film, l'arrête à 40 min, et le reprend plus tard au même endroit.

**In scope (V1).**
- Comptes Xtream et M3U, avec plusieurs comptes possibles et passage de l'un à l'autre.
- Filtre de langue global, détecté dans le nom des catégories et appliqué au Direct, aux Films et aux Séries.
- Chargement uniquement des catégories retenues, gardées en cache sur la box. Rafraîchissement par un bouton « Actualiser », puis automatique en arrière-plan.
- Direct : liste par catégorie, lecteur intégré, zapping haut/bas, EPG limité au programme en cours et au suivant.
- Films et Séries : catalogue, fiche, lecture, saisons et épisodes.
- Bouton de secours « Ouvrir avec MX Player » sur les films et les épisodes, quand le lecteur intégré lit l'image sans le son.
- Favoris, reprise de lecture, recherche par nom.
- Écran Diagnostic : ce qui a été chargé, combien d'éléments, en combien de temps.

**Out of scope (V1).**
- Grille EPG complète, replay (catch-up), enregistrement.
- Contrôle parental, profils, synchronisation entre appareils.
- MX Player pour le Direct (le Direct passe toujours par le lecteur intégré).
- Publication sur le Play Store, version téléphone ou tablette.

**L'application doit**
- Démarrer depuis son cache local sans attendre le réseau.
- Se piloter entièrement à la télécommande, avec un focus toujours visible.
- Afficher un message clair si le serveur ne répond pas ou si les identifiants sont faux.

**L'application ne doit jamais**
- Télécharger les contenus d'une langue non retenue. Exception : un lien M3U doit être lu en entier, mais rien n'est conservé hors filtre.
- Charger l'EPG complet du fournisseur (pas de xmltv.php).
- Charger un fichier M3U entier en mémoire d'un seul bloc.
- Écrire les identifiants dans le code, le dépôt ou les journaux (logcat compris).

**Où vit la vérité.**
- Catalogue (chaînes, films, séries) : l'API Xtream (`player_api.php`) ou le fichier M3U, avec une copie filtrée dans la base locale Room.
- Comptes et identifiants : stockage chiffré sur la box.
- Langues retenues, favoris, positions de lecture : base locale sur la box.
- EPG : demandé à l'API chaîne par chaîne (`get_short_epg`), avec un cache court (environ 30 min).

**Repères techniques Xtream.**
- Authentification : `player_api.php?username=…&password=…` (renvoie user_info et server_info).
- Catégories : `action=get_live_categories`, `get_vod_categories`, `get_series_categories`.
- Contenus d'une catégorie : `action=get_live_streams&category_id=…`, `get_vod_streams&category_id=…`, `get_series&category_id=…`.
- Détails : `get_vod_info&vod_id=…`, `get_series_info&series_id=…`, `get_short_epg&stream_id=…`.
- Flux : `/live/{user}/{pass}/{id}.ts` (ou `.m3u8`), `/movie/{user}/{pass}/{id}.{ext}`, `/series/{user}/{pass}/{id}.{ext}`.
- Les titres EPG renvoyés par `get_short_epg` sont souvent encodés en base64.

**Détection de langue.**
- Préfixe lu dans le nom de catégorie (ou le `group-title` en M3U) : `FR |`, `FR:`, `FR -`, `|FR|`, `[FR]`, `FR ` suivi d'un mot…
- Les catégories sans préfixe reconnu vont dans un groupe « Autres », désactivé par défaut.
- Format réel du fournisseur (constaté à l'étape 4) : les préfixes sont surtout des régions (`|EU|`, `|NA|`, `|AM|`, `|AF|`, `|AS|`) ou des pays (`|UK|`, `|DE|`…). Décision de Moussa : la langue est déduite du code puis, pour une région, du pays qui suit (`|EU| FRANCE …` → FR, `|NA| USA …` → EN, `|NA| CANADA FR` → FR). Les cas douteux vont dans « Autres ».
- Films (constaté à l'étape 8) : les catégories sont du type « VOD - ACTION [FR] » ; la langue vient du code entre crochets en fin de nom, sinon du premier mot (« VOD - FRENCH 4K »), sinon de l'écriture arabe. « [MULTISUB] » et les cas douteux vont dans « Autres ».
- Séries (constaté à l'étape 9) : même format « SRS - DRAME [FR] » ; « [QC] » (Québec) = FR.
- MX Player (décision de Moussa, étape 8) : Android et MX Player journalisent l'URL qu'on leur passe ; Lumio TV leur donne donc une adresse locale sans identifiants (`http://127.0.0.1:…/v/<jeton>`) et relaie le flux lui-même.
- La détection est faite par du code et doit être couverte par des tests unitaires sur des noms réels.

**Contraintes.**
- Kotlin, Jetpack Compose for TV, Media3/ExoPlayer, Room, coroutines. Pas d'IA dans l'application.
- Matériel modeste (Mi Box, peu de mémoire) : logos et affiches redimensionnés au chargement, listes paresseuses, parsing M3U en flux.
- Pas d'Android Studio : JDK 17 et outils Android en ligne de commande, compilation avec le Gradle wrapper, installation par adb en Wi-Fi sur la Mi Box (déjà reliée à l'ordinateur).
- Application installée à la main (sideload), pas de Play Store.

**Questions ouvertes.**
- Version d'Android de la Mi Box : à lire par adb au début de l'étape 1 pour fixer le `minSdk`.
- Format de flux préféré pour le Direct (`.ts` ou `.m3u8`) : à tester à l'étape 5 sur l'abonnement réel.

## 2. Comment on travaille

- Une étape à la fois.
- Chaque étape se termine par quelque chose de visible et testable sur la Mi Box, à la télécommande.
- L'application fonctionne après chaque étape.
- L'agent ne construit que l'étape en cours.
- Moussa valide l'étape (« Étape N validée ») avant de passer à la suivante.

## 3. Progress

- [x] Étape 1 : Squelette et installation
- [x] Étape 2 : Lecteur intégré
- [x] Étape 3 : Compte Xtream
- [x] Étape 4 : Choix des langues
- [x] Étape 5 : Chaînes filtrées, cache et Diagnostic
- [x] Étape 6 : Zapping
- [x] Étape 7 : EPG en cours et suivant
- [x] Étape 8 : Films (Xtream) et secours MX Player
- [x] Étape 9 : Séries (Xtream)
- [x] Étape 10 : Pistes audio et sous-titres
- [ ] Étape 11 : M3U, chaînes en direct
- [ ] Étape 12 : M3U, films et séries
- [ ] Étape 13 : Reprise de lecture
- [ ] Étape 14 : Favoris
- [ ] Étape 15 : Recherche
- [ ] Étape 16 : Plusieurs comptes
- [ ] Étape 17 : Rafraîchissement automatique

## 4. Les étapes

### Étape 1 : Squelette et installation
- **Objectif :** une application Lumio TV vide, installée sur la Mi Box, et une commande unique pour compiler et installer.
- **Pourquoi :** valider toute la chaîne ordinateur → compilation → Mi Box avant d'écrire la moindre fonctionnalité.
- **Ce qu'on ajoute :** installation du JDK 17 et des outils Android en ligne de commande si absents. Projet Gradle Kotlin + Compose for TV, nom « Lumio TV », bannière Android TV (320×180) et icône. Script `scripts/deploy` qui compile en debug, se connecte en adb à la Mi Box et installe. Lecture de la version Android de la box (`adb shell getprop ro.build.version.sdk`) pour fixer le `minSdk`.
- **Terminé quand :** je lance `scripts/deploy` → la bannière « Lumio TV » apparaît sur l'accueil de la Mi Box → je l'ouvre à la télécommande → je vois « Lumio TV » sur fond sombre → Retour ramène à l'accueil Android TV.
- **Pas encore :** aucun accès réseau, aucun écran autre que l'écran d'accueil, aucune base de données.
- **Focus :** le script de déploiement fonctionne du premier coup sur l'ordinateur de Moussa ; la bannière s'affiche bien dans le launcher.

### Étape 2 : Lecteur intégré
- **Objectif :** lire un flux vidéo en plein écran avec Media3/ExoPlayer.
- **Pourquoi :** vérifier que la lecture fonctionne sur la Mi Box avant de brancher l'IPTV.
- **Ce qu'on ajoute :** écran Lecteur plein écran ; un bouton « Test lecture » sur l'accueil qui lance un flux HLS de test public ; indicateur de chargement ; message si la lecture échoue.
- **Terminé quand :** j'appuie sur « Test lecture » → la vidéo démarre en moins de 5 s avec le son → OK met en pause et reprend → Retour revient à l'accueil.
- **Pas encore :** pas de compte, pas d'URL IPTV, pas de zapping, pas de bandeau d'information.
- **Focus :** fluidité de la lecture sur la Mi Box ; libération du lecteur en quittant l'écran.

### Étape 3 : Compte Xtream
- **Objectif :** enregistrer et vérifier un compte Xtream.
- **Pourquoi :** c'est la porte d'entrée de toutes les données.
- **Ce qu'on ajoute :** écran « Ajouter un compte » (serveur, identifiant, mot de passe) utilisable au clavier de la télécommande ; appel d'authentification `player_api.php` ; stockage chiffré des identifiants ; au lancement, s'il n'y a pas de compte, ouverture directe de cet écran.
- **Terminé quand :** je saisis un mauvais mot de passe → « Identifiants refusés ». Je saisis un serveur injoignable → « Serveur injoignable ». Je saisis mes vrais identifiants → « Connecté, expire le JJ/MM/AAAA ». Je relance l'application → je ne dois pas ressaisir mes identifiants.
- **Pas encore :** pas de téléchargement de catégories ni de chaînes, un seul compte, pas de M3U.
- **Focus :** aucun identifiant dans logcat ; saisie confortable à la télécommande.

### Étape 4 : Choix des langues
- **Objectif :** détecter les langues présentes et laisser Moussa choisir les siennes.
- **Pourquoi :** c'est le cœur de la promesse : ne charger que ce qui sert.
- **Ce qu'on ajoute :** téléchargement de `get_live_categories` uniquement ; détection du préfixe de langue (règles du §1) avec tests unitaires ; écran « Mes langues » qui liste les langues détectées avec leur nombre de catégories, plus « Autres » ; enregistrement du choix ; écran accessible depuis les réglages.
- **Terminé quand :** après connexion, je vois par exemple « FR (42 catégories), EN (35), AR (60), Autres (12) » → je coche FR et EN → je relance l'application → FR et EN sont toujours cochés. `./gradlew test` passe, avec au moins 15 noms de catégories réels de mon abonnement dans les tests.
- **Pas encore :** pas de téléchargement des chaînes, pas de films ni de séries.
- **Focus :** fiabilité de la détection sur les vrais noms de catégories ; la liste des catégories n'est jamais stockée pour les langues non cochées.

### Étape 5 : Chaînes filtrées, cache et Diagnostic
- **Objectif :** naviguer dans les chaînes des langues retenues et les lire, depuis un cache local.
- **Pourquoi :** c'est le premier vrai usage quotidien, et la preuve que l'approche est plus rapide que Smarters.
- **Ce qu'on ajoute :** téléchargement de `get_live_streams&category_id=…` pour les seules catégories retenues ; base Room ; écran Direct (catégories, puis chaînes avec logos redimensionnés) ; lecture d'une chaîne dans le lecteur de l'étape 2 ; bouton « Actualiser » ; écran Diagnostic (date de la dernière synchronisation, nombre de catégories et de chaînes chargées, durée, liste des requêtes faites).
- **Terminé quand :** j'ouvre Direct → je ne vois que des catégories FR et EN → j'ouvre une catégorie → je lance une chaîne → elle joue avec le son. Je ferme puis relance l'application → la liste s'affiche en moins de 2 s, même Wi-Fi coupé. Le Diagnostic ne montre aucune requête pour une catégorie AR ou « Autres ».
- **Pas encore :** pas de zapping, pas d'EPG, pas de films ni de séries, pas de rafraîchissement automatique.
- **Focus :** temps d'ouverture ; mémoire utilisée par les logos ; choix `.ts` ou `.m3u8` selon ce qui démarre le plus vite (noter le résultat dans le Log).

### Étape 6 : Zapping
- **Objectif :** changer de chaîne sans quitter le lecteur.
- **Pourquoi :** c'est le geste le plus fréquent devant la télé.
- **Ce qu'on ajoute :** haut/bas pendant la lecture → chaîne précédente/suivante de la même catégorie ; bandeau en bas avec numéro, logo et nom, qui disparaît après 4 s ; touche OK pour réafficher le bandeau.
- **Terminé quand :** je lance une chaîne → j'appuie 5 fois sur bas → je passe 5 chaînes, chacune démarre en moins de 3 s → le bandeau affiche chaque fois le bon nom → arrivé en fin de catégorie, bas revient à la première chaîne.
- **Pas encore :** pas d'EPG dans le bandeau, pas de liste de chaînes superposée à la vidéo.
- **Focus :** aucune fuite de lecteur en zappant vite ; appuis répétés rapides gérés proprement.

### Étape 7 : EPG en cours et suivant
- **Objectif :** savoir ce qui passe, sans charger l'EPG complet.
- **Pourquoi :** c'est utile au quotidien, et c'est souvent ce qui ralentit les autres applications.
- **Ce qu'on ajoute :** appel `get_short_epg&stream_id=…` à la demande (chaîne affichée ou sélectionnée) ; décodage base64 des titres ; cache d'environ 30 min ; affichage du programme en cours (avec barre de progression) et du suivant, dans le bandeau et sous la chaîne sélectionnée dans la liste.
- **Terminé quand :** je sélectionne une chaîne dans la liste → je vois « En cours : … (20:45 - 22:30) » et « Ensuite : … ». En lecture, OK affiche le même EPG dans le bandeau. Une chaîne sans EPG affiche « Programme indisponible » sans erreur. Le Diagnostic ne montre aucun appel à `xmltv.php`.
- **Pas encore :** pas de grille, pas de replay, pas de rappel de programme.
- **Focus :** l'EPG ne ralentit jamais l'affichage de la liste (chargement asynchrone).

### Étape 8 : Films (Xtream) et secours MX Player
- **Objectif :** parcourir et regarder les films des langues retenues.
- **Pourquoi :** deuxième usage principal de l'abonnement.
- **Ce qu'on ajoute :** accueil à trois espaces (Direct, Films, Séries grisé) ; `get_vod_categories` filtré par le même choix de langues ; `get_vod_streams` par catégorie retenue ; grille d'affiches redimensionnées ; fiche film (`get_vod_info` : résumé, durée, année) ; lecture dans le lecteur intégré avec avance et retour rapides ; bouton « Ouvrir avec MX Player » sur la fiche (intent `ACTION_VIEW` vers le package MX Player installé, masqué si MX Player est absent).
- **Terminé quand :** j'ouvre Films → je ne vois que des catégories FR et EN → j'ouvre un film → je vois sa fiche → « Lire » démarre le film avec le son → droite/gauche avancent et reculent de 10 s. Sur un film qui joue sans le son dans le lecteur intégré, « Ouvrir avec MX Player » le lit avec le son.
- **Pas encore :** pas de séries, pas de reprise de lecture, pas de favoris, pas de recherche.
- **Focus :** mémoire des grilles d'affiches ; noter dans le Log les formats audio qui posent problème.

### Étape 9 : Séries (Xtream)
- **Objectif :** parcourir et regarder les séries des langues retenues.
- **Pourquoi :** termine le catalogue Xtream.
- **Ce qu'on ajoute :** `get_series_categories` filtré ; `get_series` par catégorie retenue ; fiche série (`get_series_info`) avec saisons et épisodes ; lecture d'un épisode ; épisode suivant proposé à la fin ; bouton MX Player comme pour les films.
- **Terminé quand :** j'ouvre Séries → catégories FR/EN seulement → j'ouvre une série → je choisis la saison 2 → je lance l'épisode 3 → il joue → à la fin, « Épisode suivant » lance l'épisode 4.
- **Pas encore :** pas de reprise de lecture, pas de favoris, pas de M3U.
- **Focus :** navigation saisons/épisodes fluide à la télécommande.

### Étape 10 : Pistes audio et sous-titres
- **Objectif :** changer la langue du son et les sous-titres pendant la lecture.
- **Pourquoi :** certains films et séries ont plusieurs versions (VF, VO) et des sous-titres intégrés ; demandé par Moussa (fonction présente dans Smart IPTV).
- **Ce qu'on ajoute :** pendant la lecture d'un film, d'un épisode ou d'une chaîne, une touche (appui long sur OK en Direct, où bas sert au zapping) ouvre un petit panneau listant les pistes audio (langue, format) et les sous-titres (langue, ou « Désactivés »). Sous-titres désactivés par défaut. Le choix de langue est retenu et appliqué d'office aux lectures suivantes quand la piste existe.
- **Terminé quand :** je lance un film qui a plusieurs pistes → j'ouvre le panneau → je passe de VO à VF et le son change en moins de 2 s → j'active des sous-titres français, ils s'affichent → je les désactive. Je lance un autre film → la VF est choisie d'office.
- **Pas encore :** pas de sous-titres externes (fichiers .srt téléchargés), pas de réglage de taille ni de décalage des sous-titres.
- **Focus :** seules les pistes présentes dans le fichier du fournisseur sont proposées ; panneau pilotable à la télécommande avec focus visible.

### Étape 11 : M3U, chaînes en direct
- **Objectif :** utiliser un lien M3U à la place d'un compte Xtream, pour le Direct.
- **Pourquoi :** le fournisseur donne aussi des liens M3U.
- **Ce qu'on ajoute :** choix du type de compte (Xtream ou M3U) dans « Ajouter un compte » ; téléchargement du M3U lu en flux, ligne par ligne ; détection de langue sur `group-title` ; seules les entrées des langues retenues sont stockées ; les entrées live alimentent les écrans Direct existants ; les données du Diagnostic indiquent la taille du fichier et la durée du parsing.
- **Terminé quand :** j'ajoute mon lien M3U → je vois l'écran « Mes langues » avec les langues du fichier → je coche FR → l'espace Direct affiche les chaînes FR → elles jouent, avec zapping. Le Diagnostic indique le nombre d'entrées lues et conservées.
- **Pas encore :** pas de films ni de séries M3U, pas d'EPG pour le M3U (afficher « Programme indisponible »).
- **Focus :** mémoire pendant le parsing d'un gros fichier (pas de crash sur un fichier de plus de 50 Mo).

### Étape 12 : M3U, films et séries
- **Objectif :** retrouver les films et séries d'un compte M3U.
- **Pourquoi :** parité avec Xtream.
- **Ce qu'on ajoute :** tri des entrées selon leur URL (`/movie/` → Films, `/series/` → Séries, sinon Direct) ; regroupement des épisodes par nom de série, saison et épisode (motifs du type `S01E03` dans le titre) ; affichage dans les écrans Films et Séries existants (fiche réduite au titre et à l'affiche si disponible).
- **Terminé quand :** avec mon compte M3U, l'espace Films liste des films FR qui jouent ; l'espace Séries liste des séries FR, et une série affiche ses épisodes rangés par saison.
- **Pas encore :** pas de reprise de lecture, pas de favoris.
- **Focus :** qualité du regroupement des épisodes ; les entrées non reconnues ne font pas planter l'écran.

### Étape 13 : Reprise de lecture
- **Objectif :** reprendre un film ou un épisode là où il a été arrêté.
- **Pourquoi :** fonctionnalité demandée en V1.
- **Ce qu'on ajoute :** enregistrement de la position toutes les 10 s et à la sortie du lecteur ; à la réouverture, choix « Reprendre à 40:12 » ou « Depuis le début » ; rangée « Continuer » sur l'accueil (contenus commencés, non terminés) ; un contenu vu à plus de 95 % est considéré comme terminé.
- **Terminé quand :** je lance un film → je l'arrête vers 10 min → je relance l'application → la rangée « Continuer » montre le film → « Reprendre » repart à la bonne minute, à 10 s près.
- **Pas encore :** pas de reprise pour le Direct, pas de favoris.
- **Focus :** position conservée même si l'application est tuée pendant la lecture.

### Étape 14 : Favoris
- **Objectif :** retrouver ses contenus préférés en un clic.
- **Pourquoi :** fonctionnalité demandée en V1.
- **Ce qu'on ajoute :** appui long sur OK (ou bouton sur la fiche) pour ajouter ou retirer une chaîne, un film ou une série des favoris ; rangée Favoris en haut de l'accueil ; catégorie « Favoris » en tête de la liste Direct, utilisable avec le zapping.
- **Terminé quand :** j'ajoute 3 chaînes, 1 film et 1 série aux favoris → ils apparaissent dans la rangée Favoris de l'accueil → dans Direct > Favoris, je zappe entre mes 3 chaînes → je retire une chaîne → elle disparaît partout.
- **Pas encore :** pas de réorganisation manuelle des favoris.
- **Focus :** les favoris survivent à un « Actualiser ».

### Étape 15 : Recherche
- **Objectif :** trouver une chaîne, un film ou une série par son nom.
- **Pourquoi :** fonctionnalité demandée en V1.
- **Ce qu'on ajoute :** écran Recherche accessible depuis l'accueil ; saisie au clavier de la télécommande ; recherche dans la base locale uniquement (donc limitée aux langues retenues), insensible aux accents et à la casse ; résultats groupés par Direct, Films et Séries.
- **Terminé quand :** je tape « bein » → je vois les chaînes beIN dans le groupe Direct en moins de 1 s → je tape « inception » → le film apparaît dans Films → je le sélectionne → sa fiche s'ouvre.
- **Pas encore :** pas de recherche vocale, pas de recherche côté serveur.
- **Focus :** rapidité sur la base locale.

### Étape 16 : Plusieurs comptes
- **Objectif :** gérer plusieurs abonnements Xtream ou M3U.
- **Pourquoi :** fonctionnalité demandée en V1.
- **Ce qu'on ajoute :** écran Comptes (liste, ajouter, supprimer, compte actif) ; données en cache, langues, favoris et reprises rangés par compte ; changement de compte depuis les réglages.
- **Terminé quand :** j'ai un compte Xtream et un compte M3U → je passe de l'un à l'autre → les catégories et favoris affichés changent → je supprime un compte → ses données disparaissent de la base (vérifiable dans le Diagnostic).
- **Pas encore :** pas de fusion de plusieurs comptes dans une même liste.
- **Focus :** aucune donnée d'un compte ne s'affiche dans l'autre.

### Étape 17 : Rafraîchissement automatique
- **Objectif :** garder le catalogue à jour sans y penser.
- **Pourquoi :** le cache ne doit pas vieillir, sans ralentir le lancement.
- **Ce qu'on ajoute :** rafraîchissement en arrière-plan avec WorkManager, une fois par jour et au lancement si le cache a plus de 24 h ; l'interface reste utilisable pendant ce temps ; le Diagnostic indique la date et le résultat du dernier rafraîchissement.
- **Terminé quand :** je modifie la date de la dernière synchronisation pour la vieillir de 25 h (option de debug dans le Diagnostic) → je relance → l'accueil s'affiche immédiatement depuis le cache → quelques secondes plus tard, le Diagnostic indique une nouvelle synchronisation réussie.
- **Pas encore :** rien au-delà de la V1.
- **Focus :** aucun blocage de l'interface pendant le rafraîchissement ; un échec réseau garde le cache existant.

## 5. File map

| Fichier | Rôle | Depuis |
|---|---|---|
| `PLAN.md` | plan du projet | départ |
| `AGENTS.md` / `CLAUDE.md` | règles de travail de l'agent | départ |
| `README.md` | présentation du projet : fonctionnalités, prérequis, déploiement, sécurité, avancement | après l'étape 10 |
| `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties` | configuration Gradle du projet | étape 1 |
| `gradle/libs.versions.toml` | versions des plugins et bibliothèques (AGP 8.7.3, Kotlin 2.0.21, Compose BOM, tv-material, Media3 1.4.1, JUnit 4.13.2 pour les tests, KSP, Room 2.6.1, Coil 2.7.0) | étape 1, modifié étapes 2, 4 et 5 |
| `gradlew`, `gradle/wrapper/` | Gradle wrapper 8.11.1 | étape 1 |
| `.gitignore` | exclut builds, `local.properties` et `.env` | étape 1 |
| `scripts/deploy` | compile la version optimisée (R8, clé de debug), trouve la Mi Box (`LUMIO_BOX`, sinon mDNS), installe par adb ; préfère le JDK Temurin | étape 1, modifié étape 5 |
| `app/build.gradle.kts` | module app : `minSdk 28`, `targetSdk 34`, Compose, release optimisée signée avec la clé de debug | étape 1, modifié étape 5 |
| `app/proguard-rules.pro` | règles R8 (vides : les bibliothèques fournissent les leurs) | étape 5 |
| `app/src/main/AndroidManifest.xml` | activité unique, lanceur Android TV, bannière, permission INTERNET, HTTP non chiffré autorisé (serveurs Xtream), service du relais MX Player | étape 1, modifié étapes 2, 3 et 8 |
| `app/src/main/java/com/lumio/tv/MainActivity.kt` | activité unique, navigation compte / langues / accueil / Direct / Films / fiche / Diagnostic / lecteurs | étape 1, modifié étapes 2 à 8 |
| `app/src/main/java/com/lumio/tv/LumioApplication.kt` | dépendances partagées (base, synchro, EPG), Coil (caches réduits), journaux Media3 coupés | étape 5, modifié étape 7 |
| `app/src/main/java/com/lumio/tv/account/XtreamAccount.kt` | modèle du compte (masqué dans `toString`), libellé d'expiration | étape 3 |
| `app/src/main/java/com/lumio/tv/account/AccountStore.kt` | stockage chiffré du compte (AES-GCM, clé Android Keystore) | étape 3 |
| `app/src/main/java/com/lumio/tv/account/XtreamAuth.kt` | authentification `player_api.php` : refusé / injoignable / inactif / OK | étape 3, modifié étape 4 |
| `app/src/main/java/com/lumio/tv/account/AccountScreen.kt` | écran « Ajouter un compte », champs pilotables à la télécommande | étape 3 |
| `app/src/main/java/com/lumio/tv/xtream/XtreamHttp.kt` | GET HTTP commun vers Xtream (délais, taille max, aucun journal) | étape 4 |
| `app/src/main/java/com/lumio/tv/xtream/XtreamApi.kt` | `get_live_categories`, `get_live_streams`, `get_short_epg`, `get_vod_categories`, `get_vod_streams`, `get_vod_info` | étape 4, modifié étapes 5, 7 et 8 |
| `app/src/main/java/com/lumio/tv/xtream/XtreamUrls.kt` | URL d'une chaîne (`.ts`) ou d'un film, jamais journalisées | étape 5, modifié étape 8 |
| `app/src/main/java/com/lumio/tv/data/` | base Room : catégories, chaînes, état de synchro, journal des requêtes (sans URL) | étape 5 |
| `app/src/main/java/com/lumio/tv/live/LiveSync.kt` | synchronisation du Direct (catégories retenues seulement, 6 requêtes en parallèle) | étape 5 |
| `app/src/main/java/com/lumio/tv/live/LiveScreen.kt` | écran Direct : catégories, chaînes avec logos, EPG sous la chaîne sélectionnée, Actualiser, retour du lecteur sur la chaîne | étape 5, modifié étapes 6 et 7 |
| `app/src/main/java/com/lumio/tv/live/LivePlayerScreen.kt` | lecture du Direct : zapping haut/bas en boucle (séparateurs sautés), bandeau (numéro, logo, nom, EPG) masqué après 4 s, OK le réaffiche, appui long sur OK = son et sous-titres | étape 6, modifié étapes 7 et 10 |
| `app/src/main/java/com/lumio/tv/diagnostic/DiagnosticScreen.kt` | écran Diagnostic : synchros Direct et Films, requêtes, EPG de la session (0 × xmltv.php) | étape 5, modifié étapes 7 et 8 |
| `app/src/main/java/com/lumio/tv/epg/Epg.kt` | logique pure EPG : décodage base64 des titres, choix en cours / suivant | étape 7 |
| `app/src/main/java/com/lumio/tv/epg/EpgRepository.kt` | `get_short_epg` à la demande, cache mémoire ~30 min, nouvelle tentative, journal de session | étape 7 |
| `app/src/main/java/com/lumio/tv/epg/EpgViews.kt` | affichage « En cours / Ensuite » avec barre de progression, chargement asynchrone | étape 7 |
| `app/src/test/java/com/lumio/tv/epg/EpgLogicTest.kt` | tests du décodage et du choix en cours / suivant | étape 7 |
| `app/src/main/java/com/lumio/tv/data/VodEntities.kt`, `VodDao.kt` | tables Room des films ; rapports de synchro séparés par espace | étape 8 |
| `app/src/main/java/com/lumio/tv/catalog/CatalogSync.kt`, `CatalogStores.kt` | synchronisation commune Films / Séries (catégories retenues seulement) | étape 8, remplacé étape 9 |
| `app/src/main/java/com/lumio/tv/catalog/PosterCatalogScreen.kt` | écran catalogue commun Films / Séries : catégories et grille d'affiches redimensionnées | étape 8, remplacé étape 9 |
| `app/src/main/java/com/lumio/tv/data/SeriesEntities.kt`, `SeriesDao.kt` | tables Room des séries (base v3) | étape 9 |
| `app/src/main/java/com/lumio/tv/series/SeriesDetailScreen.kt` | fiche série : saisons, épisodes, MX Player par épisode, titres d'épisodes nettoyés | étape 9 |
| `app/src/main/java/com/lumio/tv/vod/MovieDetailScreen.kt` | fiche film (`get_vod_info`), boutons Lire et MX Player | étape 8 |
| `app/src/main/java/com/lumio/tv/vod/VodPlayerScreen.kt` | lecture d'un film ou d'un épisode : OK pause, droite/gauche ±10 s, bas = son et sous-titres, barre, « Épisode suivant » | étape 8, modifié étapes 9 et 10 |
| `app/src/main/java/com/lumio/tv/player/tracks/TrackPanel.kt` | panneau « Son et sous-titres » (Retour le ferme au premier appui) | étape 10 |
| `app/src/main/java/com/lumio/tv/player/tracks/TrackLabels.kt` | libellés des pistes : langue en français, format, canaux, libellé utile du fichier | étape 10 |
| `app/src/main/java/com/lumio/tv/player/tracks/TrackPrefs.kt` | langues audio et sous-titres retenues (sous-titres désactivés par défaut) | étape 10 |
| `app/src/test/java/com/lumio/tv/player/TrackLabelsTest.kt` | tests des libellés, dont des libellés réels des fichiers | étape 10 |
| `app/src/main/java/com/lumio/tv/vod/ExternalPlayer.kt` | détection et ouverture de MX Player | étape 8 |
| `app/src/main/java/com/lumio/tv/vod/LocalRelay.kt` | relais HTTP local (127.0.0.1, jeton aléatoire, Range) : MX Player ne voit jamais les identifiants | étape 8 |
| `app/src/main/java/com/lumio/tv/vod/RelayService.kt` | service de premier plan qui garde le relais en vie pendant la lecture dans MX Player | étape 8 |
| `app/src/main/java/com/lumio/tv/language/LanguageDetector.kt` | langue déduite du préfixe, du pays (régions) ou du code final entre crochets (films) | étape 4, modifié étape 8 |
| `app/src/main/java/com/lumio/tv/language/Languages.kt` | noms affichés des langues | étape 4 |
| `app/src/main/java/com/lumio/tv/language/LanguagePrefs.kt` | langues retenues (seul le choix est stocké) | étape 4 |
| `app/src/main/java/com/lumio/tv/language/LanguagesScreen.kt` | écran « Mes langues » | étape 4 |
| `app/src/test/java/com/lumio/tv/language/LanguageDetectorTest.kt` | tests de détection sur les noms réels de l'abonnement (Direct et Films) | étape 4, modifié étape 8 |
| `app/src/main/java/com/lumio/tv/home/HomeScreen.kt` | accueil : trois espaces (Direct, Films, Séries grisé), état du compte et des langues, réglages | étape 2, modifié étapes 3, 4, 5 et 8 |
| `app/src/main/java/com/lumio/tv/player/PlayerScreen.kt` | lecteur plein écran Media3 (un seul lecteur réutilisé), tampon réglé pour le zapping, langues retenues appliquées, panneau des pistes, chargement, pause, erreur, libération | étape 2, modifié étapes 6 et 10 |
| `app/src/main/res/drawable/banner.xml` | bannière Android TV 320×180 (vectorielle) | étape 1 |
| `app/src/main/res/drawable/ic_launcher_foreground.xml`, `mipmap-anydpi-v26/ic_launcher.xml` | icône adaptative | étape 1 |
| `app/src/main/res/values/` | nom, couleurs, thème sombre | étape 1 |

## 6. Log

Une ligne par étape terminée.

- 2026-11-15 — Étape 1 : squelette Kotlin + Compose for TV, bannière et icône vectorielles, `scripts/deploy`. Mi Box 4 = Android 9 (SDK 28) → `minSdk 28`. Installé sur 192.168.1.40:5555. Validée par Moussa.
- 2026-11-15 — Étape 2 : lecteur Media3 1.4.1 (exoplayer, hls, ui) + permission INTERNET. Flux de test HLS public (Mux, H.264 + AAC). Sur la Mi Box : décodeur matériel `OMX.amlogic.avc`, première image ~3 s après l'appui, pause/reprise et libération du lecteur vérifiées par adb. Les captures adb n'affichent pas la vidéo (couche matérielle) : vérification visuelle à faire à l'écran. Correctif : la surbrillance du bouton se perdait au retour du lecteur. Validée par Moussa.
- 2026-11-15 — Étape 3 : compte Xtream. Aucune nouvelle bibliothèque (HttpURLConnection, org.json, Android Keystore). `usesCleartextTraffic` activé car les serveurs Xtream sont souvent en http. Testé sur la Mi Box avec un faux serveur local (demo/demo) : « Identifiants refusés », « Serveur injoignable », « Connecté, expire le 31/12/2026 », relance sans ressaisie. Fichier enregistré chiffré, aucun identifiant dans logcat. Données de test effacées de la box. Correctif après test réel : le serveur du fournisseur refuse les identifiants par un HTTP 513 sans contenu (style XUI) ; un code non standard sans contenu ou `auth: 0` = « Identifiants refusés », le code HTTP est affiché pour les autres réponses inattendues. Validée par Moussa avec le vrai compte.
- 2026-11-15 — Étape 4 : choix des langues. Les préfixes réels du fournisseur sont des régions (`|EU|`, `|NA|`…), d'où la décision de déduire la langue du pays (voir §1). Sur 365 catégories du Direct : EN 81, AR 77, ES 36, FR 27, Autres 34 (cas douteux : `|EU| DISNEY+ PPV`, `|EU| DAZN LA LIGA`, `|EU| BE DAZN PPV`, `|EU| SWISS HD`, langues d'Inde…). Pays d'Afrique francophone (Sénégal, Mali, Congo/Gabon, Cameroun, C+ Afrique) classés FR. JUnit ajouté (tests uniquement). `./gradlew test` : 6 tests, 50+ noms réels. Accès à « Mes langues » par un bouton de l'accueil (pas encore d'écran Réglages). Seul le choix est stocké, jamais les catégories. Validée par Moussa.
- 2026-11-15 — Étape 5 : Direct filtré, cache Room, Diagnostic. Ajouts : Room 2.6.1 + KSP, Coil 2.7.0 (logos). Synchro EN+FR : 1 + 108 requêtes, 108 catégories, 8 742 chaînes (FR 2 041, EN 6 701), 6 à 7 s ; aucune requête hors FR/EN (vérifié dans la base). **Format du Direct : `.ts`** (première image 0,3 à 1,1 s, moyenne ~0,6 s) plutôt que `.m3u8` (0,7 à 1,3 s, ~1 s), mesuré sur TF1, France 2, France 3. Démarrage : la version debug mettait ~7,5 s, d'où le passage de `scripts/deploy` à une version optimisée R8 (~1,1 s ; liste du Direct ~0,23 s après l'entrée). JDK : le freetype de Homebrew pointe vers `/usr/lib/libhvf.dylib` absent de ce macOS et fait planter KSP ; JDK Temurin 17 installé dans `~/Library/Java/JavaVirtualMachines` (choix de Moussa). Journaux Media3 coupés (ils contiendraient l'URL). Remarque : le fournisseur insère des fausses chaînes séparatrices (« ##### GENERAL ##### »), laissées telles quelles. Validée par Moussa.
- 2026-11-15 — Étape 6 : zapping. Un seul ExoPlayer réutilisé (le flux est remplacé, le lecteur n'est jamais recréé). Le bandeau suit chaque appui ; le flux n'est chargé que 250 ms après le dernier appui (5 appuis rapides = 1 seul chargement, vérifié). Tampon : lecture dès 1 s reçue au lieu de 2,5 s, tampon plafonné à 32 Mo / 30 s. Première image mesurée sur une trentaine de zaps : 0,5 à 2,5 s en général, un cas à ~3,3 s (chaîne lente côté fournisseur). Mémoire stable (30 à 50 Mo après 60 zaps, pas de fuite). Bouclage haut/bas vérifié (1/11 ↔ 11/11). En direct, OK réaffiche le bandeau (la pause reste sur la vidéo de test). Correctif après test de Moussa : le bouclage manquait dans la liste des chaînes (bas sur la dernière ne faisait rien) et, dans le lecteur, il retombait sur une fausse chaîne séparatrice « ##### … ##### » qui ne joue jamais. Désormais : bas sur la dernière chaîne de la liste ramène à la première, et le zapping saute les séparateurs (vérifié : 3 → … → 11 → 2). Validée par Moussa.
- 2026-11-15 — Étape 7 : EPG en cours et suivant. `get_short_epg&limit=4` demandé seulement pour la chaîne sélectionnée (après 400 ms d'arrêt) ou affichée en lecture ; jamais `xmltv.php`. Format réel du fournisseur : `{"epg_listings":[…]}`, titres en base64, `start_timestamp`/`stop_timestamp` en secondes Unix. Cache mémoire ~30 min, redemandé à la fin du programme. Correctif en cours d'étape : des échecs immédiats (~30 ms, connexion réutilisée fermée par le serveur) ; une nouvelle tentative immédiate les supprime, puis réessai à 30 s. Chaîne sans EPG (ex. TF1+ Star Academy, liste vide) : « Programme indisponible ». 13 tests unitaires (7 EPG). Pas de nouvelle bibliothèque. Validée par Moussa.
- 2026-11-15 — Étape 8 : Films (Xtream) et secours MX Player. Catégories de films au format « VOD - … [FR] » : détection étendue (code final entre crochets) ; FR 17, EN 9, Autres 16. Synchro FR+EN : 27 requêtes, 26 catégories, 23 960 films, 3,4 s. Base Room v2 (le cache Direct est reconstruit au premier passage). Fiche `get_vod_info` (résumé, durée, année, note, genre). Lecture : OK pause, droite/gauche ±10 s, vérifié avec son. Affiches décodées à la taille de la carte (Coil) : ~45 Mo après défilement de la grille. MX Player (version gratuite installée) : Android et MX Player journalisaient l'URL avec identifiants ; sur décision de Moussa, relais local 127.0.0.1 + service de premier plan ; vérifié : film lu avec son dans MX, avance OK, 0 identifiant dans logcat, service arrêté au retour. Formats audio : aucun problème rencontré sur les films testés (à compléter au fil de l’usage). Validée par Moussa.
- 2026-11-15 — Plan : ajout de l'étape 10 « Pistes audio et sous-titres » à la demande de Moussa ; les anciennes étapes 10 à 16 deviennent 11 à 17.
- 2026-11-15 — Étape 9 : Séries (Xtream). Catégories « SRS - … [FR] » ; [QC] ajouté comme FR ; FR 22, EN 6, Autres 11. Synchro FR+EN : 29 requêtes, 28 catégories, 9 444 séries, 9 s. Base Room v3 (caches Films et Direct reconstruits au premier passage). Synchro et écran catalogue mis en commun Films / Séries (`catalog/`). Fiche série `get_series_info` (saisons, épisodes, titres nettoyés du nom de la série). Test sur « 13 Reasons Why » (le fournisseur n'a que les saisons 1 et 4) : S4 E3 lu avec son → à la fin « Épisode suivant » → S4 E4 lu. MX Player par épisode via le relais local, 0 identifiant dans logcat. Correctifs : au retour d'une fiche, la catégorie repassait à la première (Films et Direct aussi concernés, corrigé partout) ; le Diagnostic s'ouvrait parfois sur la mauvaise section. Validée par Moussa.
- 2026-11-16 — Étape 10 : pistes audio et sous-titres. Panneau dans le lecteur commun : bas (films, épisodes) ou appui long sur OK (Direct). Langues retenues dans les préférences et appliquées à chaque lecture (`setPreferredAudioLanguage` / `setPreferredTextLanguage`) ; sous-titres désactivés par défaut. Test sur « VOD - FRENCH 4K » (VF + VO + sous-titres VFF, VFQ, anglais) : changement de piste audio en 40 à 48 ms ; sous-titres français affichés puis désactivés ; VO choisie d'office au film suivant après l'avoir sélectionnée ; retour en VF, film suivant en VF sans sous-titres. Correctifs pendant l'étape : le lecteur interceptait les flèches du panneau ; le premier Retour ne faisait que sortir le focus du panneau (comportement de Compose sur TV) ; après un appui long en Direct, OK ne réaffichait plus le bandeau. Préférences laissées sur VF, sous-titres désactivés. Pas de nouvelle bibliothèque. Validée par Moussa.
