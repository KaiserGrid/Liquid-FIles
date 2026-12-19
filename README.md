# Liquid Files

**Liquid Files** is a fast, modern Android file manager built with **Kotlin**, **Jetpack Compose**, and **Material Design 3** featuring a translucent **Liquid Glass** aesthetic (Light, Dark, and System themes). It combines an instant Room/SQLite-cached file index with a live background watcher, universal in-app file previews, built-in PDF tools, wireless HTTP/HTTPS LAN file transfer, smart duplicate cleanup, and real Google Drive OAuth 2.0 integration.

| Property | Value |
| :--- | :--- |
| **App Name** | Liquid Files |
| **Package / Application ID** | `com.aistudio.liquidfiles.qplxrz` |
| **Namespace** | `com.example` |
| **Latest Version** | `0.03` (`versionCode = 4`) |
| **SDK Levels** | `minSdk = 24` · `targetSdk = 36` · `compileSdk = 36` |
| **Release APK Artifact** | `LiquidFiles-v0.04-release.apk` (18 MB) |

---

## Features

### ⚡ Fast SQLite File Index & Live Background Watcher
- **Instant Launch from Cache:** Indexed file metadata is persisted in Room/SQLite (`indexed_files` & `index_meta` tables with indices on `parentPath`, `category`, `name`, `lastModified`, and `size`). Launches, Storage Breakdown charts, category counts, and search read from SQLite immediately instead of walking the filesystem on every launch.
- **Live Background Watch (`StorageIndexWatcher`):** Combines a `MediaStore.Files` `ContentObserver` (debounced delta sync using `DATE_MODIFIED`) with `FileObserver` watches across root storage, `Download`, `Documents`, `DCIM`, `Pictures`, `Music`, `Movies`, `Ringtones`, `Podcasts`, and app-managed directories (`received`, `drive_sync`, `pdfs`, `docs`, `archives`).
- **Incremental Mutations:** In-app create, ZIP, PDF export, trash, restore, wireless receive, and Drive download actions update SQLite directly without triggering a full device scan.
- **Smart Full Re-Index:** Runs only when the index is empty, storage permission level upgrades, the cache is older than 6 hours, or the user manually taps **Rescan**.

### 📂 File Browsing, Search & Organization
- **Compact List & Small Grid Views:** Switch smoothly between dense list rows and compact thumbnail cards (Coil image previews), persisted in DataStore.
- **Clickable Breadcrumbs & Multi-Level Navigation:** Jump to any parent directory directly.
- **Instant Fuzzy Search & Quick Filters:** Device-wide filtering across **All**, **Images**, **Videos**, **Audio**, **Documents**, **Apps (APK)**, and **Archives** backed by the SQLite index.
- **Multi-Select Floating Action Bar:** Batch **ZIP compression**, batch **share**, and batch **delete to Trash Bin** with smooth spring animations.
- **Sorting:** Sort by **Name**, **Date**, **Size**, or **Type** (ascending/descending).
- **Starred Files & Trash Bin:** Room-backed bookmarks (tap to open directly in-app) and a soft-delete **Trash Bin** with restore, permanent delete, and empty-all controls.
- **Detailed Properties Sheet:** Displays path, size, MIME type, MD5 checksum, image/video resolution, and EXIF metadata.

### 📊 Interactive Storage Analyzer (Drill-Down)
- Live `StatFs` device disk usage (**Used**, **Free**, and separate **System & Apps** readout).
- Animated Liquid Glass donut chart across 7 buckets: **Videos**, **Images**, **Audio**, **Documents**, **Apps (APK)**, **Archives**, and **Other Files**.
- Tap any category row or chart center readout to drill straight into categorized files and open or manage them in-app.
- Displays live **SQLite cache count, watch status, and last sync timestamp** inside the card.

