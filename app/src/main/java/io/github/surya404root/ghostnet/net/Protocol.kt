package io.github.surya404root.ghostnet.net

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.util.UUID

/** GhostNet link protocol v1 (see PROTOCOL.md). Frames travel inside a mutually authenticated TLS session. */
object Proto {
    const val VERSION = 1
    const val MAX_FRAME = 128 * 1024
    const val CHUNK = 64 * 1024
    const val MAX_TEXT_BYTES = 8 * 1024
    const val MAX_TTL_SEC = 30 * 24 * 3600
    const val MAX_CONCURRENT_TRANSFERS = 8

    const val HELLO = 0x01
    const val PAIR_REQUEST = 0x02
    const val PAIR_ACCEPT = 0x03
    const val PAIR_REJECT = 0x04
    const val PING = 0x05
    const val PONG = 0x06

    const val MESSAGE = 0x10
    const val MESSAGE_ACK = 0x11

    const val FILE_OFFER = 0x20
    const val FILE_ACCEPT = 0x21
    const val FILE_REJECT = 0x22
    const val FILE_CHUNK = 0x23
    const val FILE_END = 0x24
    const val FILE_RESULT = 0x25
    const val FILE_CANCEL = 0x26

    const val VAULT_LIST = 0x40
    const val VAULT_LIST_RESP = 0x41
    const val VAULT_GET = 0x42
    const val VAULT_DELETE = 0x43
    const val VAULT_OK = 0x44
    const val VAULT_ERROR = 0x4F

    const val PURPOSE_SHARE = 0
    const val PURPOSE_VAULT_UPLOAD = 1
    const val PURPOSE_VAULT_DOWNLOAD = 2
}

class Frame(val type: Int, val payload: ByteArray)

/** Length-prefixed frame reader/writer: type(1) | length(4) | payload. Writes are serialized. */
class FrameIO(input: InputStream, output: OutputStream) {
    private val din = DataInputStream(BufferedInputStream(input, 32 * 1024))
    private val dout = DataOutputStream(BufferedOutputStream(output, 32 * 1024))

    fun read(): Frame {
        val type = din.readUnsignedByte()
        val len = din.readInt()
        if (len < 0 || len > Proto.MAX_FRAME) throw IOException("frame length $len out of range")
        val payload = ByteArray(len)
        din.readFully(payload)
        return Frame(type, payload)
    }

    @Synchronized
    fun write(type: Int, payload: ByteArray = ByteArray(0)) {
        if (payload.size > Proto.MAX_FRAME) throw IOException("frame too large")
        dout.writeByte(type)
        dout.writeInt(payload.size)
        dout.write(payload)
        dout.flush()
    }
}

class PayloadWriter {
    private val bo = ByteArrayOutputStream()
    private val d = DataOutputStream(bo)

    fun byte(v: Int) = apply { d.writeByte(v) }
    fun int(v: Int) = apply { d.writeInt(v) }
    fun long(v: Long) = apply { d.writeLong(v) }
    fun raw(b: ByteArray) = apply { d.write(b) }
    fun uuid(u: UUID) = apply { d.writeLong(u.mostSignificantBits); d.writeLong(u.leastSignificantBits) }
    fun str(s: String) = apply {
        val b = s.toByteArray(Charsets.UTF_8)
        require(b.size <= 0xFFFF) { "string too long" }
        d.writeShort(b.size)
        d.write(b)
    }

    fun size(): Int = bo.size()
    fun build(): ByteArray = bo.toByteArray()
}

class PayloadReader(bytes: ByteArray) {
    private val d = DataInputStream(ByteArrayInputStream(bytes))

    fun byte(): Int = d.readUnsignedByte()
    fun int(): Int = d.readInt()
    fun long(): Long = d.readLong()
    fun raw(n: Int): ByteArray {
        if (n < 0 || n > d.available()) throw IOException("field exceeds payload")
        return ByteArray(n).also { d.readFully(it) }
    }
    fun uuid(): UUID {
        val bb = ByteBuffer.wrap(raw(16))
        return UUID(bb.long, bb.long)
    }
    fun str(): String {
        val n = d.readUnsignedShort()
        return String(raw(n), Charsets.UTF_8)
    }
}

/** Sliding-window rate limiter. */
class RateLimiter(
    private val maxEvents: Int,
    private val windowMs: Long,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private val times = ArrayDeque<Long>()

    @Synchronized
    fun tryAcquire(): Boolean {
        val now = clock()
        while (times.isNotEmpty() && now - times.first() > windowMs) times.removeFirst()
        if (times.size >= maxEvents) return false
        times.addLast(now)
        return true
    }
}

object Names {
    private const val MAX_FILE = 120

    /** Makes a received file name safe to use as a single path component. */
    fun clean(raw: String): String {
        val sb = StringBuilder()
        for (ch in raw) {
            val bad = ch == '/' || ch == '\\' || ch == ':' || ch == '*' || ch == '?' ||
                ch == '"' || ch == '<' || ch == '>' || ch == '|' || ch.isISOControl()
            sb.append(if (bad) '_' else ch)
        }
        var s = sb.toString().trim().trimStart('.')
        if (s.length > MAX_FILE) s = s.take(MAX_FILE)
        return if (s.isEmpty()) "file" else s
    }

    /** Display names come from the other device; strip control characters and cap the length. */
    fun display(raw: String): String {
        val s = raw.filter { !it.isISOControl() }.trim().take(48)
        return if (s.isEmpty()) "Unknown device" else s
    }
}

fun uuidToBytes(u: UUID): ByteArray =
    ByteBuffer.allocate(16).putLong(u.mostSignificantBits).putLong(u.leastSignificantBits).array()

fun bytesToUuid(b: ByteArray, off: Int): UUID {
    val bb = ByteBuffer.wrap(b, off, 16)
    return UUID(bb.long, bb.long)
}
