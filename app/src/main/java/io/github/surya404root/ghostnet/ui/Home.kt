package io.github.surya404root.ghostnet.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.surya404root.ghostnet.data.PeerEntity
import io.github.surya404root.ghostnet.data.TransferEntity
import io.github.surya404root.ghostnet.net.NearbyDevice
import io.github.surya404root.ghostnet.net.Proto
import io.github.surya404root.ghostnet.net.SessionInfo
import io.github.surya404root.ghostnet.net.TransferProgress
import io.github.surya404root.ghostnet.net.TransferState
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun HomeScreen(vm: AppViewModel) {
    val peers by vm.peers.collectAsStateWithLifecycle()
    val sessions by vm.node.sessions.collectAsStateWithLifecycle()
    val nearbyMap by vm.node.nearby.collectAsStateWithLifecycle()
    val active by vm.node.transfers.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val name by vm.settings.displayName.collectAsStateWithLifecycle()
    val port by vm.node.listenPort.collectAsStateWithLifecycle()

    var saveTarget by remember { mutableStateOf<TransferEntity?>(null) }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val t = saveTarget
        if (uri != null && t != null) vm.saveCopy(t, uri)
        saveTarget = null
    }

    val unpaired = nearbyMap.values.filter { d -> peers.none { it.peerId == d.peerId } }
    val busyPeers = active.values.map { it.peerId }.toSet()

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GhostMark(Modifier.size(38.dp))
            Spacer(Modifier.width(12.dp))
            Column {
                Text("GHOSTNET", style = MaterialTheme.typography.titleLarge, color = Ghost.Cyan)
                Muted("Connect Beyond the Internet")
            }
        }

        GlassCard {
            Text("Network", style = MaterialTheme.typography.titleMedium)
            NetworkCanvas(peers, sessions, unpaired, busyPeers)
            Muted(
                if (port == 0) "Starting..."
                else "$name · listening on port $port · transport: local network (TLS)"
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatCard("Connected", sessions.size.toString(), Ghost.Green, Modifier.weight(1f))
            StatCard("Nearby", unpaired.size.toString(), Ghost.Violet, Modifier.weight(1f))
            StatCard("Transfers", active.size.toString(), Ghost.Cyan, Modifier.weight(1f))
        }

        SectionTitle("Connections")
        if (peers.isEmpty()) {
            GlassCard { Muted("No trusted devices yet. Open Connect to pair one.") }
        } else {
            for (p in peers) {
                val s = sessions[p.peerId]
                GlassCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatusDot(if (s != null) Ghost.Green else Ghost.Muted)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.displayName, fontWeight = FontWeight.SemiBold)
                            Muted(
                                if (s != null) "${s.transport} · ${s.quality}" + (if (s.rttMs >= 0) " · ${s.rttMs} ms" else "")
                                else "Disconnected · last seen ${timeAgo(p.lastSeen)}"
                            )
                        }
                    }
                }
            }
        }

        if (active.isNotEmpty()) {
            SectionTitle("Active transfers")
            for (p in active.values.sortedByDescending { it.startedAt }) {
                TransferRow(p) { vm.cancelTransfer(p.id) }
            }
        }

        SectionTitle("Recent transfers")
        if (history.isEmpty()) {
            GlassCard { Muted("Nothing transferred yet.") }
        } else {
            for (t in history.take(8)) {
                HistoryRow(
                    t,
                    onSave = {
                        saveTarget = t
                        saver.launch(t.name)
                    },
                    onDelete = { vm.deleteHistoryItem(t) }
                )
            }
        }

        SectionTitle("GhostWorld")
        GlassCard {
            Text("Planned", fontWeight = FontWeight.SemiBold, color = Ghost.Amber)
            Muted(
                "Global profiles and discovery through optional community relays are not part of this " +
                    "build. Everything above works without any internet access."
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun StatCard(label: String, value: String, color: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    GlassCard(modifier) {
        Text(value, color = color, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Muted(label)
    }
}

@Composable
private fun TransferRow(p: TransferProgress, onCancel: () -> Unit) {
    GlassCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    (if (p.outgoing) "Sending " else "Receiving ") + p.name,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.SemiBold
                )
                Muted("${p.peerName} · ${TransferState.label(p.state)}" + purposeSuffix(p.purpose))
            }
            TextButton(onClick = onCancel) { Text("Cancel") }
        }
        if (p.state == TransferState.RUNNING) {
            LinearProgressIndicator(
                progress = { p.fraction },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                color = Ghost.Cyan,
                trackColor = Ghost.Outline
            )
            Muted("${formatBytes(p.done)} of ${formatBytes(p.size)} · ${formatBytes(p.bytesPerSec)}/s")
        }
    }
}

