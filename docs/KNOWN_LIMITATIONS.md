# Known limitations (0.1.0-alpha)

**Verification**
- The code has not yet been exercised on physical devices. Physical-device and cross-platform test
  plans are in [DEVELOPMENT.md](../DEVELOPMENT.md); none have been recorded as passed.

**Connectivity**
- Only the local network transport exists. Bluetooth LE, Wi-Fi Direct, direct internet connections and relays are planned.
- Devices must be able to reach each other directly (same Wi-Fi or hotspot, no client isolation).
- IPv4 only for invitations and discovery.
- GhostNet is reachable only while its process runs. Android may stop it in the background. No push delivery
  or background notifications for new messages.

**Messaging**
- Direct text chats only. No groups, attachments inside chats (files go through file sharing), read receipts or typing indicators.
- Messages are stored unencrypted in the app-private database (Android storage encryption still applies).

**File sharing**
- Android to Android only. Single files; no folders, pause/resume or duplicate detection.
- Received files live in the app's private storage; use "Save a copy" to export them.
- Hashing is verified at the end of a transfer; a corrupted transfer is detected after it completes.

**GhostVault**
- Experimental. Flat list of files, no folders, preview or sharing between vault users.
- Host mode needs a foreground notification and stops itself after about five and a half hours.
- Distributed backup and trusted shared storage are not implemented. A remote vault is available only while its host is connected.
- Vault files are only as safe as the device: anyone who unlocks the host phone and the app can export them.

**Identity**
- Restoring a backup replaces the identity and removes all paired devices, chats and vault files on that device.
- There is no app lock (PIN/biometric) yet.

**Not implemented**
GhostWorld (global profiles, usernames, relays, reporting, blocking), group chats, multi-hop mesh forwarding, iOS and browser receivers,
QR-based file transfer invitations, database encryption, R8 shrinking, demo GIF.
