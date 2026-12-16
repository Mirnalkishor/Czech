# KimoTv Native (mapk) — Step 1 Audit (no code changes)

**Date:** 2026-12-15  
**Branch:** `audit/kimotv-native-restoration` (created from `main@a2c66f8`)  
**Workspace audited:** `/home/mirnal/Music/mapk` (`https://github.com/sagar-anmol/mapk.git`)  
**Design/reference requested by user:** `/home/mirnal/Music/KimoTv` (Expo/React Native app) — used only as design/behaviour reference; no files copied/edited there.  
**Scope rule followed:** No edits to `combinedsdk/`, `sdk-rust/`, `rust-core/`, `build-libs.sh`, backend code, or SDK integration contract. No app/UI/resource/Gradle/manifest code changes made during audit.

## 1) Structure

### Modules / top-level
| Path | Role | Notes |
|---|---|---|
| `app/` | Android application module (`com.kimotv.app`, namespace `com.combinedsdk.kimotv`). Kotlin Views/XML UI, bundled catalog, playback/library screens. | Only module with app UI. |
| `combinedsdk/` | Android library module (`com.combinedsdk`). Kotlin SDK API + bundled native libs. | **Protected.** |
| `sdk-rust/` | Rust crate (`signedlink-sdk`) implementing v2 signed-link mint/decode. | **Protected.** |
| `rust-core/` | Rust JNI bridge crate producing `libcombinedsdk.so` used by `combinedsdk`. | **Protected.** |
| `apk/` | Prebuilt debug APK (`kimotv-native-debug.apk`). | Not source of truth; differs from fresh build (see Build/Install). |
| `build-libs.sh` | Rebuilds/stages Rust `.so` files into `combinedsdk/src/main/jniLibs/`. | **Protected.** |
| `gradle/`, `build.gradle.kts`, `settings.gradle.kts`, `gradle.properties`, `gradlew*` | Gradle build. | Root includes only `:combinedsdk` and `:app`. |

### Dependency / call graph
- `settings.gradle.kts` includes `:combinedsdk`, `:app`.
- `app/build.gradle.kts` depends on `implementation(project(":combinedsdk"))` and Media3 UI (`1.8.0`).
- `combinedsdk/build.gradle.kts` exposes Media3 ExoPlayer/HLS/DASH as `api` and Media3 UI as `implementation`; no dependency on `:app`.
- `rust-core` depends on `sdk-rust` (`signedlink-sdk` path dep) and exports JNI symbols consumed by `com.combinedsdk.SignedLink`.
- Runtime flow (app -> SDK -> Rust/backend):
  1. `KimoApp.onCreate()` creates `CombinedSdk` with `SdkConfig(secret = BuildConfig.COMBINED_SECRET, kid="k1", baseUrl="https://cdnbunny.247kimo.eu.org")` and stores it in `KimoSdk`.
  2. `CombinedSdk.create()` wraps secret into `KeyVault` (Android Keystore AES-GCM) and uses `SignedLink` for URL minting.
  3. `SignedLink` prefers JNI Rust (`nativeMint` / `libcombinedsdk.so`); falls back to pure-Kotlin mint (`KotlinMint`) if native unavailable.
  4. `MainActivity` / `PlayerActivity` / `DownloadHelper` call `KimoSdk.sdk.fetchCombined(...)` (async) which mints a signed `/r/v2...` URL and fetches combined JSON from the Worker base URL.
  5. `PlayerActivity` hands `CombinedSource` to `CombinedPlayer` (Media3 ExoPlayer) for playback; player sets per-source headers/User-Agent and supports HLS/DASH/MP4.