private fun purposeSuffix(purpose: Int): String = when (purpose) {
    Proto.PURPOSE_VAULT_UPLOAD -> " · vault upload"
    Proto.PURPOSE_VAULT_DOWNLOAD -> " · vault download"
    else -> ""
}

@Composable
private fun HistoryRow(t: TransferEntity, onSave: () -> Unit, onDelete: () -> Unit) {
    GlassCard {
        Text(
            (if (t.outgoing) "Sent " else "Received ") + t.name,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            fontWeight = FontWeight.SemiBold
        )
        Muted("${formatBytes(t.size)} · ${TransferState.label(t.state)} · ${timeAgo(t.finishedAt)}" + purposeSuffix(t.purpose))
        if (!t.outgoing && t.state == TransferState.DONE && t.savedPath != null) {
            Row {
                TextButton(onClick = onSave) { Text("Save a copy") }
                TextButton(onClick = onDelete) { Text("Delete") }
            }
        }
    }
}

@Composable
private fun NetworkCanvas(
    peers: List<PeerEntity>,
    sessions: Map<String, SessionInfo>,
    nearby: List<NearbyDevice>,
    busy: Set<String>
) {
    val transition = rememberInfiniteTransition(label = "net")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2800, easing = LinearEasing)),
        label = "phase"
    )
    val paint = remember {
        android.graphics.Paint().apply {
            isAntiAlias = true
            textAlign = android.graphics.Paint.Align.CENTER
            color = 0xFF94A3B8.toInt()
        }
    }
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(250.dp)
    ) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val base = minOf(size.width, size.height) * 0.34f
        paint.textSize = 11.sp.toPx()
        val dash = PathEffect.dashPathEffect(floatArrayOf(14f, 12f), 0f)

        fun place(i: Int, n: Int, radius: Float, start: Double): Offset {
            val a = start + 2.0 * Math.PI * i / n
            return Offset(c.x + (radius * cos(a)).toFloat(), c.y + (radius * sin(a)).toFloat())
        }

        drawCircle(
            Ghost.Cyan.copy(alpha = 0.14f * (1f - phase)),
            radius = 26.dp.toPx() + phase * 30.dp.toPx(),
            center = c
        )

        peers.forEachIndexed { i, p ->
            val pos = place(i, peers.size, base * 0.8f, -Math.PI / 2)
            val online = sessions.containsKey(p.peerId)
            if (online) {
                drawLine(Ghost.Green.copy(alpha = 0.55f), c, pos, strokeWidth = 2.dp.toPx())
                val dot = Offset(c.x + (pos.x - c.x) * phase, c.y + (pos.y - c.y) * phase)
                drawCircle(Ghost.Cyan, 3.5.dp.toPx(), dot)
                if (p.peerId in busy) {
                    val q = (phase + 0.5f) % 1f
                    drawCircle(Ghost.Violet, 3.5.dp.toPx(), Offset(c.x + (pos.x - c.x) * q, c.y + (pos.y - c.y) * q))
                }
            } else {
                drawLine(Ghost.Outline, c, pos, strokeWidth = 1.5.dp.toPx(), pathEffect = dash)
            }
            drawCircle(
                if (online) Ghost.Green.copy(alpha = 0.22f) else Ghost.Outline.copy(alpha = 0.35f),
                16.dp.toPx(),
                pos
            )
            drawCircle(if (online) Ghost.Green else Ghost.Muted, 8.dp.toPx(), pos)
            drawContext.canvas.nativeCanvas.drawText(p.displayName.take(12), pos.x, pos.y + 30.dp.toPx(), paint)
        }

        nearby.forEachIndexed { i, d ->
            val pos = place(i, nearby.size, base * 1.18f, Math.PI / 6)
            drawCircle(Ghost.Violet.copy(alpha = 0.25f), 11.dp.toPx(), pos)
            drawCircle(Ghost.Violet, 5.dp.toPx(), pos)
            val labelY = if (pos.y > c.y) pos.y + 24.dp.toPx() else pos.y - 14.dp.toPx()
            drawContext.canvas.nativeCanvas.drawText(d.name.take(12), pos.x, labelY, paint)
        }

        drawCircle(Ghost.Cyan.copy(alpha = 0.25f), 22.dp.toPx(), c)
        drawCircle(Ghost.Cyan, 11.dp.toPx(), c)
        drawContext.canvas.nativeCanvas.drawText("You", c.x, c.y + 38.dp.toPx(), paint)
        if (peers.isEmpty() && nearby.isEmpty()) {
            drawContext.canvas.nativeCanvas.drawText(
                "Pair a device to see it here",
                c.x,
                c.y - 38.dp.toPx(),
                paint
            )
        }
    }
}
