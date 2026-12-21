# Hilal Fetch

A download manager for Android that receives downloads from Firefox.

- `android/` — the Android app. It runs a small server on port 6800 and downloads files with several connections at once, resuming where they stopped. It uses the Hilal glass look.
- `firefox/` — the Firefox extension. It catches downloads, sends them to the phone, and shows their progress on its own Downloads page (click the toolbar icon).

## Setup

1. Install `HilalFetch.apk` on the phone and open it.
2. In the app's **Settings** tab, tap **Start**. Copy the server address and the secret.
3. In Firefox, open the extension's settings and enter the address under **Phone address** and the secret under **Secret**.
4. Downloads started in Firefox now go to the phone. Firefox's own Downloads panel shows their progress, and the file is saved in Firefox's download folder.

## How it works

The phone downloads the file over 10 to 40 connections at once and resumes after pauses or failures. The extension then asks Firefox to download the file back from the phone, so the transfer shows in Firefox's Downloads panel. Progress there follows the phone's download.

Firefox's progress follows the file in order. It can lag behind the phone's total speed, because the phone's connections finish their parts at different times.

## Devices

The app is pure Kotlin, so the same APK runs on 32-bit and 64-bit ARM. It needs Android 11 or later.

The phone and the computer must be on the same Wi-Fi network.

## Build

`.github/workflows/build.yml` builds the APK and `HilalFetch.xpi`. Push to `main` to get them as artifacts, or push a tag such as `v2.0` to publish a release.

## Licence

MIT. See `LICENSE`.
