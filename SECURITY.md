# Security

## Reporting a vulnerability

Please report vulnerabilities privately through GitHub's "Report a vulnerability" form for this
repository (Security > Advisories). Do not open a public issue. Include the version, steps to
reproduce and the impact. We aim to acknowledge reports within a week.

GhostNet is pre-release software and has **not** been independently audited or certified. Do not
rely on it to protect information whose exposure would cause serious harm.

## Security design

| Goal | Mechanism |
| --- | --- |
| Device identity | ECDSA P-256 key pair and self-signed certificate created on the device; peer id = SHA-256 of the public key |
| Authenticated, encrypted sessions | TLS 1.3 (1.2 fallback) with mutual certificate authentication; peer id pinned on every connection |
| Secure local key storage | Identity key and vault master key are wrapped with an AES-256-GCM key held in the Android Keystore |
| Secure invitations | 128-bit one-time token, 10-minute expiry, inviter id pinned from the QR/link, explicit approval by the inviter |
| Consent | Pairing, incoming files and vault access each require an explicit user action |
| File integrity | SHA-256 over the whole file, verified by the receiver; chunk sizes bounded |
| Vault encryption at rest | Per-file keys (HKDF) and chunked AES-256-GCM with counter nonces and truncation protection |
| Abuse prevention | Frame size limit, per-session rate limit, per-address limit for unpaired peers, concurrency limit, input validation, file-name sanitization |
| Revocation | Removing a device deletes its trust record and closes its session; vault access is a separate per-device switch |
| Identity backup | PBKDF2-HMAC-SHA256 (210 000 iterations) + AES-256-GCM, user-chosen passphrase |

No custom cryptographic algorithms are used. The protocol composes TLS, AES-GCM, HKDF and PBKDF2 from
the platform and the Bouncy Castle certificate builder.

## Threat model

**Assets:** private identity key, message contents, shared files, vault files, list of paired devices.

**Adversaries considered**

1. *Passive network observer on the same Wi-Fi.* Sees that TLS connections exist and mDNS announcements
   (peer id and display name). Cannot read content.
2. *Active attacker on the same network.* Can connect to the listening port and try to pair, replay or
   fuzz. Mitigated by mutual authentication, one-time tokens, approval prompts, rate limits and strict
   parsing. Cannot impersonate a paired device without its private key.
3. *Malicious paired device.* Limited to what the user allowed: chat messages and offered files (each
   needs approval). It cannot access the vault unless authorized. File names are sanitized and sizes
   limited.
4. *Someone who finds the unlocked phone.* Out of scope; GhostNet has no app lock yet.
5. *Someone who steals a locked phone.* App data is protected by Android's file-based encryption; the
   identity key is additionally wrapped by a Keystore key.

**Out of scope or not mitigated in this version**

- The chat database is **not encrypted** beyond Android's own storage encryption. Rooted devices and
  forensic extraction can read it.
- Metadata: paired devices see each other's addresses; mDNS reveals presence and display name to the local network.
- The QR code/link is a bearer secret for 10 minutes. Anyone who photographs it can request pairing, but
  the inviter must still approve and sees the requester's name and fingerprint.
- No protection against a compromised device or a malicious operating system.
- Denial of service by a local attacker (connection flooding) is only partly mitigated.
- No forward secrecy beyond what TLS provides per connection; no protection of stored messages against later key compromise.
- Android clipboard and share sheets can expose invitation links to other apps.

## Dependencies

Keep dependencies updated and review release notes for security fixes. Versions are pinned in the Gradle files.