### App source (all Kotlin)
- `KimoApp.kt` (30 lines): Application + SDK singleton holder.
- `MainActivity.kt` (267): onboarding + home/movies/tv/search/discover tabs in one Activity; local catalog filtering; TMDB-id search fallback via SDK.
- `DetailActivity.kt` (93): detail view, play/trailer/watchlist/download/playlist actions, similar titles.
- `PlayerActivity.kt` (182): Media3 playback, server/audio/subtitle selection, error/retry, history progress save on pause.
- `Core.kt` (204): models (`TitleItem`), `Catalog` (bundled JSON), `ImageLoader` (in-memory LruCache), `KimoPrefs` (SharedPreferences watchlist/onboarding), `ProviderLabels`, `KimoNav`.
- `Library.kt` (226): history/downloads/playlists stores (SharedPreferences JSON), `DownloadHelper` (DownloadManager + SDK lookup for mp4), `PlaylistDialog`.
- `LibraryActivities.kt` (274): Downloads/History/Playlists/PlaylistDetail activities + adapters.
- `WatchListActivity.kt` (57), `TrailerActivity.kt` (29, WebView YouTube search), `TextPageActivity.kt` (17).
- Resources: 15 layouts, 3 anims, 2 drawables, colors/strings. `assets/catalog.json` bundled.

### Dead / duplicate / structural smells
- **Dead/unused UI surface:** "Downloads/History/Playlists" exist as screens and are reachable from Discover buttons/header icons, but they are not part of the requested nav (Home/Movies/TV/Search/Discover) and add complexity/risk (DownloadManager external storage path, direct-file playback).
- **Duplicate adapter code:** `PosterAdapter` implemented separately in `MainActivity`, `WatchListActivity`, and `LibraryActivities` (playlist detail) with near-identical binding.
- **Monolithic files:** `Core.kt` mixes unrelated concerns (catalog, image loading, prefs, nav, labels). `Library.kt` mixes persistence, download orchestration, and dialogs.
- **Static catalog, not TMDB data layer:** `Catalog` reads only `assets/catalog.json`; no TMDB API client/repository/paging/caching layer exists. This conflicts with requested "TMDB data layer" / search across movies+TV / service-filtered discovery behavior.
- **No design-reference assets/components in native app:** no Compose/theme system; XML layouts/colors do not match the React reference (`/home/mirnal/Music/KimoTv/src/theme/index.ts` uses same brand colors but different layout/structure/behaviour).
- **Potentially stale/unrelated artifacts:** `apk/kimotv-native-debug.apk` prebuilt binary committed; `.gradle/` local cache dir exists in repo working dir (ignored by git). No `design-reference/` folder in this repo.

## 2) Build (evidence)

### Environment (observed)
- JDK available: `java/javac` present, `/usr/lib/jvm/java-17-openjdk-amd64` (Java 17.0.21.1). `JAVA_HOME` not set in shell by default.
- Android SDK: `/home/mirnal/Android/Sdk` present; platforms `android-34/35/36/37.0`; build-tools up to `37.0.0`; NDKs `27.0.12077973`, `27.1.12297006`, `28.2.13676358` present.
- Gradle wrapper: `gradle/wrapper/gradle-wrapper.properties` -> Gradle `8.14.2`.
- ADB: **not installed** (`adb not found`). Emulator/device runtime verification not possible from this environment.

### Commands run
1. `./gradlew --version` (with ANDROID_HOME/JAVA_HOME set) — **FAILED** (network timeout downloading Gradle 8.14.2 distribution; partial zip left at `~/.gradle/wrapper/dists/gradle-8.14.2-bin/.../gradle-8.14.2-bin.zip.part`).
2. ` /home/mirnal/.gradle/wrapper/dists/gradle-9.4.1-bin/.../gradle :app:assembleDebug --console=plain` — first attempt **FAILED** due transient DNS/network errors resolving Maven dependencies (`repo.maven.apache.org: Name or service not known`).
3. Same command retried after network recovered — **BUILD SUCCESSFUL** (`3m 41s`, 62 tasks executed). Not a `clean` build.

