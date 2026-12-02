# Contributing

Thanks for your interest in RetroCompanion. The project is GPL-3.0; contributions are accepted under
the same license.

## Before you start
- Open an issue first for anything beyond a small fix, so the approach can be agreed.
- Check the [RetroAchievements API docs](https://api-docs.retroachievements.org) before relying on an
  endpoint path, parameter or response field.

## Rules
- **Never commit a real API key, username or account data.** Tests use sample data only. The key is
  entered at runtime in Settings.
- Don't commit `local.properties` or `keystore.properties`.
- Store credentials with DataStore and Tink AEAD (`data/local/CredentialsCipher.kt`), not
  `EncryptedSharedPreferences`.
- One commit per issue. Write `Closes #N` only when every acceptance criterion is met, otherwise
  `Refs #N`.

## Building and testing
```
./gradlew ktlintCheck testDebugUnitTest lintDebug
./gradlew ktlintFormat         # fixes most style problems; CI fails on ktlintCheck
./gradlew koverHtmlReport      # coverage report in app/build/reports/kover/html
./gradlew bundleRelease        # exercises R8; run it for dependency or serialisation changes
```
On WSL with the SDK on Windows, use `cmd.exe /c "gradlew.bat <task> --console=plain"` from the
project's `/mnt/c/...` path instead. Don't edit `sdk.dir`.

Unit tests are JVM-only and use hand-written fakes (see `app/src/test/.../testutil`). Instrumented
tests run with `./gradlew connectedDebugAndroidTest` on an emulator or device.

Releases follow `RELEASING.md`.
