package io.github.surya404root.ghostnet.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.surya404root.ghostnet.data.MessageEntity
import io.github.surya404root.ghostnet.data.MsgStatus

@Composable
fun EmptyState(title: String, body: String) {
    Column(
        Modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(body, color = Ghost.Muted, textAlign = TextAlign.Center)
    }
}

@Composable
fun ChatsScreen(vm: AppViewModel, onOpen: (String) -> Unit) {
    val peers by vm.peers.collectAsStateWithLifecycle()
    val last by vm.lastMessages.collectAsStateWithLifecycle()
    val sessions by vm.node.sessions.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text("Chats", style = MaterialTheme.typography.titleLarge)
        Muted("End-to-end encrypted, device to device.")
        if (peers.isEmpty()) {
            EmptyState("No chats yet", "Pair a device in Connect to start an encrypted conversation.")
        } else {
            LazyColumn(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(peers, key = { it.peerId }) { p ->
                    val preview = last.firstOrNull { it.peerId == p.peerId }
                    GlassCard(Modifier.clickable { onOpen(p.peerId) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StatusDot(if (sessions.containsKey(p.peerId)) Ghost.Green else Ghost.Muted)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(p.displayName, fontWeight = FontWeight.SemiBold)
                                Muted(
                                    preview?.let { (if (it.outgoing) "You: " else "") + it.text } ?: "No messages yet",
                                    Modifier
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ChatScreen(vm: AppViewModel, peerId: String, onBack: () -> Unit) {
    val peers by vm.peers.collectAsStateWithLifecycle()
    val sessions by vm.node.sessions.collectAsStateWithLifecycle()
    val messages by remember(peerId) { vm.messages(peerId) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val peer = peers.firstOrNull { it.peerId == peerId }
    val online = sessions.containsKey(peerId)
    var text by rememberSaveable(peerId) { mutableStateOf("") }
    val listState = rememberLazyListState()
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.sendFile(peerId, uri)
    }

    LaunchedEffect(peer == null) {
        if (peer == null && peers.isNotEmpty()) onBack()
    }
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
            Column(Modifier.weight(1f)) {
                Text(peer?.displayName ?: "Chat", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(if (online) Ghost.Green else Ghost.Muted, 8.dp)
                    Spacer(Modifier.width(6.dp))
                    Muted(if (online) "Connected · local network (TLS)" else "Disconnected")
                }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(messages, key = { it.id }) { MessageBubble(it) }
        }

        if (!online) {
            Text(
                "Offline. Messages are queued on this device and sent when it reconnects on the same network.",
                color = Ghost.Amber,
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )
        }

        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { filePicker.launch(arrayOf("*/*")) }, enabled = online) {
                Icon(Icons.Filled.Add, contentDescription = "Send a file", tint = if (online) Ghost.Cyan else Ghost.Muted)
            }
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(2000) },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Message") },
                maxLines = 4
            )
            IconButton(
                onClick = {
                    vm.sendMessage(peerId, text)
                    text = ""
                },
                enabled = text.isNotBlank()
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Send,
                    contentDescription = "Send message",
                    tint = if (text.isNotBlank()) Ghost.Cyan else Ghost.Muted
                )
            }
        }
    }
}

@Composable
private fun MessageBubble(m: MessageEntity) {
    Box(Modifier.fillMaxWidth(), contentAlignment = if (m.outgoing) Alignment.CenterEnd else Alignment.CenterStart) {
        Column(
            Modifier
                .widthIn(max = 300.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(if (m.outgoing) Ghost.Cyan.copy(alpha = 0.16f) else Ghost.SurfaceHi)
                .padding(horizontal = 14.dp, vertical = 9.dp)
        ) {
            Text(m.text)
            val status = if (!m.outgoing) null else when (m.status) {
                MsgStatus.PENDING -> "Queued · sends when connected"
                MsgStatus.SENT -> "Sent"
                else -> "Delivered"
            }
            val meta = listOfNotNull(status, if (m.expiresAt > 0) "disappearing" else null).joinToString(" · ")
            if (meta.isNotEmpty()) Text(meta, color = Ghost.Muted, fontSize = 11.sp)
        }
    }
}
