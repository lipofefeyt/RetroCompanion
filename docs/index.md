# RetroCompanion

An Android companion app for [RetroAchievements](https://retroachievements.org): your recent games
and unlocks, progress toward mastery, daily streaks, a wishlist, share cards and optional unlock
notifications.

**[Download the latest APK](https://github.com/lipofefeyt/RetroCompanion/releases/latest)**
(Android 7.0 or later). You need a free RetroAchievements account and your own Web API key.

<p>
  <img src="images/home.png" width="240" alt="Home: profile, Achievement of the Week and recently played games">
  <img src="images/game-details.png" width="240" alt="Game details: unlocked achievements sorted by date, with rarity and share buttons">
  <img src="images/stats.png" width="240" alt="Stats: streaks, a 26-week unlock heatmap and library totals">
  <img src="images/wishlist.png" width="240" alt="Library: the wishlist filter and import from RetroAchievements">
  <img src="images/unplayed.png" width="240" alt="Library: unplayed Zelda games on seven systems">
  <img src="images/systems.png" width="240" alt="Checklist of systems for the Unplayed filter">
</p>

<img src="images/share-card.png" width="480" style="max-width: 100%" alt="Share card for an unlocked achievement in Sonic Jam">

## Demo

<video src="media/demo.mp4" width="270" style="max-width: 100%" controls muted playsinline preload="metadata">
  <a href="media/demo.mp4">Download the demo video (MP4)</a>
</video>

## What it does

- **Home:** recently played games, the last 7 days of unlocks and the Achievement of the Week.
- **Game details:** every achievement with badge, points, rarity, filters and sorting.
- **Unplayed games:** the games you haven't started on about 40 systems, with filters for
  series such as Pokémon, Mario and Zelda.
- **Stats:** totals, completion by console, games closest to mastery, streaks and a 26-week heatmap.
- **Share cards:** turn a completed game or an earned achievement into an image.

## How it is built

Kotlin and Jetpack Compose, with encrypted credential storage, offline caching, rate-limit
handling, background polling and signed releases from CI. The
[engineering highlights](https://github.com/lipofefeyt/RetroCompanion#engineering-highlights) link
to the code. Most of it was written with an AI coding assistant, as the
[README explains](https://github.com/lipofefeyt/RetroCompanion#built-with-ai-assistance).

[Source code](https://github.com/lipofefeyt/RetroCompanion) (GPL-3.0) ·
[Privacy policy](privacy.md)

RetroCompanion is an unofficial, fan-made app. It is not affiliated with, endorsed by, or sponsored
by RetroAchievements.