### 👁️ Universal In-App File Viewers & Quick Preview
- **Images:** Pinch-to-zoom, double-tap zoom, pan, 90° rotate, per-file zoom reset, and Previous/Next sibling preview.
- **Videos:** Built-in `VideoView` + `MediaController`, loop toggle, Previous/Next sibling preview, and external player fallback.
- **Audio:** Built-in `MediaPlayer` with embedded album art & title/artist via `MediaMetadataRetriever`, seek slider, ±10s skip, playback speed (`1×`, `1.25×`, `1.5×`, `2×`), loop toggle, and Previous/Next track navigation.
- **System Media Opening (`ACTION_VIEW`):** Liquid Files registers as a quick-preview handler for `image/*`, `video/*`, and `audio/*` intents from other apps.
- **PDF Suite:** Built-in viewer with **Merge**, **Split**, and **Sign** workflows.
- **Markdown, Text & Code Viewer:** Rendered Markdown plus editable plain-text and source code preview.
- **Archives (`ZIP`/etc.):** Entry listing and Zip-Slip-safe **Extract All**.
- **APK Inspector:** App label, package name, version, min/target SDK, requested permissions, and launch-installer action.
- **Office OOXML Preview:** Extracts readable text previews from `.docx`, `.xlsx`, and `.pptx` XML entries.
- **Hex & ASCII Inspector:** First 1 KB hex dump preview for arbitrary binary files plus external app handoff.

### 📡 Wireless HTTP / HTTPS LAN Transfer
- Built-in local server (`WirelessTransferServer`) supporting both **HTTP** and self-signed **HTTPS** (`SelfSignedCertFactory`) with optional PIN protection and live transfer logs.
- Uses real Android **Storage Access Framework (SAF)** pickers (`OpenDocument` to share any storage file, `OpenDocumentTree` to choose the save directory) — no sample files.
- Includes peer-to-peer upload client with optional self-signed HTTPS trust toggle.

### 🧹 Smart Duplicate Finder
- Scans real indexed files by **hash** or **name** and groups duplicates for quick review and batch cleanup to the Trash Bin.

### ☁️ Google Drive Integration (OAuth 2.0 + API v3)
- **Browser OAuth 2.0 Permission Page (PKCE S256):** Launches Google's real account chooser and Drive permission page (`accounts.google.com`) with redirect URI `com.aistudio.liquidfiles.qplxrz:/oauth2redirect`.
- **Encrypted Token Persistence:** Refresh token, optional Web Client Secret, and pending PKCE verifier are encrypted at rest with an **Android Keystore AES-256-GCM** key (`SecureTokenStore`). Sessions auto-refresh silently on app launch.
- **Quick Android Account Auth:** Secondary native Google Play Services `AuthorizationClient` option when the APK SHA-1 fingerprint is registered in Google Cloud Console.
- **One-Tap Setup Helpers:** The Cloud tab's OAuth Setup dialog provides copy-to-clipboard rows for Package Name, Redirect URI, and the running APK's live SHA-1 fingerprint.
- **Drive Operations:** Browse folders with breadcrumbs, search Drive, view storage quota, create folders, upload via SAF picker, download & open in-app, move files to Drive Trash, and sync.

### 🎨 Theme & About Section
- Full **Light**, **Dark**, and **System** theme support persisted in DataStore.
- Dedicated **About** screen displaying app version (`BuildConfig.VERSION_NAME` / `VERSION_CODE`) and developer profile (**Rokala Krishna / `@KaiserGrid`**) with validated clickable badges (`mailto:` / `https:`).

---

## Project Architecture

```text
app/src/main/java/com/example/
├── MainActivity.kt                        # Navigation shell, edge-to-edge, permissions, ACTION_VIEW & OAuth redirects
├── data/
│   ├── cloud/
│   │   ├── GoogleDriveAuthManager.kt      # OAuth 2.0 PKCE browser flow, Play Services Auth, SHA-1 helper
│   │   ├── GoogleDriveRepository.kt       # Google Drive REST API v3 client
│   │   └── SecureTokenStore.kt            # Android Keystore AES-256-GCM token storage
│   ├── duplicates/
│   │   └── DuplicateFinder.kt             # Hash & filename duplicate scanning engine
│   ├── local/
│   │   ├── FileDao.kt                     # Room DAO (starred, searches, trash, indexed_files, index_meta)
│   │   ├── FileEntity.kt                  # Room entities + SQLite indices
│   │   ├── LiquidFilesDatabase.kt         # Room v3 database + non-destructive MIGRATION_2_3
│   │   └── ThemePreferences.kt            # DataStore preferences (theme, layout mode, Drive/Wireless config)
│   ├── model/                             # FileItem, FileDetails, StorageStats
│   ├── pdf/PdfToolsEngine.kt              # Merge, split, and sign PDF engine
│   ├── permissions/StoragePermissionHelper.kt
│   ├── repository/
│   │   ├── FileRepository.kt              # Storage ops, SQLite index sync, delta sync, analyzer builder
│   │   └── StorageIndexWatcher.kt         # MediaStore ContentObserver + FileObserver live watcher
│   ├── text/TextDocumentRepository.kt     # MIME helpers & text/markdown/code document I/O
│   └── wireless/
│       ├── SelfSignedCertFactory.kt       # Ephemeral TLS certificate generator for HTTPS LAN mode
│       └── WirelessTransferServer.kt      # Embedded HTTP/HTTPS LAN file transfer server
└── ui/
    ├── components/                        # LiquidCard, StorageBreakdownCard, MultiSelectFloatingBar, FilePropertiesBottomSheet
    ├── screens/                           # Home, FileBrowser, StorageAnalyzer, CloudDrive, Starred, WirelessTransfer,
    │                                      # TrashBin, DuplicateFinder, PdfViewer, TextCodeMarkdownViewer,
    │                                      # UniversalFileViewer, AboutScreen
    ├── theme/                             # Color, Theme, Type (Material 3 Liquid Glass palette)
    └── viewmodel/FileExplorerViewModel.kt # Centralized StateFlow state management
```

