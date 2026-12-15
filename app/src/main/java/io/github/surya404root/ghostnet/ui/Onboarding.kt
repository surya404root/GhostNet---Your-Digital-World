package io.github.surya404root.ghostnet.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
fun OnboardingScreen(vm: AppViewModel) {
    var name by rememberSaveable { mutableStateOf("") }
    var restoreUri by remember { mutableStateOf<Uri?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        restoreUri = uri
    }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        GhostMark(Modifier.size(88.dp))
        Text("GHOSTNET", style = MaterialTheme.typography.headlineMedium, color = Ghost.Cyan)
        Text(
            "Connect Beyond the Internet.",
            color = Ghost.Muted,
            textAlign = TextAlign.Center
        )

        GlassCard {
            Text("Private by design", style = MaterialTheme.typography.titleMedium)
            Muted(
                "Your identity is created on this device and never uploaded. There is no account, " +
                    "no server and no tracking. Messages and files travel directly between devices " +
                    "over encrypted, mutually authenticated connections."
            )
        }

        GlassCard {
            Text("Create your identity", style = MaterialTheme.typography.titleMedium)
            Muted("Pick a name other devices will see when you pair. You can change it later.")
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(40) },
                singleLine = true,
                label = { Text("Display name") },
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
            )
            GhostButton(
                text = if (vm.busy) "Creating..." else "Create identity",
                onClick = { vm.createIdentity(name) },
                enabled = name.isNotBlank() && !vm.busy,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
            )
            TextButton(
                onClick = { picker.launch(arrayOf("*/*")) },
                enabled = !vm.busy,
                modifier = Modifier.fillMaxWidth()
            ) { Text("I have an identity backup") }
        }

        GlassCard {
            Text("What GhostNet asks for", style = MaterialTheme.typography.titleMedium)
            Muted("Camera: only while you scan an invitation QR code.")
            Muted("Local network: to find and talk to devices on the same Wi-Fi or hotspot.")
            Muted("Notifications: only to show the notice while GhostVault host mode is on.")
            Muted("GhostNet never reads your contacts, location or files unless you pick a file to share.")
        }
    }

    restoreUri?.let { uri ->
        PassphraseDialog(
            title = "Backup passphrase",
            message = "Enter the passphrase you chose when you created the backup.",
            confirmLabel = "Restore",
            requireStrong = false,
            onDismiss = { restoreUri = null }
        ) { pass ->
            vm.restoreIdentity(uri, pass)
            restoreUri = null
        }
    }
}