### Build result summary
- **Status:** Debug APK build succeeded (not verified on device). Release AAB / unit tests / lint / clean build: **not run**.
- **Output:** `app/build/outputs/apk/debug/app-debug.apk` (6.0M, 2026-12-15 11:53 local).
- **Warnings/errors that matter:**
  - Kotlin deprecation warnings: `overridePendingTransition(Int, Int)` deprecated in `Core.kt` (lines 168, 175, 183, 203).
  - NDK warning during strip: `NDK at /home/mirnal/Android/Sdk/ndk/27.0.12077973 did not have a source.properties file` (repeated) and `Unable to strip the following libraries, packaging them as they are: libcombinedsdk.so`.
  - Gradle deprecation notice: build uses deprecated Gradle features (Gradle 10 incompatibility warning).
  - Wrapper bootstrap fragility: default wrapper distribution download timed out in this environment; local Gradle 9.4.1 cache was used for audit build.

### Versions (source of truth)
| Component | Value | Source |
|---|---:|---|
| AGP | 8.13.2 | `build.gradle.kts` |
| Kotlin | 2.2.0 | `build.gradle.kts` |
| Gradle wrapper | 8.14.2 | `gradle/wrapper/gradle-wrapper.properties` |
| Gradle used for successful audit build | 9.4.1 (local cache) | command/output |
| app compileSdk / targetSdk / minSdk | 35 / 35 / 26 | `app/build.gradle.kts` |
| app versionCode / versionName | 1 / 1.0.0 | `app/build.gradle.kts` |
| combinedsdk compileSdk / minSdk | 35 / 26 | `combinedsdk/build.gradle.kts` |
| Java toolchain target | 17 | `app` + `combinedsdk` build.gradle.kts |
| Media3 | 1.8.0 | app/combinedsdk Gradle deps |
| AndroidX/activity not used; XML Views app | n/a | source/layouts |
| Rust crates | `signedlink-sdk` 0.1.0, `combinedsdk-jni` 0.1.0 | `sdk-rust/Cargo.toml`, `rust-core/Cargo.toml` |

## 3) Install and compatibility

### Native libraries / ABI
APK (`apk/kimotv-native-debug.apk`) contains:
- `lib/arm64-v8a/libcombinedsdk.so`
- `lib/armeabi-v7a/libcombinedsdk.so`
- `lib/x86_64/libcombinedsdk.so`

So required ABIs are present in the prebuilt APK.

### 16 KB page-size support (critical)
Checked ELF LOAD segment alignment (`max_load_align`) for `.so` files inside prebuilt APK:
- `lib/arm64-v8a/libcombinedsdk.so` -> `0x1000` (4 KB) — **NOT 16 KB compatible**
- `lib/armeabi-v7a/libcombinedsdk.so` -> `0x1000` (4 KB) — **NOT 16 KB compatible**
- `lib/x86_64/libcombinedsdk.so` -> `0x1000` (4 KB) — **NOT 16 KB compatible**

**Risk:** devices/environments requiring 16 KB page-size-compatible native libs may fail to install/load. This is a release/blocker risk for modern Android compatibility requirements. Fix likely requires rebuilding Rust/native libs with 16 KB alignment; because `sdk-rust/`/`rust-core/`/`build-libs.sh` are protected, implementation needs explicit approval/exception.

### Signing
- Prebuilt APK (`apk/kimotv-native-debug.apk`): debug-signed. SHA-256 cert digest `3ebeb6232ab98e309036dcd364d0599c5b6000da333649a57fe2d19bbfedeb44` (C=US, O=Android, CN=Android Debug).
- Fresh debug build (`app/build/outputs/apk/debug/app-debug.apk`): debug-signed with a **different** debug cert. SHA-256 `78a329a71f5a6fa2c8f91d4d83884b953bb4b7ee5c34a7a90b6926e56456dcfa`.
- **Implication:** fresh debug APK will not install over the prebuilt APK without uninstall (`INSTALL_FAILED_UPDATE_INCOMPATIBLE` likely).

### Prebuilt APK vs fresh build
- Prebuilt: `apk/kimotv-native-debug.apk`, 6.3M, sha256 `3ff9c882c97d40bc62f7ada2fa742dcf0627bd98ab69d4a16ae36d9dad2524a0`.
- Fresh build: `app/build/outputs/apk/debug/app-debug.apk`, 6.0M, sha256 `804623074817549d8f069c311bcb3ba64fa29bbb0437b58eaa099d4d711d9ef7`.
- Different binaries; prebuilt is not the same as a fresh build from current source.

