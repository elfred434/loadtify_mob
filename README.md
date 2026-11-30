# Loadtify Mobile

Application Android native **100 % autonome (sans serveur)** inspirée de [Downtify](https://github.com/henriquesebastiao/downtify) : collez un lien **Spotify, Deezer, YouTube, YouTube Music, SoundCloud ou Genius.com** (ou recherchez par titre / par paroles) pour écouter en streaming ou télécharger l'audio converti avec sa pochette individuelle haute résolution, son véritable album d'origine et ses paroles synchronisées `.lrc`.

---

## Fonctionnalités principales

- **Résolution multi-plateformes & Affiliation d'album** :
  - **Spotify, Deezer, YouTube / YouTube Music, SoundCloud & Genius.com** : titres, albums, playlists et artistes avec vraies pochettes individuelles 1000×1000.
  - **Classement automatique d'album (`AlbumAffiliationResolver`)** : identifie le véritable album studio parent de chaque titre sans jamais confondre singles, albums et playlists.
  - **Zéro retéléchargement** : tout titre déjà présent dans la bibliothèque est directement rattaché à la playlist de destination sans être retéléchargé.
- **Recherche & Paroles complètes (`Genius.com` · `LRCLIB` · `Kugou` · `NetEase`)** :
  - **Recherche par paroles** : retrouvez une chanson en tapant quelques mots d'un couplet ou refrain, écoutez directement au passage exact et téléchargez en un geste.
  - **Sélecteur interactif & Synchronisation `.LRC`** : choisissez la version de paroles souhaitée, ajustez le décalage temporel en direct (`±0,5 s`) ou lancez l'analyse groupée des paroles manquantes.
- **Moteur d'extraction Turbo embarqué** :
  - `yt-dlp` + `ffmpeg` + `QuickJS` embarqués sur l'appareil (3 téléchargements parallèles).
  - Formats au choix : **M4A (AAC)**, **MP3 (320 kbps)**, **Opus**, **FLAC**.
- **Mises à jour intégrées sans conflit** :
  - Sélection automatique de l'architecture CPU (`arm64-v8a`, `armeabi-v7a`, `x86_64`, `universal`) et vérification cryptographique de signature avant installation.

---

## Gestion des Secrets (GitHub Actions Secrets)

Aucune clé privée, aucun mot de passe, aucun alias de signature et aucun jeton API n'est stocké dans le dépôt. Toute la configuration sensible est injectée exclusivement via **GitHub Settings → Secrets and variables → Actions** :

| Nom du Secret GitHub | Usage |
| :--- | :--- |
| `LOADTIFY_KEYSTORE_BASE64` | Keystore de signature Release encodé en Base64 (décodé en mémoire temporaire isolée puis détruit après signature) |
| `LOADTIFY_KEYSTORE_PASSWORD` | Mot de passe du Keystore Release |
| `LOADTIFY_KEY_ALIAS` | Alias privé de la clé de signature |
| `LOADTIFY_KEY_PASSWORD` | Mot de passe privé de la clé de signature |
| `LOADTIFY_APP_ID` | Identifiant d'application cible injecté à la compilation |
| `LOADTIFY_GITHUB_REPO` | Dépôt cible pour le vérificateur de mises à jour |
| `LOADTIFY_GENIUS_ACCESS_TOKEN` | *(Optionnel)* Jeton Client Access Token Genius.com obfusqué à la compilation |
| `LOADTIFY_RELEASE_TOKEN` | Jeton de gestion des publications CI |
