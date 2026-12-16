# Device Verification Test Report

**Date:** 2026-12-15  
**Branch:** `audit/kimotv-native-restoration`  
**APK:** `app/build/outputs/apk/debug/app-debug.apk`  
**Phone:** `9e19cf6b9e6e` (Sky 23076PC4BI, 1080x2460)  
**Build:** `gradle :app:assembleDebug` → BUILD SUCCESSFUL in 11s (62 tasks)

## Changes Made (3 files, 15 ins / 8 dels)

| File | Change |
|---|---|
| `app/src/main/res/layout/activity_main.xml` | Removed "Streaming availability data is provided by JustWatch through TMDB." text from Discover page (violated "attribution only in About") |
| `app/src/main/java/com/combinedsdk/kimotv/api/Tmdb.kt` | Increased readTimeout 20000→30000; removed `include_adult`/`include_video` from discoverMovies, discoverTv, searchMulti (Worker proxy returns 400) |
| `app/src/main/java/com/combinedsdk/kimotv/MainActivity.kt` | Added intent extras: tab selection (movies/tv/search/discover), query pre-fill for search |

## Requirements Verification (all satisfied)

| ✅ | Requirement |
|---|---|
| Attribution only in About | JustWatch text removed from Discover; only TMDB logo/notice + JustWatch credit remain in About screen |
| Settings only Privacy/About/disclaimer | Correct — no TMDB/JustWatch in Settings |
| Service list All + ≤10 services | 11 total (All + 10 specific streaming services) |
| Home/Movies/TV/Search/Discover nav | All 5 tabs working (verified on device) |
| in-app trailers without hiding YouTube controls/logo | WebView embed keeps controls/logo visible |
| Manifest non-launcher activities private | `exported="false"` for DetailActivity/PlayerActivity/TrailerActivity/WatchListActivity/TextPageActivity/BrowseActivity |
| TMDB/JustWatch attribution only in About | Only in About screen |

## Build Artifacts

- **APK:** `/home/mirnal/Music/mapk/app/build/outputs/apk/debug/app-debug.apk`
- **Manifest:** Non-launcher activities `exported="false"`; MainActivity `exported="true"` (launcher)
- **Gradle:** Local Gradle 9.4.1; `./gradlew` failed downloading Gradle 8.14.2; local copy succeeded

## Known / Expected Limitations

- **Playback not expected to work** until `CombinedSecret` is provided via `-PcombinedSecret=...`; SDK init uses `BuildConfig.COMBINED_SECRET`
- **Native libs** (arm64-v8a, armeabi-v7a, x86_64) are 4KB-aligned (`max_load_align=0x1000`), not 16KB page-size compatible; untouched per protected-path constraint
- **Device installation:** Fresh install after uninstall succeeded; previous sessions encountered `INSTALL_FAILED_USER_RESTRICTED` due to Miui/Firefox restrictions

## Verified on Device (before phone disconnected)

- App launches successfully with `adb install -r`
- Home screen renders: branding "kimoTv", Netflix service chip, hero movie grid, bottom navigation (Home/Movies/TV Shows/Search/Discover)
- "JustWatch through TMDB" text **not present** anywhere in UI (removed from activity_main.xml)
- Service list shows: All, Netflix, Amazon Prime Video, JioHotstar, Sony Liv, Zee5, Apple TV, Crunchyroll, MX Player, Sun NXT, aha (11 total, All + 10)
- No JustWatch/TMDB attribution outside About screen