### Install/runtime verification
- **Not verified.** No `adb`/device/emulator available in this environment. No install or runtime test performed on Android 8/13/16.

## 4) Features (static code audit; runtime not verified)

| Screen / action | Status | Evidence / notes |
|---|---|---|
| App launch / SDK init | **Not verified** (code path exists) | `KimoApp` initializes `CombinedSdk` with hardcoded base URL + build-time secret. If secret empty/missing at build, signed links may fail. |
| Onboarding (country + provider) | **Broken vs spec** | Only 5 countries and 5 providers (`ProviderLabels`); no "All" option; not 10-service India list. Saved in SharedPreferences. |
| Header brand + service selector + watchlist + settings | **Missing / partial** | Header shows `kimo`/`Tv` text and country•provider summary + history/downloads/playlists icons. No service selector control in header, no watchlist icon, no settings icon. |
| Bottom nav: Home/Movies/TV/Search/Discover | **Partial** | Bottom bar exists with those 5 tabs, but "Discover" is actually a settings-like page (country/provider pickers, watchlist/about/privacy/clear/downloads/history/playlists). |
| Home featured banner | **Partial** | Hero uses first catalog item matching selected provider; shows title/meta/Play/Trailer. No "featured" TMDB data, no rating badge, no service badge, no rich metadata. |
| Home rows with subtitles/"See all"/rating badges | **Broken / missing** | Has rows (provider/movies/tv/trending) but no subtitles, no "See all", no rating badges, static local catalog only. |
| Movies/TV grids | **Partial** | Static catalog filtered by type; no paging, no TMDB, no filters/sort, no loading/error/empty states. |
| Search (movies+TV, filtered by All/selected service) | **Broken / partial** | Local title/genre substring search only. If no local match and query is numeric TMDB id, fetches movie by SDK and shows one result. No service/All filtering, no text TMDB search, no TV search by id, no debounce, no recent searches. |
| Details screen | **Partial** | Shows backdrop/poster/title/meta/overview/provider chips/play/trailer/watchlist. Missing cast, seasons/episodes UI, rating, richer metadata, TMDB fetch, safe-area polish beyond `fitsSystemWindows`. Has extra Download/Playlist actions (not requested). |
| Trailer playback inside app | **Partial / risky** | `TrailerActivity` loads `https://www.youtube.com/results?search_query=...` in a WebView (search results page), not a specific trailer embed. Depends on YouTube page behavior; may show unrelated results/ads/controls inconsistently; not the intended "play trailer inside app" UX. |
| Player (SDK playback) | **Not verified** (code exists) | Uses `CombinedPlayer`/Media3; supports server/audio/subtitle selection. Error UI exists. No offline handling beyond generic error; no TMDB metadata enrichment. |
| Watchlist | **Partial** | Local SharedPreferences watchlist and grid view work by code inspection; no empty-state CTA styling parity, no image/content descriptions beyond basics. |
| Settings | **Broken vs spec** | "Discover" screen contains About/Privacy/Clear watchlist/Downloads/History/Playlists/country-provider pickers. Spec requires only Privacy policy, About kimoTv, disclaimer. |
| Privacy policy inside app | **Partial** | Text page exists, but content is a short demo privacy text, not the required policy/disclaimer structure. |
| About kimoTv | **Partial** | Text page exists; missing TMDB logo + TMDB notice + JustWatch credit (spec requires them only in About). |
| Disclaimer | **Missing** | Required disclaimer text not present. |
| TMDB logo/notice + JustWatch credit placement | **Missing / non-compliant** | No TMDB logo/notice/JustWatch credit shown in About; also no TMDB attribution anywhere else (but app currently barely uses TMDB). |
| Downloads / History / Playlists | **Present but out of scope / risky** | Implemented locally. Download uses public external Downloads dir and `DownloadManager`; file path assumptions; no permission/request handling. Not requested by spec. |
| Deep links / back behavior | **Partial** | Activities use default back stack; `finishWithFade()` used in places. Scroll position not preserved across recreation; no Compose nav state. |
| Accessibility | **Missing / weak** | Few contentDescriptions; touch targets not consistently 48dp; no TalkBack-focused pass; contrast/labels uncertain. |
| Offline / loading / empty / retry states | **Missing / partial** | Player has loading/error; most lists/screens lack skeletons, explicit empty states, retry, or offline messaging. |

