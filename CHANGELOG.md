# Changelog

All notable changes to RetroCompanion. The full release notes, with download links, are on the
[GitHub releases page](https://github.com/lipofefeyt/RetroCompanion/releases).

## Unreleased

### Added
- About 40 systems in the Unplayed filter, including NES, SNES, Mega Drive, PlayStation and Arcade.
  Choose them from a checklist.
- Six more series in the Unplayed filter: Castlevania, Final Fantasy, Mario, Mega Man, Sonic and
  Zelda.

### Changed
- When RetroAchievements limits requests, the app waits and retries game lists by itself, and stops
  asking if the limit lasts.
- Changing a filter in the Unplayed view now shows the list from the top.
- Updated the libraries the app is built with.

## 1.1.0

### Added
- An Unplayed filter in the Library: Game Boy, Game Boy Color and Game Boy Advance games you
  haven't started.
- A series filter in that view, starting with Pokémon, including ROM hacks with other titles.

### Changed
- Searching game titles now ignores accents, so "pokemon" finds "Pokémon".

## 1.0.2

### Fixed
- Extra blank space on screens: the system-bar insets were applied twice, leaving gaps in the top
  bar and above the bottom tabs.
- Crooked heatmap on Stats: some week columns were slightly larger than others.
- The request log hid your Web API key but still showed your username. It now hides both.

## 1.0.1

Use this version, not 1.0.

### Fixed
- The 1.0 release build crashed on launch because R8 broke the background-work library at startup.

### Added
- Sort a game's achievements by date unlocked, points, rarity or title.

### Changed
- Unlock notifications now pop up on screen.
- Settings explains the roughly 15-minute background check delay.

## 1.0

First release (pre-release; it crashed on launch, see 1.0.1).
