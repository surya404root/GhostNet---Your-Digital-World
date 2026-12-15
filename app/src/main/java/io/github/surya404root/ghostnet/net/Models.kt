package io.github.surya404root.ghostnet.net

data class NearbyDevice(val peerId: String, val name: String, val host: String, val port: Int)

data class SessionInfo(
    val peerId: String,
    val name: String,
    val remoteHost: String,
    val since: Long,
    val rttMs: Long
) {
    val transport: String get() = "Local network (TLS)"
    val quality: String
        get() = when {
            rttMs < 0 -> "Measuring"
            rttMs < 40 -> "Excellent"
            rttMs < 120 -> "Good"
            else -> "Fair"
        }
}

data class PairRequest(val id: String, val peerId: String, val name: String, val remote: String)

data class IncomingOffer(
    val transferId: String,
    val peerId: String,
    val peerName: String,
    val name: String,
    val size: Long
)

object TransferState {
    const val WAITING = 0
    const val RUNNING = 1
    const val DONE = 2
    const val FAILED = 3
    const val CANCELLED = 4
    const val REJECTED = 5

    fun label(state: Int): String = when (state) {
        WAITING -> "Waiting for approval"
        RUNNING -> "Transferring"
        DONE -> "Completed"
        FAILED -> "Failed"
        CANCELLED -> "Cancelled"
        REJECTED -> "Declined"
        else -> "Unknown"
    }
}

data class TransferProgress(
    val id: String,
    val peerId: String,
    val peerName: String,
    val name: String,
    val size: Long,
    val done: Long,
    val outgoing: Boolean,
    val purpose: Int,
    val state: Int,
    val bytesPerSec: Long,
    val startedAt: Long
) {
    val fraction: Float
        get() = if (size <= 0L) 0f else (done.toDouble() / size.toDouble()).toFloat().coerceIn(0f, 1f)
}

data class VaultEntry(val name: String, val size: Long, val modified: Long)

data class VaultListing(
    val peerId: String,
    val entries: List<VaultEntry>,
    val usedBytes: Long,
    val freeBytes: Long
)

/** Rolling throughput meter (bytes per second, updated about once a second). */
class Meter {
    private var lastTime = System.currentTimeMillis()
    private var lastBytes = 0L
    var rate = 0L
        private set

    fun update(total: Long) {
        val now = System.currentTimeMillis()
        val dt = now - lastTime
        if (dt >= 1000) {
            rate = (total - lastBytes) * 1000 / dt
            lastTime = now
            lastBytes = total
        }
    }
}
