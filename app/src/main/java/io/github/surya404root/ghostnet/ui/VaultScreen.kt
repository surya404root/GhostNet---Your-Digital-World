package io.github.surya404root.ghostnet.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.StatFs
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.surya404root.ghostnet.data.VaultFileEntity

@Composable
fun VaultScreen(vm: AppViewModel) {
    var mode by rememberSaveable { mutableStateOf(0) }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text("GhostVault", style = MaterialTheme.typography.titleLarge)
        Muted("Personal storage on a device you own. Files are encrypted on the host.")
        Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = mode == 0, onClick = { mode = 0 }, label = { Text("My vault (host)") })
            FilterChip(selected = mode == 1, onClick = { mode = 1 }, label = { Text("Remote vault") })
        }
        if (mode == 0) HostPane(vm) else RemotePane(vm)
    }
}

@Composable
private fun HostPane(vm: AppViewModel) {
    val context = LocalContext.current
    val host by vm.settings.vaultHost.collectAsStateWithLifecycle()
    val files by vm.vaultFiles.collectAsStateWithLifecycle()
    val used by vm.vaultUsed.collectAsStateWithLifecycle()
    val peers by vm.peers.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var exportTarget by remember { mutableStateOf<VaultFileEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<VaultFileEntity?>(null) }
    val free = remember(used, files.size) { StatFs(context.filesDir.path).availableBytes }

    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        vm.setVaultHost(true)
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val f = exportTarget
        if (uri != null && f != null) vm.vaultExportLocal(f, uri)
        exportTarget = null
    }
    val adder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.vaultAddLocal(uri, displayNameOf(context, uri))
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        GlassCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Host mode", fontWeight = FontWeight.SemiBold)
                    Muted(
                        if (host) "On. Authorized devices on your network can reach this vault."
                        else "Off. Nobody can reach this vault."
                    )
                }
                Switch(
                    checked = host,
                    onCheckedChange = { enabled ->
                        if (!enabled) {
                            vm.setVaultHost(false)
                        } else if (Build.VERSION.SDK_INT >= 33 &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                            PackageManager.PERMISSION_GRANTED
                        ) {
                            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            vm.setVaultHost(true)
                        }
                    }
                )
            }
            Muted(
                "Android may stop background work to save battery. Host mode shows a notification while " +
                    "it runs and turns itself off after a few hours."
            )
        }

        GlassCard {
            Text("Storage", fontWeight = FontWeight.SemiBold)
            val total = used + free
            LinearProgressIndicator(
                progress = { if (total <= 0) 0f else (used.toDouble() / total.toDouble()).toFloat().coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                color = Ghost.Violet,
                trackColor = Ghost.Outline
            )
            Muted("Vault: ${formatBytes(used)} · device free: ${formatBytes(free)} · ${files.size} files")
        }

        GlassCard {
            Text("Authorized devices", fontWeight = FontWeight.SemiBold)
            Muted("Only devices you switch on here may list, upload, download or delete files. New devices start with no access.")
            if (peers.isEmpty()) Muted("Pair a device first (Connect tab).")
            for (p in peers) {
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(p.displayName, Modifier.weight(1f))
                    Switch(checked = p.vaultAccess, onCheckedChange = { vm.setPeerVaultAccess(p.peerId, it) })
                }
            }
        }

        SectionTitle("Files")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                label = { Text("Search") },
                modifier = Modifier.weight(1f)
            )
            GhostButton(if (vm.busy) "Adding..." else "Add file", { adder.launch(arrayOf("*/*")) }, enabled = !vm.busy)
        }
        val shown = files.filter { it.name.contains(query, ignoreCase = true) }
        if (shown.isEmpty()) GlassCard { Muted(if (files.isEmpty()) "The vault is empty." else "No matches.") }
        for (f in shown) {
            GlassCard {
                Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                Muted(formatBytes(f.size))
                Row {
                    TextButton(onClick = {
                        exportTarget = f
                        exporter.launch(f.name)
                    }) { Text("Save decrypted copy") }
                    TextButton(onClick = { deleteTarget = f }) { Text("Delete", color = Ghost.Danger) }
                }
            }
        }
    }

    deleteTarget?.let { f ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete ${f.name}?") },
            text = { Text("The encrypted file is removed from this device. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.vaultDeleteLocal(f)
                    deleteTarget = null
                }) { Text("Delete", color = Ghost.Danger) }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun RemotePane(vm: AppViewModel) {
    val peers by vm.peers.collectAsStateWithLifecycle()
    val sessions by vm.node.sessions.collectAsStateWithLifecycle()
    val connected = peers.filter { sessions.containsKey(it.peerId) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    val current = connected.firstOrNull { it.peerId == selected }
    val listing = vm.remoteListing

    val uploader = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val id = current?.peerId
        if (uri != null && id != null) {
            vm.remoteUpload(id, uri)
            vm.node.notice("Upload started. Follow it on the Home tab, then refresh.")
        }
    }

    LaunchedEffect(current?.peerId) {
        vm.remoteClear()
        current?.let { vm.remoteRefresh(it.peerId) }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (connected.isEmpty()) {
            GlassCard {
                Text("No connected devices", fontWeight = FontWeight.SemiBold)
                Muted(
                    "A remote vault is only available while its host device is connected and has " +
                        "authorized this device. Offline hosts cannot provide storage."
                )
            }
            return@Column
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (p in connected) {
                FilterChip(
                    selected = current?.peerId == p.peerId,
                    onClick = { selected = p.peerId },
                    label = { Text(p.displayName) }
                )
            }
        }
        if (current == null) {
            Muted("Choose a connected device above.")
            return@Column
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GhostButton("Refresh", { vm.remoteRefresh(current.peerId) }, filled = false, enabled = !vm.remoteBusy)
            GhostButton("Upload file", { uploader.launch(arrayOf("*/*")) }, enabled = !vm.remoteBusy)
        }
        if (vm.remoteBusy) Muted("Loading...")
        vm.remoteError?.let {
            GlassCard {
                Text(it, color = Ghost.Amber)
                Muted("The host owner must turn on Host mode and authorize this device in GhostVault.")
            }
        }
        if (listing != null) {
            GlassCard {
                Muted("Host vault: ${formatBytes(listing.usedBytes)} used · host device free: ${formatBytes(listing.freeBytes)}")
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                label = { Text("Search") },
                modifier = Modifier.fillMaxWidth()
            )
            val shown = listing.entries.filter { it.name.contains(query, ignoreCase = true) }
            if (shown.isEmpty()) GlassCard { Muted(if (listing.entries.isEmpty()) "The vault is empty." else "No matches.") }
            for (e in shown) {
                GlassCard {
                    Text(e.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                    Muted(formatBytes(e.size))
                    Row {
                        TextButton(onClick = {
                            vm.remoteDownload(current.peerId, e.name)
                            vm.node.notice("Download started. It appears under Recent transfers on Home.")
                        }) { Text("Download") }
                        TextButton(onClick = { vm.remoteDelete(current.peerId, e.name) }) {
                            Text("Delete", color = Ghost.Danger)
                        }
                    }
                }
            }
        }
    }
}
