# Biju's UPnP

A UPnP media server for Android. Share videos, music and pictures with devices on the same Wi-Fi/LAN.

## Features
- Start/stop the server, with a notification Stop button; runs in the background
- Share all storage, selected folders and/or all media; optional hidden files
- Warnings for no Wi-Fi/Hotspot and battery optimisation; one-tap restart when needed
- Remove shared folders with one tap
- Editable server name; Material theme
- Android 8.0 or later; one APK for all devices

## Install and use
1. Download the APK from **Releases** and install it.
2. Allow storage (All files access) and notification permissions.
3. Pick what to share in **Options** / **Folders**, then tap **Start server**.
4. On another device open a UPnP player (e.g. VLC > Local Network).

Share only on trusted networks: anyone on the same network can browse your shared files.
If the server stops with the screen off, set the app's battery use to Unrestricted.
If you change networks or the server name, tap **Restart server**.

See [CHANGELOG.md](CHANGELOG.md) for what's new.

## Signing key setup (once)
In Termux (skip the first line on a PC with OpenSSL):

    pkg install openssl-tool
    openssl req -x509 -newkey rsa:2048 -nodes -days 10000 -subj "/CN=vmahato" -keyout key.pem -out cert.pem
    openssl pkcs12 -export -inkey key.pem -in cert.pem -name vmahato -out my.keystore
    base64 my.keystore | tr -d '\n' > my.keystore.txt
    rm key.pem cert.pem

Back up `my.keystore` and its password outside Termux. Never commit or share them.

Add these in the repo under **Settings > Secrets and variables > Actions**:

| Secret | Value |
|---|---|
| `KEYSTORE_BASE64` | contents of `my.keystore.txt` |
| `KEYSTORE_PASSWORD` | export password |
| `KEY_ALIAS` | `vmahato` |

## Build with GitHub Actions
Push to the repo, or use **Actions > Build APK > Run workflow**.
- With secrets: signed release APK, published to **Releases** (default branch only).
- Without secrets (e.g. forks): test APK under the run's **Artifacts** only. Each build has a different key, so uninstall before installing another.

## Build with Android Studio
Use Gradle 8.7 and JDK 17. Choose **Build > Generate Signed App Bundle / APK > APK**, select `my.keystore`,
enter the password and alias `vmahato`, and pick **release**.
Local builds have version code 101. To install over a newer GitHub build, raise the `'1'` in `app/build.gradle`.

## Releasing an update
Add a new `## ` section at the **top** of `CHANGELOG.md`, then commit and push. It appears in the GitHub release.

## Code map
- `Shares.java`: options and sharing rules
- `UpnpServer.java`: discovery, browsing, streaming
- `MainActivity.java`: the three tabs
- `ServerService.java`: background service and notification
