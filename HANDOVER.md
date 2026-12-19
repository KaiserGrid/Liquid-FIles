# Engineering Handover Document — Liquid Files

**Document Date:** 2026-12-16  
**Current Release:** `v0.04` (`versionCode = 4`, `versionName = "0.04"`)  
**Application ID:** `com.aistudio.liquidfiles.qplxrz` (`namespace = "com.example"`)  
**Status:** Feature-complete, verified compiling (`compile_applet`), release APK built & saved in artifacts (`LiquidFiles-v0.04-release.apk`, 18 MB).

---

## 1. Executive Summary

Liquid Files is a native Android file explorer built in **Kotlin + Jetpack Compose (Material 3)** with a Liquid Glass design system. Across iterative releases (`v0.01` → `v0.04`), the app has evolved from a UI prototype into a fully functional real-storage file manager with:
- **Zero sample/mock data** anywhere in the codebase.
- **Persistent Room/SQLite file index (`v3`)** with non-destructive migration (`MIGRATION_2_3`) and instant cold-start loading.
- **Live background storage watcher** (`MediaStore` `ContentObserver` + directory `FileObserver`s) pushing incremental updates straight into SQLite.
- **Real Google Drive integration** via both **Browser OAuth 2.0 PKCE (S256)** permission page and **Play Services `AuthorizationClient`**, with Keystore AES-256-GCM encrypted refresh tokens.
- **Universal in-app viewers** (Image, Video, Audio, PDF Suite, Rendered Markdown/Code/Text, ZIP inspector/extractor, APK inspector, Office OOXML text preview, Binary Hex dump) + incoming `ACTION_VIEW` handling for `image/*`, `video/*`, and `audio/*`.
- **Wireless HTTP/HTTPS LAN transfer server** using real SAF document/folder pickers.
- **Smart Duplicate Finder**, **Trash Bin**, **File Properties + MD5/EXIF**, **Storage Analyzer drill-down**, **Multi-select batch actions**, **Light/Dark/System themes**, and an **About** screen for Rokala Krishna (`@KaiserGrid`).

---

## 2. Release Artifact History

Artifacts live in `.aistudio/artifacts/brain/f9ef86fc-2241-4126-923d-f8d37da93306/`:

| Artifact | Version | Code | Key Highlights |
| :--- | :---: | :---: | :--- |
| `LiquidFiles-v0.01-release.apk` | `0.01` | `1` | Initial release with Light theme, Liquid Glass UI, PDF Suite, Markdown/Code viewer, Duplicate Finder, Trash Bin, Wireless server |
| `LiquidFiles-v0.02-release.apk` | `0.02` | `2` | Fixed analyzer/permissions/filters, removed all sample data, added universal viewers, quick audio/image/video preview, `ACTION_VIEW` intents, About screen |
| `LiquidFiles-v0.04-release.apk` | `0.03` | `3` | **Current.** Added Room SQLite `indexed_files` + `index_meta` cache, live `StorageIndexWatcher`, instant cold-start loading, and Google Drive browser OAuth 2.0 PKCE permission page + encrypted refresh tokens |

> **Important Signing Warning:** All three APKs above were signed using **ephemeral temporary upload keys** generated in `/tmp/` and deleted immediately after build (`trap 'rm -f "$KS"' EXIT`). Because each APK has a different temporary signing certificate, installing `v0.04` over `v0.02` requires uninstalling the previous version first. For production/Play Store use, set up a permanent upload keystore and inject `KEYSTORE_PATH`, `STORE_PASSWORD`, and `KEY_PASSWORD` in CI/CD or the Secrets panel. **Never modify `signingConfigs` in `app/build.gradle.kts` or `debug.keystore*`.**

---

## 3. Repository & Component Map

