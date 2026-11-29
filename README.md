# Loadtify Mobile (`com.elfred434.loadtify`)

Application Android native **100 % autonome (sans serveur)** inspirée de [Downtify](https://github.com/henriquesebastiao/downtify) : collez un lien **Spotify, Deezer, YouTube, YouTube Music ou SoundCloud** (ou recherchez directement un titre) pour télécharger l'audio converti avec sa pochette haute résolution, ses tags complets et ses paroles synchronisées `.lrc`, puis écoutez hors-ligne dans le lecteur intégré.

**Aucun compte Spotify, aucun abonnement Premium et aucune clé API ne sont requis.**

---

## Fonctionnalités principales

- **Résolution multi-plateformes sans clé API** :
  - **Spotify** (`open.spotify.com/embed` + OpenGraph) : titres, albums, playlists et artistes avec pochettes 640 px.
  - **Deezer** (API publique) : recherche instantanée, tendances mondiales (Charts), aperçu audio 30 s, albums et playlists avec pochettes 1000 px.
  - **YouTube / YouTube Music / SoundCloud** : vidéos individuelles et playlists complètes.
  - **Partage Android (`ACTION_SEND`)** : depuis Spotify, Deezer ou YouTube, appuyez sur **Partager → Loadtify** pour lancer directement l'analyse.
- **Moteur d'extraction embarqué sur l'appareil** :
  - Intègre `yt-dlp` + `ffmpeg` + `QuickJS` directement dans l'APK (`youtubedl-android`), avec algorithme de correspondance par durée et pénalisation des versions *live/karaoké*.
  - Formats au choix : **M4A (AAC)**, **MP3 (320 kbps)**, **Opus**, **FLAC**.
  - Intégration automatique des métadonnées, de la pochette carrée et export optionnel vers le dossier public `Music/Loadtify`.
  - Bouton de mise à jour directe du moteur `yt-dlp` (canal *Nightly*) dans les paramètres sans réinstaller l'APK.
- **Lecteur hors-ligne natif (Media3 / ExoPlayer)** :
  - Lecture en arrière-plan, contrôles sur l'écran de verrouillage et écouteurs Bluetooth.
  - **Paroles synchronisées (Karaoké)** récupérées automatiquement depuis **LRCLIB** avec défilement temps réel.
  - Favoris, playlists locales personnalisées, recherche instantanée.
- **Mises à jour intégrées sans conflit de package** :
  - Vérification automatique des nouvelles versions sur **GitHub Releases**.
  - Sélection automatique de l'APK correspondant à l'architecture CPU du téléphone (`arm64-v8a`, `armeabi-v7a`, `x86_64` ou `universal`).
  - Pré-vérification du `packageName`, du `versionCode` monotone et de l'empreinte `SHA-256` du certificat de signature avant lancement de l'installateur Android.

---

## Architecture & Garantie « Zéro Conflit de Package »

Sur Android, l'erreur *« L'application n'a pas été installée car le package entre en conflit avec un package existant »* survient lorsqu'un build CI utilise une clé debug éphémère, un `FileProvider` générique ou un `versionCode` incohérent. Loadtify élimine ces 4 causes :

1. **Identifiant unique dédié** : `com.elfred434.loadtify` (et `.debug` isolé pour le développement local).
2. **Autorité `FileProvider` dynamique** : `${applicationId}.fileprovider`.
3. **Numéro de build strictement croissant** : `versionCode = 10000 + GITHUB_RUN_NUMBER`.
4. **Certificat de signature Release fixe dans GitHub Actions Secrets** :
   - Empreinte publique `SHA-256` :
     `B0:7A:9D:D0:C1:B1:32:DA:65:61:70:A5:FE:62:E4:5B:29:9D:C7:EB:67:BD:B4:73:2D:2D:CF:EA:BB:D6:61:04`

### Secrets GitHub Actions configurés

| Secret | Rôle |
| :--- | :--- |
| `LOADTIFY_KEYSTORE_BASE64` | Keystore PKCS12 RSA-2048 encodé en Base64 pour signer tous les APK Release |
| `LOADTIFY_KEYSTORE_PASSWORD` | Mot de passe du Keystore |
| `LOADTIFY_KEY_ALIAS` | Alias de la clé de signature (`loadtify_release_key`) |
| `LOADTIFY_KEY_PASSWORD` | Mot de passe de la clé |
| `LOADTIFY_APP_ID` | Identifiant de package verrouillé (`com.elfred434.loadtify`) |
| `LOADTIFY_RELEASE_TOKEN` | Jeton de publication automatique des GitHub Releases |

---

## Compilation CI/CD (GitHub Actions)

Chaque `push` sur `main`, chaque tag `v*` ou déclenchement manuel (**Actions → Build & Release Loadtify APK → Run workflow**) :
1. Exécute les tests unitaires (`./gradlew testDebugUnitTest`).
2. Compile et signe les APK Release par architecture (`arm64-v8a`, `armeabi-v7a`, `x86_64`, `x86` et `universal`).
3. Vérifie cryptographiquement chaque signature avec `apksigner verify`.
4. Publie automatiquement une **GitHub Release** prête à être téléchargée ou installée depuis l'application (**Paramètres → Mises à jour**).
