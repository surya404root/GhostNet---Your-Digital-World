package io.github.surya404root.ghostnet.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import io.github.surya404root.ghostnet.crypto.Codec
import io.github.surya404root.ghostnet.data.PeerEntity
import io.github.surya404root.ghostnet.net.Invite
import io.github.surya404root.ghostnet.net.InviteException

@Composable
fun ConnectScreen(vm: AppViewModel, onOpenChat: (String) -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val peers by vm.peers.collectAsStateWithLifecycle()
    val sessions by vm.node.sessions.collectAsStateWithLifecycle()
    val nearbyMap by vm.node.nearby.collectAsStateWithLifecycle()

    var invite by remember { mutableStateOf<Invite?>(null) }
    var inviteHint by remember { mutableStateOf<String?>(null) }
    var link by rememberSaveable { mutableStateOf("") }
    var parseError by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<Invite?>(null) }
    var removeTarget by remember { mutableStateOf<PeerEntity?>(null) }

    val scanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        result.contents?.let {
            link = it
            parseError = null
        }
    }

    LaunchedEffect(vm.pendingInvite) {
        vm.pendingInvite?.let {
            link = it
            parseError = null
            vm.pendingInvite = null
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Connect", style = MaterialTheme.typography.titleLarge)

        GlassCard {
            Text("Invite a device", style = MaterialTheme.typography.titleMedium)
            Muted(
                "Show this QR code to someone on the same Wi-Fi or hotspot. The code only carries pairing " +
                    "details; it does not create a connection by itself. It expires after 10 minutes and works once."
            )
            val inv = invite
            if (inv == null) {
                GhostButton(
                    text = "Create invitation",
                    onClick = {
                        val created = vm.createInvite()
                        if (created == null) {
                            inviteHint = "No local network address found. Connect to Wi-Fi or turn on your hotspot, " +
                                "then try again."
                        } else {
                            inviteHint = null
                            invite = created
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
                )
                inviteHint?.let { Text(it, color = Ghost.Amber, modifier = Modifier.padding(top = 8.dp)) }
            } else {
                val bitmap = remember(inv) { qrBitmap(inv.toLink()).asImageBitmap() }
                Column(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(
                        bitmap = bitmap,
                        contentDescription = "Invitation QR code",
                        modifier = Modifier.size(240.dp).clip(RoundedCornerShape(12.dp))
                    )
                    Muted("Addresses: ${inv.hosts.joinToString(", ")} · port ${inv.port}")
                }
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostButton("Copy link", { clipboard.setText(AnnotatedString(inv.toLink())) }, filled = false)
                    GhostButton(
                        "Share",
                        {
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, inv.toLink())
                            }
                            context.startActivity(Intent.createChooser(send, "Share invitation"))
                        },
                        filled = false
                    )
                    GhostButton("Hide", { invite = null }, filled = false)
                }
            }
        }

        GlassCard {
            Text("Join with an invitation", style = MaterialTheme.typography.titleMedium)
            Muted("Scan the other device's QR code or paste its invitation link.")
            OutlinedTextField(
                value = link,
                onValueChange = {
                    link = it
                    parseError = null
                },
                label = { Text("Invitation link") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
            )
            parseError?.let { Text(it, color = Ghost.Danger, modifier = Modifier.padding(top = 4.dp)) }
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostButton(
                    "Scan QR",
                    {
                        scanner.launch(
                            ScanOptions()
                                .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                                .setPrompt("Scan a GhostNet invitation")
                                .setBeepEnabled(false)
                                .setOrientationLocked(false)
                        )
                    },
                    filled = false
                )
                GhostButton(
                    if (vm.pairing) "Pairing..." else "Pair",
                    {
                        try {
                            val parsed = Invite.parse(link)
                            if (parsed.isExpired()) parseError = "This invitation has expired. Ask for a new one."
                            else confirm = parsed
                        } catch (e: InviteException) {
                            parseError = e.message
                        }
                    },
                    enabled = link.isNotBlank() && !vm.pairing
                )
            }
        }

        SectionTitle("Nearby on this network")
        Muted("Devices running GhostNet on your Wi-Fi or hotspot. Being listed here does not make a device trusted.")
        if (nearbyMap.isEmpty()) {
            GlassCard { Muted("No devices found. Both devices must be on the same network, with GhostNet open.") }
        }
        for (d in nearbyMap.values) {
            val paired = peers.any { it.peerId == d.peerId }
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(if (paired) Ghost.Green else Ghost.Violet)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(d.name, fontWeight = FontWeight.SemiBold)
                        Muted(
                            (if (paired) "Paired" else "Not paired. Use an invitation to pair.") +
                                " · ${d.host}"
                        )
                    }
                    if (paired && !sessions.containsKey(d.peerId)) {
                        TextButton(onClick = { vm.connectNow(d.peerId) }) { Text("Connect") }
                    }
                }
            }
        }

        SectionTitle("Trusted devices")
        if (peers.isEmpty()) GlassCard { Muted("No trusted devices yet.") }
        for (p in peers) {
            val s = sessions[p.peerId]
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(if (s != null) Ghost.Green else Ghost.Muted)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.displayName, fontWeight = FontWeight.SemiBold)
                        Muted(
                            if (s != null) "Connected · ${s.transport}"
                            else "Disconnected · last seen ${timeAgo(p.lastSeen)}"
                        )
                    }
                }
                Text(
                    Codec.fingerprint(p.peerId),
                    color = Ghost.Muted,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 6.dp)
                )
                Row {
                    TextButton(onClick = { onOpenChat(p.peerId) }) { Text("Chat") }
                    if (s == null) TextButton(onClick = { vm.connectNow(p.peerId) }) { Text("Connect now") }
                    TextButton(onClick = { removeTarget = p }) { Text("Remove", color = Ghost.Danger) }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }

    confirm?.let { inv ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("Pair with ${inv.name}?") },
            text = {
                Text(
                    "Device fingerprint:\n${Codec.fingerprint(inv.peerId)}\n\n" +
                        "The other device must approve the request too. Only continue if you trust the " +
                        "person who showed you this invitation."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.pair(link)
                    link = ""
                    confirm = null
                }) { Text("Pair") }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } }
        )
    }

    removeTarget?.let { p ->
        AlertDialog(
            onDismissRequest = { removeTarget = null },
            title = { Text("Remove ${p.displayName}?") },
            text = {
                Text(
                    "This revokes the device's access, ends any connection and deletes your chat with it. " +
                        "It can only reconnect after a new pairing."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.removePeer(p.peerId)
                    removeTarget = null
                }) { Text("Remove", color = Ghost.Danger) }
            },
            dismissButton = { TextButton(onClick = { removeTarget = null }) { Text("Cancel") } }
        )
    }
}