## 5) TMDB

### Current state
- **No TMDB API integration.** There is no TMDB base URL, API key/token, Retrofit/OkHttp TMDB client, repository, DTO/model mapping, paging, or disk cache for TMDB.
- `catalog.json` contains static bundled entries with TMDB-like IDs and `image.tmdb.org` poster/backdrop URLs (hardcoded). Example fields: `id`, `type`, `title`, `year`, `genres`, `overview`, `poster`, `backdrop`, `ott`, `anime`.
- `MainActivity.runSearch()` has a special case: if local search misses and query parses as a numeric long, it calls `KimoSdk.sdk.fetchCombined(CombinedRequest.movie(id)...)` and renders a fake local result from SDK title/year. This is SDK lookup by ID, **not TMDB search**.
- `TrailerActivity` opens YouTube search results page (`https://www.youtube.com/results?search_query=...`) in WebView; not TMDB videos endpoint.

### Spec gaps (TMDB-related)
- No TMDB token storage/handling (and no secure config path).
- No error handling / retry policy for TMDB requests (because none exist).
- No paging / infinite scroll / "See all" backed by TMDB.
- No caching layer (memory/disk) for TMDB responses/images beyond simple in-memory bitmap cache.
- No service/region availability mapping from TMDB/JustWatch provider APIs; current "ott" labels come from static JSON.
- No TMDB attribution/logo/notice in About (required by task).

## 6) SDK (report only; no changes)

### What it does
- `combinedsdk` mints short-lived signed capability URLs (`/r/v2.<kid>.<exp>.<nonce>.<dummyKey>.<sig>.<cipher>`) for Worker requests, fetches combined results (buffered JSON or NDJSON stream), parses source/subtitle/track metadata, checks signed update manifest, and provides Media3 playback wrapper (`CombinedPlayer`).
- Signing/minting is implemented in Rust (`sdk-rust`) exposed via JNI (`rust-core`), with Kotlin fallback implementation (`KotlinMint`) when native lib unavailable.
- Secret is wrapped at rest via `KeyVault` using Android Keystore AES-GCM (`AndroidKeyStore`, randomized GCM).

### Data it collects / handles
- Inputs handled: media type/id/season/episode/provider filters/audio/dub/lang/format flags; build-time secret injected into app; wrapped secret blob stored in app SharedPreferences (`combinedsdk_secrets`).
- Network responses parsed: source URLs/headers, audio/subtitle tracks, variants, thumbnails, titles/years/warnings, update manifest fields.
- No analytics/telemetry code observed in app or SDK; no explicit user identity collection observed.

### Servers contacted
- Playback/metadata resolver base URL (hardcoded in app): `https://cdnbunny.247kimo.eu.org` (`KimoApp`).
- SDK default base URL constant also `https://cdnbunny.247kimo.eu.org` (`SdkConfig`).
- Update check endpoint: `GET {baseUrl}/sdk/manifest`.
- Playback may contact source URLs returned by backend; `CombinedPlayer` attaches per-source headers and uses `CombinedSDK/0.1 (Android)` User-Agent.
- YouTube search page loaded by app trailer WebView: `https://www.youtube.com/results?search_query=...`.

### Permissions / background / network use
- Declared permissions (`app` + `combinedsdk` manifests): `INTERNET`, `ACCESS_NETWORK_STATE` only.
- No foreground service/work manager/job scheduler/receiver declared.
- Network use occurs when user triggers search-by-id SDK path, detail/play/download resolves source via SDK, player streams media, trailer WebView loads YouTube, update check if invoked.
- `DownloadHelper` uses system `DownloadManager` (system-managed background download). No app-owned background service.

