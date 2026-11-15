# Lumio TV

Lecteur IPTV personnel pour **Xiaomi Mi Box** (Android TV), pensé pour démarrer et zapper plus vite que les applications IPTV habituelles, en ne chargeant **que les langues qu'on regarde**.

Tout se pilote à la télécommande (D-pad, OK, Retour), avec un focus toujours visible.

## Fonctionnalités

| Espace | Ce qui existe |
|---|---|
| **Compte** | Compte Xtream (serveur, identifiant, mot de passe), vérifié auprès du serveur et **chiffré sur la box** (Android Keystore). |
| **Langues** | Langue de chaque catégorie déduite de son nom (`|FR|`, `|EU| FRANCE …`, `VOD - … [FR]`, `SRS - … [QC]`…). Seules les catégories des langues cochées sont téléchargées et gardées. |
| **Direct** | Catégories et chaînes avec logos, cache local (affichage sans réseau), zapping haut / bas en boucle, bandeau numéro / logo / nom, EPG « en cours / ensuite » demandé chaîne par chaîne (jamais `xmltv.php`). |
| **Films** | Grille d'affiches, fiche (résumé, durée, année, note), lecture avec avance / recul de 10 s. |
| **Séries** | Fiche avec saisons et épisodes, lecture, « Épisode suivant » à la fin d'un épisode. |
| **Lecture** | Media3 / ExoPlayer, panneau **son et sous-titres** (langue retenue d'une lecture à l'autre, sous-titres désactivés par défaut). |
| **MX Player** | Bouton de secours sur les films et épisodes. MX Player reçoit une adresse locale (`127.0.0.1`) sans identifiants : Lumio TV relaie le flux. |
| **Diagnostic** | Dernières synchronisations (Direct, Films, Séries), volumes chargés, durée, liste des requêtes faites, EPG de la session. |

Quelques chiffres mesurés sur une Mi Box 4 (Android 9), abonnement réel, langues FR + EN :

- démarrage de l'application : **~1,1 s** ;
- synchronisation du Direct : **108 catégories, 8 742 chaînes en ~7 s** ;
- zapping : première image en **0,5 à 2,5 s** ;
- changement de piste audio : **< 50 ms**.

## Stack

- Kotlin 2.0, **Jetpack Compose for TV** (`androidx.tv:tv-material`)
- **Media3 / ExoPlayer** (lecture HLS et `.ts`)
- **Room** (cache local) avec KSP
- **Coil** (logos et affiches redimensionnés à la taille d'affichage)
- Coroutines, `HttpURLConnection` et `org.json` (pas de bibliothèque réseau)
- `minSdk 28` (Android 9), `targetSdk 34`

## Prérequis

Pas d'Android Studio : tout se fait en ligne de commande.

- **JDK 17** — de préférence [Eclipse Temurin](https://adoptium.net). Sur ce Mac, le JDK Homebrew a une bibliothèque de polices cassée qui fait échouer KSP ; `scripts/deploy` choisit Temurin en priorité.
- **Android SDK** en ligne de commande (`brew install --cask android-commandlinetools`) avec `platforms;android-34` et `build-tools;34.0.0`.
- **adb** (`brew install --cask android-platform-tools`) et une Mi Box avec le **débogage réseau** activé.

## Compiler et installer sur la Mi Box

```bash
scripts/deploy
```

Le script :

1. trouve le JDK 17 et le SDK Android (et crée `local.properties`, ignoré par git, si besoin) ;
2. compile la **version optimisée** (R8, signée avec la clé de debug — application personnelle, installée à la main) ;
3. trouve la box : variable `LUMIO_BOX`, sinon une box déjà connectée, sinon la découverte réseau (mDNS) ;
4. installe l'APK par adb.

Pour viser une box précise :

```bash
LUMIO_BOX=192.168.1.40:5555 scripts/deploy
```

## Tests

```bash
./gradlew test
```

Tests unitaires sur la logique pure : détection de langue (avec de vrais noms de catégories du fournisseur), décodage et sélection de l'EPG, libellés des pistes audio et sous-titres.

## Sécurité et vie privée

- Les identifiants IPTV ne sont **jamais** dans le code, le dépôt, les tests ni les journaux (logcat compris) : ils sont saisis sur la box et chiffrés avec une clé du Keystore Android.
- Les journaux de Media3 sont coupés (ils contiendraient l'URL du flux, qui porte les identifiants).
- MX Player passe par un **relais local** : ni Android ni MX Player ne voient l'URL réelle.
- `local.properties`, `.env`, les dossiers de build et les fichiers de travail de l'agent (`.claude/`) sont ignorés par git.

## Organisation du code

```
app/src/main/java/com/lumio/tv/
├── account/      compte Xtream : écran, vérification, stockage chiffré
├── language/     détection de langue, écran « Mes langues », choix enregistré
├── xtream/       client HTTP Xtream, appels player_api.php, URLs des flux
├── data/         base Room : Direct, Films, Séries, rapports de synchronisation
├── live/         Direct : synchronisation, écran, lecture avec zapping
├── epg/          EPG « en cours / ensuite » : logique, cache, affichage
├── catalog/      synchronisation et écran à affiches communs aux Films et Séries
├── vod/          Films : fiche, lecture, MX Player, relais local
├── series/       Séries : fiche, saisons, épisodes
├── player/       lecteur commun Media3, panneau son et sous-titres
├── diagnostic/   écran Diagnostic
└── home/         accueil (Direct, Films, Séries, réglages)
```

## Méthode de travail

Le projet avance **une étape à la fois**, selon [`PLAN.md`](PLAN.md) (source de vérité : objectifs, étapes, critères « Terminé quand », journal). Chaque étape est déployée sur la Mi Box et validée à la télécommande avant de passer à la suivante. Les règles de l'agent de code sont dans [`CLAUDE.md`](CLAUDE.md) / [`AGENTS.md`](AGENTS.md).

### Avancement

- [x] 1 · Squelette et installation
- [x] 2 · Lecteur intégré
- [x] 3 · Compte Xtream
- [x] 4 · Choix des langues
- [x] 5 · Chaînes filtrées, cache et Diagnostic
- [x] 6 · Zapping
- [x] 7 · EPG en cours et suivant
- [x] 8 · Films (Xtream) et secours MX Player
- [x] 9 · Séries (Xtream)
- [x] 10 · Pistes audio et sous-titres
- [ ] 11 · M3U, chaînes en direct
- [ ] 12 · M3U, films et séries
- [ ] 13 · Reprise de lecture
- [ ] 14 · Favoris
- [ ] 15 · Recherche
- [ ] 16 · Plusieurs comptes
- [ ] 17 · Rafraîchissement automatique

## Licence

Projet personnel, sans licence publique pour l'instant.
