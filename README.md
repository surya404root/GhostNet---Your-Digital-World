# GhostNet

**Connect Beyond the Internet.**

GhostNet is an open-source Android app for private, device-to-device messaging, file sharing and
personal storage that works on a local network with no accounts, no developer-run servers and no
internet connection.

> **Status: pre-release (0.1.0-alpha).** The code has not yet been verified on physical devices.
> The 1.0 quality gates in [docs/RELEASE.md](docs/RELEASE.md) are not met, so this is not a 1.0 release.
> Features are labelled below as *Implemented*, *Experimental* or *Planned*. Nothing marked
> *Planned* exists in the app.

![Design preview](docs/screenshots/ui-preview.png)

*The image above is a design preview of the interface, not a capture from a device. Real screenshots
will be added after the first on-device test round (see [docs/screenshots](docs/screenshots/README.md)).*

## What works today

| Area | State | Notes |
| --- | --- | --- |
| Identity (ECDSA P-256 key + self-signed certificate, created on device) | Implemented | Private key wrapped by the Android Keystore |
| Passphrase-protected identity backup and restore | Implemented | PBKDF2-HMAC-SHA256 + AES-256-GCM |
| Nearby discovery on the local network (mDNS / DNS-SD) | Implemented | Discovery never grants trust |
| Pairing by QR code, link or deep link, with consent on both sides | Implemented | One-time, 10-minute invitations |
| Authenticated, encrypted sessions (mutual TLS 1.3 / 1.2, pinned device ids) | Implemented | Local network transport only |
| Private chat with delivery status, offline queue, disappearing messages | Implemented | Text only |
| File sharing with explicit approval, chunking, SHA-256 verification, cancel, history | Implemented | Android to Android |
| GhostVault host mode, encrypted storage, per-device authorization, remote list/upload/download/delete | Experimental | Flat file list, no folders |
| Network dashboard with animated nodes, diagnostics | Implemented | |
| Rate limiting, size limits, input validation | Implemented | |
| Bluetooth LE and Wi-Fi Direct transports | Planned | |
| Group chats | Planned | |
| Multi-hop store-and-forward mesh | Planned | |
| GhostWorld: global profiles, usernames, Nostr-compatible relays | Planned | Needs shared discovery infrastructure |
| Pause/resume for transfers | Planned | Cancel works; interrupted transfers must be restarted |
| iOS and browser receivers | Planned | Protocol is documented in [PROTOCOL.md](PROTOCOL.md) |
| Folders, preview, distributed encrypted backup in GhostVault | Planned | |
| Encrypted chat database | Planned | Messages are stored in an app-private SQLite database |

See [docs/KNOWN_LIMITATIONS.md](docs/KNOWN_LIMITATIONS.md) for the full list.

## Quick start

Requirements: Android Studio (Ladybug or newer) with JDK 17, Android SDK 35, and two Android 8.0+
devices on the same Wi-Fi network or hotspot.

1. Open this folder in Android Studio and let Gradle sync.
2. Run the `app` configuration on both devices (or `gradle :app:assembleDebug` and install the APK).
3. On each device, create an identity.
4. On device A: **Connect > Create invitation**. On device B: **Connect > Scan QR** and confirm.
5. Device A approves the pairing request. Both devices now show as connected.
6. Chat, send files (the **+** button in a chat), or turn on GhostVault host mode.

More detail: [docs/INSTALL.md](docs/INSTALL.md) and [DEVELOPMENT.md](DEVELOPMENT.md).

## How it stays private

- No account, no analytics, no ads, no developer-operated backend, no cloud dependency.
- Every connection uses mutually authenticated TLS. A device is identified by the hash of its public key.
- Messages and files go directly between paired devices. Nothing is uploaded anywhere.
- GhostVault files are encrypted at rest with per-file keys; the master key is protected by the Android Keystore.

Read [SECURITY.md](SECURITY.md) for the threat model and its limits. GhostNet has **not** been independently audited.

## Repository layout

```
app/                    Android application (single Gradle module)
  src/main/java/.../crypto     identity, TLS, key wrapping, vault file encryption
  src/main/java/.../net        link protocol, pairing, sessions, discovery, transfers
  src/main/java/.../data       Room database and settings
  src/main/java/.../vault      encrypted vault store
  src/main/java/.../ui         Jetpack Compose screens
  src/test, src/androidTest    unit and instrumentation tests
docs/                   Install, release, troubleshooting, limitations
PROTOCOL.md             Link protocol specification
ARCHITECTURE.md         Design overview
SECURITY.md             Threat model and vulnerability reporting
PRIVACY.md              Privacy policy template
```

## Contributing

Contributions are welcome. Please read [CONTRIBUTING.md](CONTRIBUTING.md) and the
[Code of Conduct](CODE_OF_CONDUCT.md).

## License

Apache License 2.0. See [LICENSE](LICENSE) and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