### Root Configuration
- `settings.gradle.kts` — `rootProject.name = "Liquid Files"`, includes `:app`.
- `app/build.gradle.kts` — `applicationId = "com.aistudio.liquidfiles.qplxrz"`, `versionCode = 4`, `versionName = "0.04"`, `minSdk = 24`, `targetSdk = 36`, `compileSdk = 36`, `GOOGLE_WEB_CLIENT_ID` BuildConfig field (defaults to `""`).
- `gradle/libs.versions.toml` — Central version catalog (Kotlin `2.4.21`, AGP `9.1.1`, KSP `2.3.14`, Compose BOM `2024.09.00`, Room `2.7.0`, OkHttp `4.10.0`, Coil `2.7.0`, Credentials `1.5.0`, Play Services Auth `21.3.0`, DocumentFile `1.0.1`).
- `app/src/main/AndroidManifest.xml` — Permissions (`INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `READ_MEDIA_IMAGES/VIDEO/AUDIO`, legacy `READ/WRITE_EXTERNAL_STORAGE` `maxSdkVersion=32`, `MANAGE_EXTERNAL_STORAGE`), `launchMode="singleTask"`, `requestLegacyExternalStorage="true"`, `FileProvider`, `ACTION_VIEW` filters for `image/*`, `video/*`, `audio/*`, and OAuth redirect filter `com.aistudio.liquidfiles.qplxrz:/oauth2redirect`.
- `metadata.json` — Platform metadata synced with `app_name = "Liquid Files"`.
- `.env.example` — Commented placeholder for optional `GOOGLE_WEB_CLIENT_ID`.

### Data Layer (`app/src/main/java/com/example/data/`)
| File | Responsibility |
| :--- | :--- |
| `local/FileEntity.kt` | Room entities: `StarredFileEntity`, `RecentSearchEntity`, `TrashFileEntity`, `IndexedFileEntity` (5 indices), `IndexMetaEntity` |
| `local/FileDao.kt` | Reactive `Flow` queries, batch upserts, prefix deletes, `replaceAllIndexedFiles` `@Transaction`, meta read/write |
| `local/LiquidFilesDatabase.kt` | Room database `v3` (`liquid_files_db`) with `MIGRATION_2_3` preserving starred files and trash bin |
| `local/ThemePreferences.kt` | DataStore prefs: `AppThemeMode`, `BrowserLayoutMode`, `storagePromptDismissed`, wireless save SAF URI/label, Drive client ID/email/name/lastSync |
| `repository/FileRepository.kt` | Directory listing, real storage indexing (`walkStorageDirectory` + `MediaStore.Files` + app managed dirs), SQLite `performFullIndexToDb()`, incremental `syncMediaStoreDeltaToDb()`, `syncPathsBatchToDb()`, `buildStorageBreakdownFromFiles()`, ZIP/delete/restore/properties/EXIF/MD5 |
| `repository/StorageIndexWatcher.kt` | Background watcher: `MediaStore.Files` `ContentObserver` (2.5s debounce) + `FileObserver` on up to 64 user & app directories (1s debounce) |
| `permissions/StoragePermissionHelper.kt` | Checks `FULL_ACCESS`, `MEDIA_ONLY`, `NONE`; builds Settings intents for All Files Access |
| `cloud/SecureTokenStore.kt` | Android Keystore **AES-256-GCM** encrypted SharedPreferences for Drive `refresh_token`, optional `client_secret`, and pending PKCE `(state, codeVerifier, clientId)` |
| `cloud/GoogleDriveAuthManager.kt` | Dual-path auth: (1) Browser OAuth 2.0 Auth Code + PKCE (`S256`) + token exchange + silent refresh, (2) Play Services `AuthorizationClient`, plus `getAppSha1Fingerprint()` |
| `cloud/GoogleDriveRepository.kt` | Real Google Drive REST API v3 client (account/quota, list/search, create folder, upload URI, download, trash) |
| `wireless/WirelessTransferServer.kt` | Embedded HTTP/HTTPS server streaming real `content://` URIs via `ContentResolver`, SAF save tree support, PIN auth, trailing-`File.separator` path traversal guard, peer upload client |
| `wireless/SelfSignedCertFactory.kt` | Ephemeral TLS cert generator for local HTTPS mode |
| `pdf/PdfToolsEngine.kt` | Merge, split, and signature stamping for PDFs |
| `text/TextDocumentRepository.kt` | MIME/category detectors (`isPdf`, `isImage`, `isVideo`, `isAudio`, `isMarkdown`, `isCode`, `isArchive`, `isApk`, `isOfficeOoxml`) and text I/O |
| `duplicates/DuplicateFinder.kt` | Hash and filename duplicate grouping |

### UI & State Layer (`app/src/main/java/com/example/`)
| File | Responsibility |
| :--- | :--- |
| `MainActivity.kt` | Edge-to-edge host, bottom `NavigationBar`, lifecycle `ON_RESUME` permission/delta check, `ACTION_VIEW` & OAuth redirect handling, full-screen viewer overlay switching |
| `ui/viewmodel/FileExplorerViewModel.kt` | Single source of truth: observes `indexedFilesFlow` & `indexMeta` from Room, manages `StorageIndexWatcher`, handles Drive OAuth/refresh, wireless server state, multi-select, Trash, PDF, text, and universal viewers |
| `ui/screens/HomeScreen.kt` | Header (theme, cloud, about), search shortcut, storage access prompt, `StorageBreakdownCard`, quick tool cards (Wireless, Trash, Duplicates, PDF Suite), category grid, starred carousel, About footer card |
| `ui/screens/FileBrowserScreen.kt` | Compact list / small grid browser, Coil thumbnails, clickable breadcrumbs, recursive quick filters/search, sort bar, multi-select floating action bar |
| `ui/screens/StorageAnalyzerScreen.kt` | Drill-down bucket browser with item counts, sizes, and direct file opening |
| `ui/screens/UniversalFileViewerScreen.kt` | Image (zoom/pan/rotate), Video (`VideoView` + loop), Audio (`MediaPlayer` + album art + speed + loop), Archive (inspect + Zip-Slip-safe extract), APK info, Office XML text preview, Hex dump, plus sibling Prev/Next bar |
| `ui/screens/PdfViewerScreen.kt` | PDF preview + Merge / Split / Sign UI |
| `ui/screens/TextCodeMarkdownViewerScreen.kt` | Rendered Markdown, code, and editable plain text viewer |
| `ui/screens/CloudDriveScreen.kt` | OAuth onboarding (Browser Permission Page + Quick Android Auth + Cancel + Setup Dialog with live SHA-1/Redirect/Package copy), Drive browser, search, quota bar, upload, new folder, download & open |
| `ui/screens/WirelessTransferScreen.kt` | HTTP/HTTPS toggle, PIN toggle/regen, SAF file picker & save folder picker, peer sender, live transfer log |
| `ui/screens/DuplicateFinderScreen.kt` | Hash/name scan & batch cleanup to Trash |
| `ui/screens/TrashBinScreen.kt` | Restore, permanent delete, empty trash |
| `ui/screens/StarredScreen.kt` | Starred list (tap opens directly in-app) |
| `ui/screens/AboutScreen.kt` | App version info + Rokala Krishna (`@KaiserGrid`) profile & validated external link badges |
| `ui/components/StorageBreakdownCard.kt` | Animated donut chart, live SQLite cache status pill, drill-down category rows |
| `ui/components/FilePropertiesBottomSheet.kt` | MD5, resolution, EXIF metadata inspector |
| `ui/components/LiquidCard.kt` | Reusable Liquid Glass translucent surface container |
| `ui/components/MultiSelectFloatingBar.kt` | Animated floating action bar for batch ZIP/Share/Delete |

---

## 4. Database Schema & Indexing Strategy (`LiquidFilesDatabase` v3)

### Tables
1. **`starred_files`** (`PK: path`) — Bookmarked files/folders.
2. **`recent_searches`** (`PK: query`) — Recent search queries (kept ready; cap 10).
3. **`trash_files`** (`PK: id`) — Soft-deleted metadata + `trashPath` for restore.
4. **`indexed_files`** (`PK: path`) — Persistent file cache for instant launch & filtering:
   - Columns: `path`, `name`, `parentPath`, `size`, `lastModified`, `mimeType`, `category`, `isDirectory`, `contentUri`, `thumbnailUri`, `indexedAt`
   - Indices: `parentPath`, `category`, `name`, `lastModified`, `size`
5. **`index_meta`** (`PK: id = 1`) — Sync telemetry:
   - `lastFullScanMs`, `lastMediaStoreDeltaSec`, `lastWatcherEventMs`, `totalIndexedFiles`, `storageAccessMode`

### Sync Rules
- **App Launch / Resume:** Reads `indexed_files` reactively from SQLite (`< 50 ms`). Runs a **full scan** only if:
  1. `indexed_files` is empty (`count == 0`), OR
  2. Permission level upgraded (e.g., `NONE` → `MEDIA_ONLY` / `FULL_ACCESS`), OR
  3. `lastFullScanMs` is older than **6 hours**, OR
  4. User taps **Rescan** in `StorageBreakdownCard`.
- **Otherwise:** Runs `syncMediaStoreDeltaToDb()` (queries only `DATE_MODIFIED >= lastMediaStoreDeltaSec - 5` and prunes missing local paths if full access is granted).
- **Live Updates:** `StorageIndexWatcher` observes `MediaStore.Files` (2.5s debounce) and up to 64 folders via `FileObserver` (1s debounce) and calls `syncPathsBatchToDb()`.
- **In-App Mutations:** ZIP create, delete to Trash, restore, PDF export, Drive download, and wireless receive call `upsertLocalFileToDb()` / `removeFilePathsFromDb()` directly.
- **Migration:** `MIGRATION_2_3` creates `indexed_files`, its 5 indices, and `index_meta` non-destructively so starred items and Trash Bin survive upgrades from `v0.02`.

---

## 5. Google Drive OAuth & Security Notes

### Flow 1 — Browser OAuth 2.0 Permission Page (Primary)
- Uses **Authorization Code + PKCE (`S256`)** with CSRF `state` verification.
- Authorization endpoint: `https://accounts.google.com/o/oauth2/v2/auth`
- Token endpoint: `https://oauth2.googleapis.com/token`
- Redirect URI: `com.aistudio.liquidfiles.qplxrz:/oauth2redirect`
- Scopes: `drive.readonly`, `drive.file`, `email`, `profile`
- `access_token` stays **strictly in memory** inside `FileExplorerViewModel`.
- `refresh_token`, optional `client_secret`, and pending PKCE parameters are encrypted at rest via **Android Keystore AES-256-GCM** (`SecureTokenStore`).
- On app launch, if a saved Client ID and encrypted refresh token exist, `FileExplorerViewModel` silently fetches a fresh access token.
- If the user backs out of the browser, a **Cancel Sign-In** button clears `isBusy`.

### Flow 2 — Quick Android Account Auth (Secondary)
- Uses Play Services `Identity.getAuthorizationClient(context)`.
- Requires an **Android OAuth 2.0 Client** in Google Cloud Console registered with exact package `com.aistudio.liquidfiles.qplxrz` and the APK's SHA-1 fingerprint (copyable from the in-app OAuth Setup dialog).
- Error code `10` (`DEVELOPER_ERROR`) is mapped to a clear user-facing hint directing them to use the Browser Permission Page or register the SHA-1.

---

## 6. Known Limitations, Compiler Warnings & Tech Debt

### Current Known Limitations
1. **No background sync while process is killed:** `StorageIndexWatcher` runs while the app process is alive. Add **WorkManager** periodic sync for updates while closed.
2. **FileObserver cap & depth:** Watches root + top-level user directories + 1 level deeper (max 64 directories) to stay well within Linux inotify limits. Deeply nested folder edits made externally are caught by the `MediaStore` `ContentObserver` or next delta/manual rescan.
3. **Directory listing vs. SQLite:** `FileRepository.getFilesForPath()` reads the active folder directly via `File.listFiles()` (fast for single folders) so directory navigation always reflects real-time folders; `indexed_files` backs Analytics, Categories, Search, and Quick Filters.
4. **Google Drive `401` mid-session auto-retry:** Silent refresh runs on app launch, but an automatic single retry when `GoogleDriveRepository` receives HTTP `401` mid-session is not yet wired.
5. **Drive Client ID requirement:** Users must supply their own Google Cloud OAuth Client ID (via Settings dialog or `GOOGLE_WEB_CLIENT_ID` build env var) because no project-specific client secret/ID is hardcoded.
6. **Basic media players:** Video uses `VideoView` (limited codecs like MKV/AC3) and Audio uses `MediaPlayer` (no foreground service / notification controls yet).
7. **No unit/Robolectric test suite yet:** Core repositories and ViewModel flows are currently verified via compilation and manual APK testing rather than automated JVM tests.
8. **Hardcoded strings:** Several UI labels remain inline in Kotlin instead of `res/values/strings.xml`.
9. **Non-persistent signing in container:** Release APKs built in this environment use ephemeral upload keys.
10. **Manifest `usesCleartextTraffic="true"`:** Enabled to support local LAN **HTTP** wireless transfer mode; review if tightening to a `network_security_config.xml` scoped strictly to local/private subnets before Play Store review.

### Non-Fatal Build Warnings Observed in `v0.04`
- `MainActivity.kt:107` — `LocalLifecycleOwner` deprecated (move import to `androidx.lifecycle.compose.LocalLifecycleOwner`).
- `FileRepository.kt:888-917` — Redundant always-`true` condition checks in file helper block.
- `CloudDriveScreen.kt:218` — `Icons.Filled.Logout` deprecated (use `Icons.AutoMirrored.Filled.Logout`).
- `FileBrowserScreen.kt:762` — `Icons.Filled.Article` deprecated (use `Icons.AutoMirrored.Filled.Article`).
- `FileBrowserScreen.kt:770`, `HomeScreen.kt:665`, `UniversalFileViewerScreen.kt:858` — `Icons.Filled.InsertDriveFile` deprecated (prefer `Icons.AutoMirrored` / `Description` where appropriate).
- `UniversalFileViewerScreen.kt:321` — `Icons.Filled.RotateRight` warning; `UniversalFileViewerScreen.kt:555` — redundant Elvis on non-null `PlaybackParams`.
- `WirelessTransferScreen.kt:481` — `Icons.Filled.Send` deprecated (use `Icons.AutoMirrored.Filled.Send`).

---

## 7. Prioritized Handover & Daily-Driver Next Steps

### P0 — Production Hardening (Before Daily-Driver Public Release)
1. **Permanent Release Keystore:** Store a dedicated upload keystore securely (never commit it) and document fingerprint registration for Google Cloud OAuth.
2. **Drive `401` Mid-Session Auto-Refresh:** Intercept HTTP `401` in `GoogleDriveRepository` / `FileExplorerViewModel` to refresh via `SecureTokenStore` and retry once transparently.
3. **Scoped Cleartext Policy:** Add `res/xml/network_security_config.xml` allowing cleartext only on private RFC1918 LAN ranges while keeping HTTPS enforced externally.
4. **Automated Robolectric / JUnit Tests:** Cover `MIGRATION_2_3`, `FileDao` queries, `syncMediaStoreDeltaToDb()`, `DuplicateFinder`, `WirelessTransferServer` path traversal guards, and `GoogleDriveAuthManager` PKCE state validation.
5. **Clear Compiler Deprecations:** Update `LocalLifecycleOwner` and `Icons.AutoMirrored.*` icons, remove unused `firebase.*` dependencies from `app/build.gradle.kts` if unused to shrink APK size.

### P1 — Core Daily-Driver Capabilities
6. **Full File Operations:** Copy, Cut/Move, Rename (single + batch regex), New Folder/File, and foreground progress/cancel notifications.
7. **WorkManager Background Indexing:** Periodic incremental `MediaStore` delta sync with battery-friendly constraints so SQLite stays accurate when closed.
8. **SD Card & USB OTG Mounting:** Full SAF tree browsing, copy/move, and analyzer support for removable media.
9. **SQLite FTS4/FTS5 Search:** Instant typo-tolerant search across 50,000+ indexed files plus optional text-content indexing.
10. **Multi-Tab & Foldable Dual-Pane UI:** Adaptive `WindowSizeClass` layouts (`ListDetail` / dual-pane copy-move) for tablets/foldables.

### P2 — Media, Archives & Cloud Power Features
11. **Jetpack Media3 (ExoPlayer):** Full codec coverage (MKV, FLAC, Opus), subtitles, swipe brightness/volume gestures, PiP, and background audio service with lockscreen controls.
12. **Swipeable Image Gallery (`HorizontalPager`):** Smooth swipe preview with filmstrip thumbnails and EXIF overlay.
13. **Enhanced Archive Support:** Password-protected ZIP, 7z, RAR, TAR.GZ extraction & in-archive preview.
14. **Multi-Cloud & LAN Shares:** OneDrive, Dropbox, WebDAV/Nextcloud, SMBv2/v3, SFTP, and QR-code pairing for Wireless Transfer.
15. **Two-Way Selective Drive Sync:** Configurable folder pairs with conflict resolution and offline pinning.

### P3 — Security & Polish
16. **Biometric Encrypted Vault:** AES-256-GCM safe folder locked with `BiometricPrompt`.
17. **Large / Old Files & Cache Cleaner:** One-tap cleanup for >100 MB files, empty folders, duplicate bursts, and stale APKs.
18. **Glance Home Widgets & Quick Settings Tile:** Storage readout widget, search bar widget, and Wireless Transfer toggle tile.
19. **Undo Snackbars, Haptics & Full i18n:** Extract remaining inline strings to `res/values/strings.xml` and audit TalkBack labels.

---

## 8. Quick Verification Checklist for Incoming Engineers

- [ ] Run `./gradlew :app:assembleDebug` and verify zero compilation errors.
- [ ] On a real Android device, test first launch permission prompt (**All Files Access** vs **Media Only**).
- [ ] Verify cold-start #2 loads Storage Breakdown and Quick Filters **instantly** from SQLite cache without re-scanning.
- [ ] Add a photo/download outside the app, return to Liquid Files, and verify the SQLite count & timestamp update via `StorageIndexWatcher`.
- [ ] Verify **Cloud tab → Settings** copies Package, Redirect URI, and live APK SHA-1 cleanly; test Browser OAuth permission page redirect back into Cloud tab.
- [ ] Test incoming **Open With → Liquid Files** for an image, video, and audio file from another app.
- [ ] Test **Wireless Transfer** over HTTP and HTTPS with real SAF-selected files and save folder.
- [ ] Verify **About** screen displays `Liquid Files`, current version, and Rokala Krishna (`@KaiserGrid`) with working external badges.

---

**Project Owner / Author:** Rokala Krishna (`@KaiserGrid`) · Hyderabad · `krishna.tech.2say@gmail.com`
