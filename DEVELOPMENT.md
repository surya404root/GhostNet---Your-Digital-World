# Development

## Requirements

- JDK 17
- Android Studio Ladybug (2024.2) or newer, with Android SDK Platform 35
- Two Android 8.0+ (API 26) devices on the same network for realistic testing. Emulators on separate
  hosts do not see each other through mDNS.

## Build

```bash
gradle wrapper --gradle-version 8.9   # once; creates ./gradlew and the wrapper jar
./gradlew :app:assembleDebug          # app/build/outputs/apk/debug/
./gradlew :app:testDebugUnitTest      # JVM unit tests
./gradlew :app:connectedDebugAndroidTest   # needs a device or emulator
```

Android Studio can open the project directly; it downloads Gradle 8.9 from
`gradle/wrapper/gradle-wrapper.properties`. The wrapper jar and scripts are not committed in this
source drop; generate them once with the command above and commit them if you want `./gradlew`.

Versions are pinned: AGP 8.7.3, Kotlin 2.0.21, KSP 2.0.21-1.0.28, Compose BOM 2024.12.01, Room 2.6.1.

## Debug vs release

The debug build uses the application id suffix `.debug`, so it can be installed beside a release build.
See [docs/RELEASE.md](docs/RELEASE.md) for signing.

## Manual test checklist (two devices)

- Create identities on both; pair by QR; approve; both show connected.
- Chat both ways; turn Wi-Fi off on one, send messages, turn it back on: they must arrive once.
- Send a large file; cancel one transfer; interrupt Wi-Fi mid-transfer and confirm it ends as failed.
- Decline an incoming file; verify nothing is stored.
- Host mode on, authorize the other device, upload and download; revoke access and confirm refusal.
- Remove a device and confirm it cannot reconnect without pairing.
- Expired or reused invitation is rejected.

Record what you actually ran in the pull request.

## Project conventions

- Protocol and crypto code lives in `crypto/` and `net/Protocol.kt` and is JVM-testable.
- UI never talks to sockets; it goes through `AppViewModel` and `GhostNode`.
- Database schema changes require a Room migration and a bumped version. Schemas are exported to `app/schemas/`.
