# Privacy policy (template)

*This is a template for the GhostNet project. If you distribute your own build, review it, adjust it
to your situation and have it checked by a qualified person where required.*

**Effective date:** 2026-12-15

## Summary

GhostNet does not collect, transmit or sell personal data to the developer or to any third party.
There is no account, no analytics, no advertising and no developer-operated server.

## What stays on your device

- Your identity (key pair and display name)
- Paired devices, chats and transfer history
- Files you receive and files in your GhostVault
- Settings

## What leaves your device

Only what you choose to send to a device you have paired with: chat messages, files you pick, and
vault operations you start. This traffic goes directly to that device over an encrypted connection on
your local network. While GhostNet is open it announces its presence (device id and display name) to
other devices on the same network using mDNS. Anyone on that network can see this announcement.

## Permissions

| Permission | Why |
| --- | --- |
| Internet / network state / Wi-Fi state / multicast | Local connections and discovery on the same network |
| Camera | Scanning an invitation QR code, only while the scanner is open |
| Notifications | The notice shown while GhostVault host mode runs |
| Foreground service (data sync) | Keeps host mode running while it is switched on |

GhostNet does not request contacts, location, microphone, SMS or broad storage access. Files are
read only when you pick them with the system file picker.

## Your controls

- Remove a device at any time (Connect > Trusted devices).
- Delete all local data (Settings > Privacy). This removes the identity, chats, received files and vault files.
- Delete an account: there is no account to delete.
- Export your identity (Settings > Identity backup).

## Children

GhostNet is not directed at children and does not knowingly collect data from anyone.

## Changes and contact

Changes to this policy are recorded in the repository history. Questions: open an issue at
https://github.com/surya404root/ghostnet.
