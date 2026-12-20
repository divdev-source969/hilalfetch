# Hilal Fetch

A download manager built on **aria2**, with a Firefox extension that sends downloads to it.

- `android/` — the Android app. It runs aria2c in the background and shows downloads with the Hilal glass look.
- `firefox/` — the Firefox extension. It catches downloads, sends them to aria2, and shows their progress in its own Downloads page (click the toolbar icon).

## Setup

1. Install `HilalFetch.apk` on the phone and open it.
2. In the app's **Settings** tab, tap **Start**. Copy the RPC address and the secret.
3. In Firefox, open the extension's settings and paste the address into **RPC address** and the secret into **Secret**.
4. Downloads started in Firefox now go to the phone. Progress is shown on the extension's Downloads page.

The phone and the computer must be on the same Wi-Fi network.

## Build

Everything builds in `.github/workflows/build.yml`: the aria2c binary (cross-compiled for arm64 with the Android NDK), the APK, and `HilalFetch.xpi`. Push to `main` to get them as artifacts, or push a tag like `v1.0` to publish a release.

## Licence

MIT. See `LICENSE`.
