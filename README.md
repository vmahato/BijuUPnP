# Biju's UPnP

A UPnP media server for Android. Share videos, music and pictures with devices on the same Wi-Fi/LAN.

## Features
- Start/stop the server, with a notification Stop button; runs in the background
- Share all storage, selected folders and/or all media; optional hidden files
- Warnings for no Wi-Fi/Hotspot and battery optimisation; one-tap restart when needed
- Remove shared folders with one tap
- Swipe left or right to switch tabs
- Custom port number (default 8200)
- Notice when a new version is released
- Automatic server restart after network changes
- Optional automatic update check
- About screen with version and repository link
- Editable server name; Material theme
- Android 7.0 or later; one APK for all devices

## Install and use
1. Download the APK from **Releases** and install it.
2. Allow storage (All files access) and notification permissions.
3. Pick what to share in **Options** / **Folders**, then tap **Start server**.
4. On another device open a UPnP player (e.g. VLC > Local Network).

Share only on trusted networks: anyone on the same network can browse your shared files.
If the server stops with the screen off, set the app's battery use to Unrestricted.
The server restarts by itself after a network change. If you change the server name or port, tap **Restart server**.

See [CHANGELOG.md](CHANGELOG.md) for what's new.

## Permissions
| Permission | Why |
|---|---|
| All files access (Android 11+) or Storage (Android 7 to 10) | Read the media you share |
| Notifications | Show the running server and its Stop button |
| Internet, network and Wi-Fi state | Serve files on your network and check for updates |
| Wi-Fi multicast | Let other devices discover the server |
| Foreground service, wake lock | Keep serving in the background |
| Ignore battery optimisation | Only if you choose to disable it |

## Privacy
- No account, ads, analytics or tracking.
- Your files and settings are not uploaded to any server.
- If **Auto check for updates** is on (the default), the app asks GitHub for the latest release when it opens. GitHub receives your IP address as with any web request.
- While the server runs, anyone on the same network can browse and play shared files. Traffic is not encrypted, so use trusted networks only.

## Supported Android versions
- Minimum: Android 7.0 (API 24)
- Highest targeted: Android 14 (API 34). Newer versions should work but are not guaranteed.

## Tech stack
- Java 17, Android SDK
- Material Components (Material 3), ViewPager2
- UPnP: SSDP discovery, HTTP streaming and ContentDirectory written in the app, with no UPnP library
- Gradle 8.7, Android Gradle Plugin 8.5.2, GitHub Actions

## Code map
- `Shares.java`: options and sharing rules
- `UpnpServer.java`: discovery, browsing, streaming
- `MainActivity.java`: the three tabs
- `ServerService.java`: background service and notification

## License
[GNU General Public License v3.0](LICENSE)
