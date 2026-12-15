# Changelog

All notable changes are documented here. The format follows [Keep a Changelog](https://keepachangelog.com/),
and the project uses semantic versioning once 1.0 is reached.

## [0.1.0-alpha] - 2026-12-15

First public source release. Not yet verified on physical devices.

### Added
- Local identity (ECDSA P-256 + self-signed certificate), Keystore-wrapped, with passphrase-protected backup and restore.
- Mutually authenticated TLS sessions with pinned device ids.
- mDNS discovery of nearby devices.
- Pairing with one-time QR/link invitations and approval on the inviter's device.
- Private chat with delivery status, offline queue and disappearing messages.
- File sharing with approval, chunking, SHA-256 verification, cancellation and history.
- GhostVault host mode (experimental): encrypted storage, per-device authorization, remote list, upload, download and delete.
- Home dashboard with animated network view, diagnostics screen, privacy controls and local data deletion.
- Unit tests for crypto, protocol, invitations and TLS; instrumentation tests for the Keystore wrapper and database.
- Documentation, GitHub Actions CI and release workflow.

### Not included (planned)
Bluetooth and Wi-Fi Direct transports, group chats, mesh forwarding, GhostWorld and relays, pause/resume,
vault folders, distributed backup, iOS and browser receivers, database encryption.

### Changed
- App label is now "GhostNet — Your Digital World".