---

## Tech Stack

- **Language:** Kotlin `2.4.21`
- **UI:** Jetpack Compose (BOM `2024.09.00`), Material 3, Material Icons Extended
- **Persistence:** Room `2.7.0` (SQLite + KSP `2.3.14`), DataStore Preferences `1.1.7`
- **Networking & Serialization:** OkHttp `4.10.0`, Retrofit `2.12.0`, Moshi `1.15.2`
- **Images:** Coil Compose `2.7.0`
- **Auth & Storage APIs:** Jetpack Credentials `1.5.0`, Google Play Services Auth `21.3.0`, Google ID `1.1.1`, AndroidX DocumentFile `1.0.1`
- **Security:** Android Keystore AES-256-GCM encryption, Zip-Slip path traversal guards, CSRF OAuth `state` validation, URL scheme validation (`https:` / `mailto:`)

---

## Setup & Google Drive OAuth Configuration

### 1. Storage Permissions
On first launch, Liquid Files prompts for:
- **All Files Access** (`MANAGE_EXTERNAL_STORAGE`) for full directory browsing, analyzer accuracy, duplicate detection, and live `FileObserver` watching, **or**
- **Media Only** (`READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_AUDIO`) for MediaStore-scoped browsing and previews.

### 2. Google Drive OAuth Setup
1. Open the [Google Cloud Console](https://console.cloud.google.com/) and enable the **Google Drive API**.
2. Configure the **OAuth consent screen** (External or Internal) and add scopes:
   - `https://www.googleapis.com/auth/drive.readonly`
   - `https://www.googleapis.com/auth/drive.file`
   - `email`, `profile`
3. Create an OAuth Client ID:
   - **Recommended for Browser Permission Page:** Create an **Android** (with Custom URI scheme enabled) or **Web/Desktop** OAuth Client ID. Copy your Client ID into **Cloud tab → Settings (`⚙`)**.
   - **Redirect URI:** `com.aistudio.liquidfiles.qplxrz:/oauth2redirect`
   - **Package Name:** `com.aistudio.liquidfiles.qplxrz`
   - **APK SHA-1:** Copy directly from **Cloud tab → Settings → APK SHA-1**.
4. Tap **Sign in with Google (Permission Page)** to open Google's consent screen and redirect straight back into Liquid Files.

> **Environment Variable (Optional):** You can also supply `GOOGLE_WEB_CLIENT_ID` at build time via environment variables (see `.env.example`). Never commit secrets or API keys.

---

## Building & Signing

```bash
# Debug build
./gradlew :app:assembleDebug

# Release build (provide your real upload keystore via environment variables)
KEYSTORE_PATH=/path/to/upload.jks \
STORE_PASSWORD=<store-password> \
KEY_PASSWORD=<key-password> \
./gradlew :app:assembleRelease
```

Release output: `app/build/outputs/apk/release/app-release.apk`

> **Note:** The prebuilt artifact APKs (`v0.01`, `v0.02`, `v0.04`) saved in the workspace artifacts directory were signed with ephemeral temporary upload keys that were deleted immediately after each build. Always re-sign with your own persistent production keystore before Play Store distribution or in-place upgrade chains.

---

## Future Scope (Daily-Driver Roadmap)

### High Priority — Core File Manager Ergonomics
- **Full File Operations Suite:** Cut/Copy/Paste, Move across folders & volumes, Rename (single & batch regex rename), Create New Folder/File, and operation progress/cancellation notifications.
- **Background WorkManager Sync:** Schedule periodic low-power MediaStore delta syncs when the app is closed so the SQLite index stays fresh even after hours of camera/download activity.
- **Multi-Tab / Dual-Pane Mode:** Side-by-side folders on tablets/foldables (`WindowSizeClass` canonical layouts) and switchable tabs on phones for effortless drag-and-drop file moves.
- **SD Card & USB OTG Support:** Full SAF tree mounting for external SD cards and USB flash drives with unified browsing and free-space analytics.
- **SQLite FTS4/FTS5 Full-Text Search:** Upgrade `indexed_files` search to SQLite FTS for sub-10 ms fuzzy search across 50,000+ files and optional indexed content search for `.txt`/`.md`/`.pdf`.

### Media & Viewer Upgrades
- **Media3 (ExoPlayer) Migration:** Replace `VideoView` / `MediaPlayer` with Jetpack Media3 for broader codecs (MKV, FLAC, Opus, HDR), subtitles (`.srt`/`.vtt`), swipe brightness/volume gestures, Picture-in-Picture (PiP), and background audio playback with a media notification.
- **Swipeable Gallery Pager:** Replace Prev/Next buttons in the image viewer with a `HorizontalPager` featuring smooth swipe transitions, filmstrip thumbnails, and EXIF overlay toggle.
- **Enhanced Archive Engine:** Support creating/extracting password-protected **ZIP**, **7z**, **RAR**, and **TAR.GZ** archives with per-file browsing without extracting the whole archive.
- **Built-in Syntax Highlighting:** Token-level syntax highlighting and find-in-file for the code viewer, plus side-by-side Markdown edit/preview.

### Cloud, Sync & Network Protocols
- **Multi-Cloud Expansion:** Add **OneDrive**, **Dropbox**, **Google Photos**, and **Nextcloud / WebDAV**.
- **LAN / Network Shares:** Support **SMB (v2/v3)**, **SFTP**, and **FTP/FTPS** clients to browse NAS drives and home PCs directly.
- **Two-Way Selective Folder Sync:** Mirror chosen local folders with Google Drive (Wi-Fi-only / charging constraints, conflict resolution: keep newest / keep both / prompt).
- **Offline Drive Pinning & Background Transfer Queue:** Resumable uploads/downloads with progress notifications and offline cache management.
- **QR Code Pairing for Wireless Transfer:** Display a scannable QR code containing the LAN URL and one-time PIN for instant phone-to-PC/phone pairing.

### Security & Privacy
- **Encrypted App Vault / Safe Folder:** Biometric-locked (`BiometricPrompt`) AES-256-GCM vault storing sensitive files encrypted on disk with hidden thumbnails.
- **App Lock & Auto-Lock Timeout:** Optional fingerprint/PIN lock on launch or resume.
- **Secure Shredding:** Multi-pass overwrite option for sensitive permanent deletes inside Trash Bin.
- **Permission & Risk Audit:** Highlight large stale APK downloads, duplicate WhatsApp/Telegram media, and unused cache folders in the Storage Analyzer.

### UX Polish & Daily-Driver Extras
- **Home Screen Widgets (Glance):** Storage usage widget, quick-launch search bar, and pinned folders/files shortcuts.
- **App Shortcuts & Quick Settings Tile:** Quick tile to toggle the Wireless LAN server directly from Android's notification shade.
- **Undo Snackbars & Haptics:** Instant undo after move/rename/delete actions plus subtle haptic ticks during multi-select and swipe gestures.
- **Large Files & Old Downloads Cleaner:** One-tap analyzer views for files > 100 MB, empty folders, screenshots older than 90 days, and duplicate media bursts.
- **Full Localization & Accessibility Pass:** Externalize remaining hardcoded strings to `strings.xml`, switch deprecated icons to `AutoMirrored` variants, and add TalkBack semantic labels across custom charts.

---

## Developer

- **Name:** Rokala Krishna (`@KaiserGrid`)
- **Bio:** An Engineer with Developer's Syndrome
- **Location:** Hyderabad
- **Interests:** Web Development · Python · Machine Learning · Android App Development
- **Links:** [Email](mailto:krishna.tech.2say@gmail.com) · [LinkedIn](https://www.linkedin.com/in/rokala-krishna-551490129/) · [GitHub](https://github.com/KaiserGrid/) · [Medium](https://medium.com/@krishna.tech.2say) · [ORCID](https://orcid.org) · [X](https://x.com)
