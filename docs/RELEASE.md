# Releasing

## 1.0 quality gates

GhostNet must not be called 1.0 until all of these are true and recorded:

1. The application builds successfully (CI green).
2. Core local messaging works on two physical devices.
3. Nearby connections are tested.
4. File sharing works between supported devices.
5. GhostVault stores and retrieves files.
6. Unauthorized storage access is prevented (tested with an unauthorized device).
7. Encrypted sessions are tested (including wrong-identity rejection).
8. Network failures are handled (Wi-Fi off, disconnects, expired invitations).
9. Offline functionality is verified.
10. Documentation matches the implementation.
11. No secret credentials are committed.
12. Release signing and installation instructions are complete.

Current status: gates 1-10 are not yet verified. Gate 11 is enforced by `.gitignore`; gate 12 is covered below.

## Create a signing key (once)

```bash
keytool -genkeypair -v -keystore ghostnet-release.jks -alias ghostnet \
  -keyalg RSA -keysize 4096 -validity 10000
```

Store the keystore and passwords in a password manager. If you lose the key you cannot update installed copies.
**Never commit the keystore or `keystore.properties`.**

## Local signed build

```bash
cp keystore.properties.example keystore.properties   # fill in real values
./gradlew :app:assembleRelease :app:bundleRelease
# APK: app/build/outputs/apk/release/   AAB: app/build/outputs/bundle/release/
```

Without `keystore.properties` the release APK is unsigned and cannot be installed.

## CI release

Add repository secrets `KEYSTORE_BASE64` (`base64 -w0 ghostnet-release.jks`), `KEYSTORE_PASSWORD`,
`KEY_ALIAS` and `KEY_PASSWORD`, then push a tag such as `v0.1.0-alpha`. The Release workflow builds the
APK and bundle and attaches them to a GitHub release.

## Checklist before tagging

- Update `versionCode` and `versionName` in `app/build.gradle.kts`.
- Update `CHANGELOG.md` and the status tables in `README.md`.
- Run the manual checklist in `DEVELOPMENT.md` on two devices and note the results in the release notes.
- Review dependency licenses in `THIRD_PARTY_NOTICES.md`.
