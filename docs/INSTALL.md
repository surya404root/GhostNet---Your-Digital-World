# Installation guide

## Option 1: build from source (recommended while GhostNet is pre-release)

See [DEVELOPMENT.md](../DEVELOPMENT.md). In short: open the project in Android Studio, connect a device
with USB debugging enabled, press Run.

## Option 2: install an APK

1. Download `app-debug.apk` from the CI run artifacts or an APK from the GitHub Releases page.
2. On the phone open the file. Android asks you to allow installing from that source; allow it for the
   app you used to open the file (browser or file manager), then install.
3. Verify the download against the checksum published with the release when one is provided.
4. After installing, turn "install unknown apps" back off for that source.

With adb: `adb install -r app-debug.apk`

## First run

1. Choose a display name and create your identity.
2. Allow the camera only when you scan a QR code. Allow notifications if you plan to use GhostVault host mode.
3. Connect both devices to the same Wi-Fi network or one device's hotspot.

## Updating

Install the new APK over the old one. Always use APKs signed with the same key; otherwise Android
requires uninstalling first, which deletes local data. Export an identity backup before uninstalling.

## Getting an APK without installing Android Studio

1. Push this repository to GitHub.
2. Open the **Actions** tab, choose **CI**, and press **Run workflow** (or just push a commit).
3. When the run finishes, open it and download the **ghostnet-debug-apk** artifact (a zip containing `app-debug.apk`).
4. Unzip it and install the APK on your phone. Debug builds are signed with Android's debug key, so they install directly.
