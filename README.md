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

When Firefox starts a download, the extension sends the link to the phone and stops Firefox's own copy. The phone downloads the file over 10 to 40 connections at once and resumes after pauses or failures. The extension's download page (click the toolbar icon, or it opens by itself) shows live progress, speed, and pause, resume and remove buttons. The file is not downloaded twice.

Firefox's built-in Downloads page can't show progress for a download Firefox didn't run, so progress lives on the extension's page.

## Devices

The app is pure Kotlin, so the same APK runs on 32-bit and 64-bit ARM. It needs Android 11 or later.

The phone and the computer must be on the same Wi-Fi network.

## Build

`.github/workflows/build.yml` builds the APK and `HilalFetch.xpi`. Push to `main` to get them as artifacts, or push a tag such as `v2.0` to publish a release.

## Licence

MIT. See `LICENSE`.
