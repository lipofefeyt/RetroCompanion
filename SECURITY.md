# Security policy

## Reporting a vulnerability

Please report security problems privately through GitHub's
[private vulnerability reporting](https://github.com/lipofefeyt/RetroCompanion/security/advisories/new)
rather than opening a public issue.

Include what you found, how to reproduce it, and the app version. Don't include a real
RetroAchievements Web API key or any real account data in a report.

## Supported versions

Only the latest release receives fixes.

## How credentials are handled

The Web API key is entered by the user in Settings and stored on the device, encrypted with Tink AEAD
under a key held in the Android Keystore. It is excluded from backups and redacted, along with the
username, from request logs. See `ARCHITECTURE.md` and the
[privacy policy](https://lipofefeyt.github.io/RetroCompanion/privacy).