### Consent
- **No explicit user consent flow observed** for SDK/backend calls, YouTube WebView loading, or download operations.
- Privacy text in app is generic and does not disclose SDK/backend endpoints or data flow.

### Play policy / security risks (report)
- **Secret handling risk:** app passes `BuildConfig.COMBINED_SECRET` from Gradle property into SDK; README instructs `-PcombinedSecret=...` but secret management/rotation policy is external. Secret is not hardcoded in repo, but an empty secret would silently produce unusable signed links.
- **Distribution/compliance risk:** app enables playback/download of third-party media sources via combined resolver; this can create copyright / unauthorized-content / Play policy risk depending on source rights and catalog.
- **YouTube trailer implementation risk:** loading YouTube search results in WebView (not official embed/player API with clear trailer selection) may produce poor UX/policy ambiguity; also no consent/disclosure.
- **Update mechanism risk:** `checkForUpdate()` exists in SDK (signed manifest check) but not wired in app UI; if wired later, sideload/update flows may trigger Play policy concerns.
- **Data disclosure risk:** requests to third-party source URLs include headers provided by backend; users are not informed.
- **No cleartext traffic flag set explicitly** (defaults); most endpoints appear HTTPS, but returned media URLs/headers are runtime-controlled.
- **Native-lib compatibility risk:** bundled `.so` files are not 16 KB page-size aligned (see section 3).

## 7) Security

| Area | Finding | Severity | Evidence |
|---|---|---|---|
| Secrets in code/git history | No obvious hardcoded API secret/token found in tracked source. Build injects secret via `-PcombinedSecret` into `BuildConfig.COMBINED_SECRET`; `.env` exists in KimoTv reference project but not in mapk. Git history scanned for obvious patterns; only code references found. | Low/Med | `app/build.gradle.kts`, `KimoApp.kt`, `git grep` results |
| Secret exposure in APK | Debug APK contains BuildConfig class; whether real secret is embedded depends on build args (not verified by decompiling secrets here). | Med | build config field present |
| Exported components | Only launcher `MainActivity` exported (`true`); all others `exported=false`. | Low | `AndroidManifest.xml` |
| Backup / data leakage | `android:allowBackup="false"` set. | Good | manifest |
| Cleartext traffic | No `usesCleartextTraffic` declared; network security config absent. Runtime media URLs may still be HTTP if backend returns them (not observed). | Med | manifest/network code |
| TLS/cert validation | Uses default `HttpURLConnection`/Media3/DownloadManager; no custom trust-all code observed. | Good | code review |
| WebView | `TrailerActivity` enables JS + DOM storage and loads remote YouTube search URL with `WebViewClient`; no URL allowlist. | Med | `TrailerActivity.kt` |
| Logging of personal/sensitive data | No app logging observed; no analytics SDK. SDK does not log secrets/responses. | Good/Unknown | code review |
| Permissions | Minimal (`INTERNET`, `ACCESS_NETWORK_STATE`). | Good | manifest |
| External storage / downloads | Downloads saved to public Downloads via `DownloadManager` to fixed path `/storage/emulated/0/Download/KimoTv/...`; deletion uses raw file path. | Med | `Library.kt` |
| Dependency/supply chain | Build depends on Google Maven/Maven Central/Gradle plugins; no lockfile audit performed. | Unknown | Gradle files |
| Prebuilt binaries committed | APK and native `.so` binaries are committed; provenance not verified in this audit. | Med | `apk/`, `combinedsdk/src/main/jniLibs/` |

## 8) Prioritized fix plan (for Step 2+; NO code changes made)

