# Sangam — viewer app (KMM + Compose Multiplatform)

What finance creators say about each stock, how those calls turned out, and a watchlist,
over your Supabase data. Android + iOS.

## Fastest, most reliable way to build (recommended)

The one fragile part of any KMM project is the Gradle/version matrix. So instead of
trusting these build files blindly, generate a known-good base and drop the app in:

1. Create a **Compose Multiplatform** app from the wizard: https://kmp.jetbrains.com
   (or Android Studio's KMP plugin). Module name `composeApp`, package `com.sangam`,
   targets Android + iOS.
2. Delete the wizard's sample code under `composeApp/src/*/kotlin`.
3. Copy this repo's `composeApp/src/commonMain`, `androidMain`, `iosMain` over it.
4. Add these dependencies to `composeApp/build.gradle.kts` commonMain: Ktor
   (`client-core`, `client-content-negotiation`, `serialization-kotlinx-json`),
   `kotlinx-serialization-json`, `kotlinx-coroutines-core`, and
   `compose.materialIconsExtended`; androidMain: `ktor-client-okhttp`; iosMain:
   `ktor-client-darwin`. Apply the `kotlin-serialization` plugin.
   (The included `composeApp/build.gradle.kts` + `gradle/libs.versions.toml` show
   exactly this — use them as reference, or as-is if versions line up.)
5. Put your Supabase URL + **anon** key in `commonMain/.../com/sangam/Config.kt`.
6. Run on Android; the iOS entry point is `MainViewController()`.

## Prerequisite (backend)
Run the RLS read-policies + `runs` table SQL from the pipeline repo so the anon key
can read. The app uses the ANON key only (never service_role).

## Structure
- `model/Models.kt`: rows from Supabase, plus what each screen loads (Market, StockPage, RadarEntry)
- `net/Supabase.kt`: Ktor PostgREST client (+ per-platform engine)
- `data/Repository.kt`: every query. `BestPicks.kt` and `Votes.kt`: ranking and wording rules
- `ui/theme/Theme.kt`: colours (light and dark), Anek Latin type. Green and red mean gain and loss only
- `ui/components/`: rows, charts, controls. `ui/screens/`: one file per screen
- `Config.kt`: URL + anon key (fill these)
- `commonTest/`: ranking, wording and formatting rules (`:composeApp:testDebugUnitTest`)

## Screens
Tabs: **Today** (stocks creators back most), **Stocks** (every mention: stocks, sectors, funds),
**Radar** (your watchlist against its entry price), **Creators** (track record, latest videos).
Pushed: Search (creators and every listed NSE/BSE company), Stock, Creator, Video, and Updates
(pipeline status, opened from "Updated ..." on Today).

The anon key is read-only except for `watchlist`, which Radar writes to.

The app icon is an adaptive icon in `androidMain/res`; `SangamMark` draws the same logo in the app.
The font is Anek Latin (SIL Open Font License, in `composeResources/files`).
