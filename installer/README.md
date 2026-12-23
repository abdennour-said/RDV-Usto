# RDV USTO – installer for macOS

## Build it
From the project folder (Terminal):

    bash installer/build-mac.sh

Result: `dist/RDV USTO-1.0.dmg` (about 95 MB). It contains its own Java: nothing else to install, except MySQL.

## Install it
1. Double-click `RDV USTO-1.0.dmg`.
2. Drag **RDV USTO** onto **Applications**.
3. Database settings (once per computer): copy `db.properties` to `~/.rdv-usto/db.properties`.
   On a new database, also run the scripts of `database/` once (for the support space: `support.sql`, then `support_v2.sql`; for ratings and the waiting list: `features_v3.sql`).
4. Start MySQL, then open **RDV USTO** from Applications or Launchpad.

The first time, macOS may say the app is from an "unidentified developer" (it is not signed with an Apple
certificate): right-click the app → **Open** → **Open**. The first use of the voice mode asks for the microphone.

## Files
- `build-mac.sh` – the build script (jpackage, only the Java modules the app needs).
- `mac/Info.plist` – name, version, category, why the app asks for the microphone.
- `mac/RDV USTO.icns` – the app icon (the university logo, without background).
