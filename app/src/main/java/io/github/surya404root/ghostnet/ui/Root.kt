package io.github.surya404root.ghostnet.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.surya404root.ghostnet.crypto.Codec

private enum class MainTab(val label: String, val icon: ImageVector) {
    Home("Home", Icons.Filled.Home),
    Chats("Chats", Icons.Filled.Email),
    Connect("Connect", Icons.Filled.Share),
    Vault("Vault", Icons.Filled.Lock),
    Settings("Settings", Icons.Filled.Settings)
}

@Composable
fun GhostNetRoot(vm: AppViewModel) {
    val hasIdentity by vm.hasIdentity.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        vm.node.notices.collect { snackbar.showSnackbar(it) }
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Ghost.Bg, Color(0xFF0B1020))))
    ) {
        when (hasIdentity) {
            null -> SplashScreen()
            false -> OnboardingScreen(vm)
            true -> MainScaffold(vm)
        }
        SnackbarHost(
            snackbar,
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (hasIdentity == true) 84.dp else 12.dp)
        )
        GlobalDialogs(vm)
    }
}

@Composable
private fun MainScaffold(vm: AppViewModel) {
    var tab by rememberSaveable { mutableStateOf(MainTab.Home) }
    var chatPeer by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(vm.pendingInvite) {
        if (vm.pendingInvite != null) {
            chatPeer = null
            tab = MainTab.Connect
        }
    }
    BackHandler(enabled = chatPeer != null) { chatPeer = null }

    val open = chatPeer
    if (open != null) {
        ChatScreen(vm, open) { chatPeer = null }
    } else {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).statusBarsPadding()) {
                when (tab) {
                    MainTab.Home -> HomeScreen(vm)
                    MainTab.Chats -> ChatsScreen(vm) { chatPeer = it }
                    MainTab.Connect -> ConnectScreen(vm) { chatPeer = it }
                    MainTab.Vault -> VaultScreen(vm)
                    MainTab.Settings -> SettingsScreen(vm)
                }
            }
            NavigationBar(containerColor = Ghost.Surface) {
                for (t in MainTab.values()) {
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = { tab = t },
                        icon = { Icon(t.icon, contentDescription = t.label) },
                        label = { Text(t.label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Ghost.Bg,
                            selectedTextColor = Ghost.Cyan,
                            indicatorColor = Ghost.Cyan,
                            unselectedIconColor = Ghost.Muted,
                            unselectedTextColor = Ghost.Muted
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun GlobalDialogs(vm: AppViewModel) {
    val pairs by vm.node.pairRequests.collectAsStateWithLifecycle()
    val offers by vm.node.offers.collectAsStateWithLifecycle()

    pairs.firstOrNull()?.let { r ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Pairing request") },
            text = {
                Text(
                    "${r.name} (${r.remote}) wants to pair with this device.\n\n" +
                        "Device fingerprint:\n${Codec.fingerprint(r.peerId)}\n\n" +
                        "Only accept if you just showed your invitation to this person."
                )
            },
            confirmButton = { TextButton(onClick = { vm.resolvePair(r.id, true) }) { Text("Accept") } },
            dismissButton = { TextButton(onClick = { vm.resolvePair(r.id, false) }) { Text("Decline") } }
        )
    }
    if (pairs.isEmpty()) {
        offers.firstOrNull()?.let { o ->
            AlertDialog(
                onDismissRequest = {},
                title = { Text("Incoming file") },
                text = {
                    Text(
                        "${o.peerName} wants to send you \"${o.name}\" (${formatBytes(o.size)}).\n\n" +
                            "Accepted files are kept in GhostNet's private storage. You can save a copy afterwards."
                    )
                },
                confirmButton = { TextButton(onClick = { vm.resolveOffer(o.transferId, true) }) { Text("Accept") } },
                dismissButton = { TextButton(onClick = { vm.resolveOffer(o.transferId, false) }) { Text("Decline") } }
            )
        }
    }
}

@Composable
fun GhostMark(modifier: Modifier = Modifier, color: Color = Ghost.Cyan) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val body = Path().apply {
            moveTo(w * 0.10f, h * 0.95f)
            lineTo(w * 0.10f, h * 0.45f)
            cubicTo(w * 0.10f, h * 0.10f, w * 0.90f, h * 0.10f, w * 0.90f, h * 0.45f)
            lineTo(w * 0.90f, h * 0.95f)
            lineTo(w * 0.75f, h * 0.82f)
            lineTo(w * 0.62f, h * 0.95f)
            lineTo(w * 0.50f, h * 0.82f)
            lineTo(w * 0.38f, h * 0.95f)
            lineTo(w * 0.25f, h * 0.82f)
            close()
        }
        drawPath(body, color)
        drawCircle(Ghost.Bg, w * 0.065f, Offset(w * 0.37f, h * 0.45f))
        drawCircle(Ghost.Bg, w * 0.065f, Offset(w * 0.63f, h * 0.45f))
    }
}

@Composable
private fun SplashScreen() {
    val transition = rememberInfiniteTransition(label = "splash")
    val glow by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse),
        label = "glow"
    )
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            GhostMark(Modifier.size(96.dp).alpha(glow))
            Spacer(Modifier.height(16.dp))
            Text("GHOSTNET", color = Ghost.Cyan, style = androidx.compose.material3.MaterialTheme.typography.headlineMedium)
        }
    }
}

@Composable
fun PassphraseDialog(
    title: String,
    message: String,
    confirmLabel: String,
    requireStrong: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (CharArray) -> Unit
) {
    var pass by remember { mutableStateOf("") }
    val minLength = if (requireStrong) 8 else 1
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(message)
                OutlinedTextField(
                    value = pass,
                    onValueChange = { pass = it },
                    singleLine = true,
                    label = { Text("Passphrase") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                )
            }
        },
        confirmButton = {
            TextButton(enabled = pass.length >= minLength, onClick = { onConfirm(pass.toCharArray()) }) {
                Text(confirmLabel)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
