# Play submission checklist

Steps only the account owner can do are marked **(you)**. Never put the API key, keystore or any
password in this repo; the Play "App access" form is where a test account goes.

## Already done
- Application ID `io.github.lipofefeyt.retrocompanion`, `versionCode 5` / `versionName 1.2.0`,
  `targetSdk 37`.
- Signed AAB built by the Release workflow and attached to the GitHub release `v1.2.0`
  (`RetroCompanion-v1.2.0.aab`, with `SHA256SUMS.txt`).
- Privacy policy live at <https://lipofefeyt.github.io/RetroCompanion/privacy>.
- Listing text (`listing.md`) and Data safety answers (`data-safety.md`) drafted and matched to the
  current app.

## Before uploading
1. **(you)** Create a Play Console developer account if there isn't one. Personal accounts created
   after November 2023 must run a **closed test with at least 12 testers opted in for 14 days**
   before they can apply for production access; check the Console's current requirement.
2. **(you)** Signing (decided 2027-01-01): GitHub and Play installs must be able to update each other,
   so both use the **same** key. When setting up Play App Signing, before the first upload, choose to
   provide your own app-signing key and upload the existing one. Don't let Google generate a new key.
3. **(you)** Install the signed release build on a device and run the "Testing the minified build"
   checklist in RELEASING.md (the 1.0.1 startup crash was an R8 problem a debug build hid).
4. **(you)** Produce the graphics: 512 x 512 icon (Android Studio, Image Asset, from the launcher
   icon), 1024 x 500 feature graphic, and at least 2 phone screenshots from an account you're happy to
   show. No RetroAchievements logo.

## In the Play Console
1. Create the app: name RetroCompanion, free, app (not game), default language.
2. Main store listing: paste from `listing.md`; add the graphics.
3. App content: privacy policy URL, ads (no), app access (supply a test username and key here),
   content rating questionnaire, target audience 13+ (not for children), Data safety form from
   `data-safety.md`, and the government/financial/health declarations (none apply).
4. Upload `RetroCompanion-v1.2.0.aab` (or a fresh `./gradlew bundleRelease`) to **Internal testing**
   first, add yourself as a tester and install from the Play link.
5. Promote to closed or production when the account's requirements allow.

## Each later release
Bump `versionCode` (it must increase on every upload), update `versionName`, follow RELEASING.md,
and refresh `listing.md` if features changed.
