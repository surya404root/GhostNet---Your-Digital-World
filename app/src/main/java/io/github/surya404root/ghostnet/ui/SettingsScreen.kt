package io.github.surya404root.ghostnet.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.surya404root.ghostnet.crypto.Codec
import io.github.surya404root.ghostnet.net.NetUtil

private val DISAPPEAR_OPTIONS = listOf(
    "Off" to 0,
    "1 hour" to 3600,
    "1 day" to 86_400,
    "7 days" to 604_800
)

@Composable
fun SettingsScreen(vm: AppViewModel) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val name by vm.settings.displayName.collectAsStateWithLifecycle()
    val disappear by vm.settings.disappearSec.collectAsStateWithLifecycle()
    val peerId by vm.node.localPeerId.collectAsStateWithLifecycle()
    val sessions by vm.node.sessions.collectAsStateWithLifecycle()
    val nearby by vm.node.nearby.collectAsStateWithLifecycle()
    val port by vm.node.listenPort.collectAsStateWithLifecycle()
    val logLines by vm.node.logLines.collectAsStateWithLifecycle()

    var nameDraft by rememberSaveable(name) { mutableStateOf(name) }
    var askExport by remember { mutableStateOf(false) }
    var exportPass by remember { mutableStateOf<CharArray?>(null) }
    var importUri by remember { mutableStateOf<Uri?>(null) }
    var confirmWipe by remember { mutableStateOf(false) }
    var showLog by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val pass = exportPass
        if (uri != null && pass != null) vm.exportIdentity(uri, pass)
        exportPass = null
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        importUri = uri
    }

    val version = remember {
        try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"
        } catch (e: Exception) {
            "?"
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Settings", style = MaterialTheme.typography.titleLarge)

        GlassCard {
            Text("Identity", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = nameDraft,
                onValueChange = { nameDraft = it.take(40) },
                singleLine = true,
                label = { Text("Display name") },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
            )
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostButton(
                    "Save name",
                    { vm.setDisplayName(nameDraft) },
                    enabled = nameDraft.isNotBlank() && nameDraft.trim() != name
                )
            }
            peerId?.let { id ->
                Muted("Device fingerprint", Modifier.padding(top = 12.dp))
                Text(
                    Codec.fingerprint(id),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    color = Ghost.Cyan
                )
                TextButton(onClick = { clipboard.setText(AnnotatedString(id)) }) { Text("Copy full device id") }
            }
            Muted("Your private key is generated on this device and stays in its protected storage.")
        }

        GlassCard {
            Text("Messages", style = MaterialTheme.typography.titleMedium)
            Muted("Disappearing messages apply to messages you send or receive from now on, on this device.")
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                for ((label, seconds) in DISAPPEAR_OPTIONS) {
                    FilterChip(
                        selected = disappear == seconds,
                        onClick = { vm.setDisappear(seconds) },
                        label = { Text(label) }
                    )
                }
            }
        }

        GlassCard {
            Text("Identity backup", style = MaterialTheme.typography.titleMedium)
            Muted(
                "A backup lets you move your identity to another device. It is encrypted with a passphrase you " +
                    "choose. Anyone with the file and the passphrase can act as you."
            )
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostButton("Export backup", { askExport = true }, enabled = !vm.busy)
                GhostButton("Restore backup", { importLauncher.launch(arrayOf("*/*")) }, filled = false, enabled = !vm.busy)
            }
        }

        GlassCard {
            Text("Privacy", style = MaterialTheme.typography.titleMedium)
            Muted(
                "GhostNet has no account and no server. It does not collect contacts, location or files, and it " +
                    "sends nothing to the developer. Received files and chats stay on this device until you delete them."
            )
            TextButton(onClick = { confirmWipe = true }) { Text("Delete all local data", color = Ghost.Danger) }
        }

        GlassCard {
            Text("Diagnostics", style = MaterialTheme.typography.titleMedium)
            val addresses = remember(sessions, nearby) { NetUtil.localIpv4() }
            Muted("Local addresses: ${if (addresses.isEmpty()) "none (not on a network)" else addresses.joinToString(", ")}")
            Muted("Listening port: ${if (port == 0) "not started" else port.toString()}")
            Muted("Transport: local network, TLS with mutual certificate authentication")
            Muted("Connected: ${sessions.size} · nearby: ${nearby.size}")
            TextButton(onClick = { showLog = !showLog }) { Text(if (showLog) "Hide event log" else "Show event log") }
            if (showLog) {
                if (logLines.isEmpty()) Muted("No events yet.")
                for (line in logLines.takeLast(30).reversed()) {
                    Text(line, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Ghost.Muted)
                }
            }
        }

        GlassCard {
            Text("About", style = MaterialTheme.typography.titleMedium)
            Muted("GhostNet $version (pre-release). Open source, Apache License 2.0.")
            Text("Not in this build", fontWeight = FontWeight.SemiBold, color = Ghost.Amber, modifier = Modifier.padding(top = 8.dp))
            Muted(
                "Planned: GhostWorld (global profiles, Nostr-compatible relays), Bluetooth and Wi-Fi Direct " +
                    "transports, multi-hop mesh forwarding, pause/resume for transfers, folders in GhostVault, " +
                    "distributed encrypted backup, iOS and browser receivers, database encryption."
            )
        }
        Spacer(Modifier.height(8.dp))
    }

    if (askExport) {
        PassphraseDialog(
            title = "Protect the backup",
            message = "Choose a passphrase of at least 8 characters. It cannot be recovered if you forget it.",
            confirmLabel = "Continue",
            requireStrong = true,
            onDismiss = { askExport = false }
        ) { pass ->
            exportPass = pass
            askExport = false
            exportLauncher.launch("ghostnet-identity.gnid")
        }
    }

    importUri?.let { uri ->
        PassphraseDialog(
            title = "Restore identity",
            message = "Restoring replaces this device's identity. Paired devices, chats and vault files on this " +
                "device are removed, and other devices must pair with you again.",
            confirmLabel = "Replace identity",
            requireStrong = false,
            onDismiss = { importUri = null }
        ) { pass ->
            vm.restoreIdentity(uri, pass)
            importUri = null
        }
    }

    if (confirmWipe) {
        AlertDialog(
            onDismissRequest = { confirmWipe = false },
            title = { Text("Delete all local data?") },
            text = {
                Text(
                    "This removes your identity, paired devices, chats, received files and vault files from this " +
                        "device. Export an identity backup first if you want to keep your identity."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmWipe = false
                    vm.wipeAll()
                }) { Text("Delete everything", color = Ghost.Danger) }
            },
            dismissButton = { TextButton(onClick = { confirmWipe = false }) { Text("Cancel") } }
        )
    }
}
