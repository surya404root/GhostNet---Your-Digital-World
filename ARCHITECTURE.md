# Architecture

GhostNet is a single-module Android app written in Kotlin with Jetpack Compose. State flows in one
direction: the network engine and database produce `StateFlow`s, the view model exposes them, and
Compose screens render them.

```
Compose screens (ui/)
        |  observe StateFlow / call actions
   AppViewModel
        |
   AppContainer ---- AppSettings (SharedPreferences)
        |
   GhostNode (net/) ---- Room database (data/) ---- VaultStore (vault/)
        |                                                |
   TLS sessions, Discovery                       VaultCrypto (crypto/)
        |
   IdentityCrypto / TlsFactory / KeystoreSecretWrapper (crypto/)
```

## Packages

| Package | Responsibility |
| --- | --- |
| `crypto` | Identity creation, certificate pinning model, TLS contexts, Keystore key wrapping, HKDF, streaming vault encryption. Android-free except `KeystoreSecretWrapper`, so most of it is unit-tested on the JVM. |
| `net` | Frame format, pairing, sessions, messaging, file transfer, vault protocol, mDNS discovery, rate limiting. |
| `data` | Room entities and DAOs, settings. |
| `vault` | Encrypted flat file store. |
| `ui` | Screens, theme and shared components. |

The folder layout suggested in the original specification (separate `bluetooth/`, `wifi/`,
`ghostworld/` modules and so on) is intentionally not created yet. Modules for transports that do not
exist would be empty shells. They will be split out when those features are implemented.

## Key decisions

- **Mutual TLS with self-signed certificates** instead of a custom handshake. Device identity is
  `SHA-256(SubjectPublicKeyInfo)`. TLS proves key possession; the app decides whom to trust.
- **One protocol, one session per peer.** Chat, file transfer and vault commands are frames on the same
  authenticated stream. See [PROTOCOL.md](PROTOCOL.md).
- **Sender hashes while streaming.** The SHA-256 travels in the final frame, so large files are never
  read twice.
- **Vault plaintext never touches disk.** Uploaded vault files are encrypted while they arrive.
- **Replies never block the read loop.** This avoids deadlocks when both sides send large files.
- **Duplicate-session tie-break.** If two devices dial each other at once, the session initiated by the
  device with the lower id is kept on both sides.

## Lifecycle

The node runs inside the application process. While the app is closed or the process is killed, the
device is not reachable. GhostVault host mode shows a foreground notification to keep the process
alive, and turns itself off after about five and a half hours because Android limits long-running
data-sync services.
