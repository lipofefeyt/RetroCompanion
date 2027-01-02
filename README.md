# RetroCompanion

[![CI](https://github.com/lipofefeyt/RetroCompanion/actions/workflows/ci.yml/badge.svg)](https://github.com/lipofefeyt/RetroCompanion/actions/workflows/ci.yml)
[![Latest release](https://img.shields.io/github/v/release/lipofefeyt/RetroCompanion)](https://github.com/lipofefeyt/RetroCompanion/releases/latest)

An Android companion app for [RetroAchievements](https://retroachievements.org) that shows your
recently played games, achievement progress, and recent unlocks, and adds a wishlist, streak
tracking, share cards and unlock notifications. Kotlin and Jetpack Compose. Unofficial, and not
affiliated with RetroAchievements.

**[Download the latest APK](https://github.com/lipofefeyt/RetroCompanion/releases/latest)**
(Android 7.0 or later; you need your own RetroAchievements Web API key).

**[Watch the 24-second demo](https://lipofefeyt.github.io/RetroCompanion/#demo)**

<p>
  <img src="docs/images/home.png" width="200" alt="Home: profile, Achievement of the Week and recently played games">
  <img src="docs/images/game-details.png" width="200" alt="Game details: unlocked achievements sorted by date, with rarity and share buttons">
  <img src="docs/images/stats.png" width="200" alt="Stats: streaks, a 26-week unlock heatmap and library totals">
  <img src="docs/images/wishlist.png" width="200" alt="Library: the wishlist filter and import from RetroAchievements">
  <img src="docs/images/unplayed.png" width="200" alt="Library: unplayed Zelda games on seven systems">
  <img src="docs/images/systems.png" width="200" alt="Checklist of systems for the Unplayed filter">
</p>

Share an earned achievement as an image:

<img src="docs/images/share-card.png" width="420" alt="Share card for an unlocked achievement in Sonic Jam">

## Engineering highlights

- **Credentials encrypted on-device.** Tink AES-256-GCM with the keyset protected by Android
  Keystore, excluded from backups, and an undecryptable value reads as "not signed in" instead of
  crashing ([`CredentialsCipher.kt`](app/src/main/java/com/example/retrocompanion/data/local/CredentialsCipher.kt)).
  The API takes the credentials as query parameters, so a custom OkHttp interceptor redacts them
  from logs
  ([`RedactingLoggingInterceptor.kt`](app/src/main/java/com/example/retrocompanion/data/remote/RedactingLoggingInterceptor.kt)).
- **Living with an unpublished rate limit.** Identical in-flight requests are shared between screens
  ([`RetroAchievementsRepository.kt`](app/src/main/java/com/example/retrocompanion/data/repository/RetroAchievementsRepository.kt)).
  The activity heatmap fetches history in 90-day chunks, one at a time, backs off when limited and
  never refetches settled chunks
  ([`StatsViewModel.kt`](app/src/main/java/com/example/retrocompanion/ui/stats/StatsViewModel.kt)).
- **Stale-while-revalidate caching.** Saved data shows immediately, marked as stale, while a fresh
  copy loads, and remains available offline
  ([`ResponseCache.kt`](app/src/main/java/com/example/retrocompanion/data/local/ResponseCache.kt)).
- **Background notifications without repeats.** A WorkManager job makes one request per run; the
  dedup logic is free of Android types and unit tested, and state is saved only after notifying, so
  a failure retries rather than losing an unlock
  ([`data/polling`](app/src/main/java/com/example/retrocompanion/data/polling)).
- **A release-only crash, fixed.** The 1.0 APK crashed on launch: R8 renamed Kotlin standard
  library classes that AndroidX classes extend, and stripped a constructor WorkManager loads by
  reflection. Narrowing the R8 scope and adding a keep rule fixed it. CI builds with R8 but could
  not catch a runtime failure like this, so release builds are also checked on a device
  ([`build.gradle.kts`](app/build.gradle.kts), [`rules.keep`](app/src/main/keepRules/rules.keep),
  [checklist](RELEASING.md#testing-the-minified-build)).
- **Tested and automated.** Over 200 JVM unit tests; CI runs them with lint and debug and release
  builds. Pushing a version tag publishes a signed APK and App Bundle with checksums
  ([`release.yml`](.github/workflows/release.yml)).

## Features

- **Home** — recently played games with progress and the last 7 days of unlocks.
- **Search** — one search over your whole library and recently unlocked achievements.
- **Library** — every game with completion progress, favorites (star) and a local **wishlist**
  (bookmark) you can filter to and seed from your RetroAchievements Want to Play list. An
  **Unplayed** filter lists the games you haven't started on the systems you choose (about 40, from
  NES to PlayStation 2), optionally only one series, such as Pokémon, Mario or
  Zelda.
- **Stats** — totals, per-console averages, games closest to mastery, daily unlock streaks and a
  26-week heatmap.
- **Game Details** — full achievement list with rarity, filters and sorting; share a completed game
  or any earned achievement as an image card.
- **Unlock notifications** — optional, off by default; checks about every 15 minutes in the
  background and notifies on new unlocks (a notification can arrive up to ~15 minutes after the
  unlock).
- **Profile**, **Settings** (credentials, theme), offline caching with stale-data banners.

## Prerequisites

- Android Studio (current stable) or a JDK 11+ toolchain with the Android SDK installed.
- Android SDK Platform matching `compileSdk`/`targetSdk` 37 (see `app/build.gradle.kts`).
- A RetroAchievements account and [Web API key](https://retroachievements.org/settings) (Settings
  → Keys on the RetroAchievements site). **Never commit this key.** It's entered at runtime in the
  app's Settings screen and stored encrypted on-device — it never belongs in source control,
  `local.properties`, or test files.

## Setup

1. Clone the repo and open it in Android Studio, **or** set `sdk.dir` in `local.properties` to
   your local Android SDK path (this file is git-ignored; never commit it).
2. Sync Gradle.

## Build, run, and test

From Android Studio: use the standard Run/Debug and the Gradle panel's `testDebugUnitTest` task.

From the command line:

```sh
./gradlew assembleDebug        # build the debug APK
./gradlew testDebugUnitTest    # run unit tests (JVM, no device needed)
./gradlew lintDebug            # Android Lint (also run in CI)
./gradlew installDebug         # install on a connected device or emulator
./gradlew connectedDebugAndroidTest   # instrumentation tests (needs a device or emulator)
```

**WSL note:** if the Android SDK lives on the Windows side (e.g. installed via Android Studio on
Windows, with `sdk.dir` in `local.properties` pointing at a Windows path), `./gradlew` run directly
from a WSL shell won't be able to resolve that SDK path. In that case, run the Windows wrapper
through `cmd.exe` from the project's `/mnt/c/...` path instead:

```sh
cmd.exe /c "gradlew.bat assembleDebug --console=plain"
cmd.exe /c "gradlew.bat testDebugUnitTest --console=plain"
```

Do not edit `sdk.dir` to "fix" this — it's meant to point at wherever the SDK actually lives for
whichever toolchain (WSL or Windows) runs the build.

## First-run flow

On first launch (no credentials stored yet), the app opens directly to **Settings**. Enter your
RetroAchievements username and Web API key and tap **Save**. The app then shows **Home**, with:

- Recently played games and achievement progress.
- Achievements unlocked in the last 7 days.

The bottom navigation provides access to **Home**, **Search**, **Library**, **Stats**,
**Profile** and **Settings**. Settings has a **Clear** action that removes stored credentials and,
with them, your favorites, wishlist, notification opt-in and cached data.

### Unlock notifications

Turn on **Unlock notifications** in Settings. On Android 13+ the app explains why and asks for the
notification permission; if you deny it (or notifications are off in system settings) the switch
stays off and a button opens the app's notification settings. Android may delay the background
check well beyond 15 minutes when battery saver or Doze is active.

## Privacy and releasing

See the [privacy policy](docs/privacy.md) for what the app stores and sends (everything stays on the
device except requests to RetroAchievements). [RELEASING.md](RELEASING.md) covers signing and the
release checklist, and `store/` holds the draft Google Play listing text and Data safety answers.

## Built with AI assistance

Most of this app's code was written with [Claude Code](https://claude.com/claude-code), an AI coding
assistant, working from instructions in [CLAUDE.md](CLAUDE.md) and the GitHub issues. Commits it
helped write carry a `Co-Authored-By: Claude` trailer. If that matters to you (for example, a
distribution channel with a policy on AI-generated code), please take it into account.

## License

RetroCompanion is licensed under the GNU General Public License, version 3. See [LICENSE](LICENSE).

## Project layout

See [ARCHITECTURE.md](ARCHITECTURE.md) for screens, layers, data flow, and library choices, and
[REQUIREMENTS.md](REQUIREMENTS.md) for the version 1 feature scope. [CLAUDE.md](CLAUDE.md) documents
this project's working rules for AI-assisted changes.