### P0 — blockers / correctness
1. **Confirm product scope against protected SDK constraint.** Current app is SDK-playback-centric and static-catalog-based; requested "TMDB data layer" + "old React design/behaviour" is a major product shift. Keep SDK integration contract untouched but likely need adapter layer in app.
2. **Fix native 16 KB compatibility risk** (requires touching protected `rust-core`/`build-libs.sh`/`.so` artifacts or build flags) — get explicit approval before changing protected paths.
3. **Define TMDB data source/config** (token/key source, backend proxy vs direct). Do not hardcode secrets. Add missing repository + models + error handling.
4. **Replace static catalog-driven Home/Search/Discover with TMDB-backed data layer** while preserving SDK playback entry points where required.
5. **Make build reproducible:** fix wrapper download issue / document required Gradle+JDK+SDK; add `local.properties` guidance; ensure clean build works.

### P1 — required UX/features from spec
6. Rebuild UI to match React reference (colors/spacing/type/radius/icons/layout) using existing/native toolkit (Jetpack Compose recommended) with one shared theme.
7. Implement required nav/header: logo, service selector, watchlist, settings; bottom bar Home/Movies/TV/Search/Discover.
8. Home: featured banner + rows with subtitles, "See all", rating badges.
9. Details: backdrop/info/trailer/available services/cast/seasons/similar titles.
10. Service model: All + max 10 services (India-focused list from reference), All includes In Theatres and Coming Soon.
11. Search across movies+TV filtered by All/selected service.
12. Trailer playback in-app (YouTube embed/player) without hiding YouTube controls/logo; no full movies/unofficial sources.
13. Settings: only Privacy policy (in-app), About kimoTv, disclaimer. Remove version/reset from settings.
14. About: TMDB logo + notice + JustWatch credit only here.

### P2 — reliability / polish
15. Loading skeletons, empty states, plain-language errors + Retry, offline handling.
16. Safe-area insets on every screen (status/nav bars, cutouts).
17. Back behavior and scroll-position preservation.
18. Accessibility pass: 48dp targets, labels/contentDescriptions, contrast, focus.
19. Smooth scrolling/performance on low-end devices (image sizing, paging, list recycling/Compose lazy lists).
20. Ensure app remains usable if SDK fails to start or consent refused (graceful degradation).

### P3 — cleanup / verification
21. Remove dead/duplicate screens/code (Downloads/History/Playlists or hide behind non-spec nav) after confirming scope.
22. Add/update tests (unit + UI) and lint fixes.
23. Build debug APK + release AAB; install/test on Android 8/13/16; capture screenshots next to old design; produce `TEST_REPORT.md` and README update.

## 9) Commands/evidence log (selected)
- `ls`, `git status/branch/log` in both workspaces.
- `git clone https://github.com/sagar-anmol/mapk.git /home/mirnal/Music/mapk` (target selected by user).
- Source inspection via `sed/find/grep` across app/sdk/rust modules.
- `./gradlew --version` (failed: wrapper distribution download timeout).
- `gradle 9.4.1 :app:assembleDebug --console=plain` (first fail: transient DNS to Maven Central; retry: **BUILD SUCCESSFUL**).
- APK inspection: `unzip -l`, Python ELF LOAD alignment check, `apksigner verify --print-certs`, `sha256sum`.
- No `adb` available; no emulator/device tests run.

## 10) Stop point / approval needed

Audit complete. **No code changes were made** (only this `AUDIT.md` was added). 

Before Step 2, I need approval/decisions on:
1. **TMDB data layer source**: do we call TMDB directly from the app (needs token handling) or via an existing backend/proxy? No token/config currently exists in `mapk`.
2. **Design reference location**: use `/home/mirnal/Music/KimoTv` as the `design-reference` equivalent (it has the old React design/behavior). Confirm.
3. **SDK constraint conflict**: 16 KB `.so` alignment likely needs rebuilding protected `rust-core/sdk-rust/build-libs.sh` or replacing staged libs — approve an exception or provide rebuilt libs?
4. **Scope of existing extra features** (Downloads/History/Playlists/Search-by-SDK-id): remove/hide to match spec, or keep behind non-conflicting UI?
5. **Build toolchain**: use installed Gradle 9.4.1 locally for verification or repair wrapper download first (wrapper change would touch build files; currently wrapper file unchanged)?

Reply with approval to proceed to Step 2 and the decisions above.
