# Troubleshooting

**"No local network address found" when creating an invitation**
Connect to Wi-Fi or turn on the hotspot. Mobile data alone does not provide a local address.

**The other device does not appear under Nearby**
- Both devices must be on the same network, with GhostNet open on screen.
- Some routers block device-to-device traffic ("client isolation" or "AP isolation"). Try a phone hotspot.
- Guest networks often isolate clients.
- mDNS can be blocked on corporate networks. Pairing by invitation still works because the invitation carries the address.

**Pairing says "Could not reach the other device"**
The invitation contains the inviter's current addresses. If the network changed, create a new invitation.
Check that the inviter's app is open and that nothing blocks port 47474 (or the port shown in Settings > Diagnostics).

**"This invitation has expired"**
Invitations last 10 minutes and work once. Create a new one.

**A paired device stays "Disconnected"**
Open GhostNet on both devices, make sure they are on the same network and tap Connect now. If the other
device removed you, pair again. Android may stop the app in the background to save battery; GhostNet is only reachable while it is running.

**Messages stay "Queued"**
They are sent automatically when the device reconnects. Queued messages never leave the device before then.

**A file transfer failed**
Check free space on the receiver and keep both devices awake and connected. Interrupted transfers must be restarted (resume is planned).

**GhostVault says "not authorized"**
On the host: turn on Host mode, then switch on this device under Authorized devices.

**Host mode turned itself off**
Android limits long-running data-sync services, so host mode stops after about five and a half hours. Switch it on again.

**Build problems**
- Use JDK 17 and Android SDK Platform 35.
- "Could not resolve" errors: check network access to Google's Maven repository and Maven Central.
- If Android Studio does not offer to download Gradle 8.9, run `gradle wrapper --gradle-version 8.9`.

Still stuck? Open an issue with the event log from Settings > Diagnostics (remove anything private).
