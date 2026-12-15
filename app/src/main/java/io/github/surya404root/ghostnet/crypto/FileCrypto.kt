package io.github.surya404root.ghostnet.crypto

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** HKDF-SHA256 (RFC 5869). */
object Hkdf {
    fun sha256(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
        require(length in 1..(255 * 32))
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(if (salt.isEmpty()) ByteArray(32) else salt, "HmacSHA256"))
        val prk = mac.doFinal(ikm)
        mac.init(SecretKeySpec(prk, "HmacSHA256"))
        val out = ByteArray(length)
        var previous = ByteArray(0)
        var pos = 0
        var counter = 1
        while (pos < length) {
            mac.update(previous)
            mac.update(info)
            mac.update(counter.toByte())
            previous = mac.doFinal()
            val n = minOf(previous.size, length - pos)
            System.arraycopy(previous, 0, out, pos, n)
            pos += n
            counter++
        }
        return out
    }
}

/**
 * Streaming at-rest encryption for GhostVault files.
 *
 * File layout: "GV01" | salt(16) | repeated [ length(4) | AES-GCM ciphertext+tag ].
 * A per-file key is derived from the vault master key and the salt with HKDF. Each chunk uses a
 * counter nonce and authenticates (counter, isLast) as associated data, so reordering,
 * truncation and tampering are detected.
 */
object VaultCrypto {
    const val CHUNK = 64 * 1024
    private const val TAG = 16
    private val MAGIC = byteArrayOf('G'.code.toByte(), 'V'.code.toByte(), '0'.code.toByte(), '1'.code.toByte())
    private val INFO = "ghostvault-file-v1".toByteArray(Charsets.US_ASCII)

    fun encrypt(master: ByteArray, sink: OutputStream): OutputStream {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        sink.write(MAGIC)
        sink.write(salt)
        return EncryptingStream(fileKey(master, salt), sink)
    }

    fun decrypt(master: ByteArray, source: InputStream): InputStream {
        val magic = ByteArray(4)
        readFully(source, magic)
        if (!magic.contentEquals(MAGIC)) throw IOException("not a GhostVault file")
        val salt = ByteArray(16)
        readFully(source, salt)
        return DecryptingStream(fileKey(master, salt), source)
    }

    private fun fileKey(master: ByteArray, salt: ByteArray) =
        SecretKeySpec(Hkdf.sha256(master, salt, INFO, 32), "AES")

    private fun nonce(counter: Long): ByteArray =
        ByteBuffer.allocate(12).putInt(0).putLong(counter).array()

    private fun aad(counter: Long, last: Boolean): ByteArray =
        ByteBuffer.allocate(9).putLong(counter).put((if (last) 1 else 0).toByte()).array()

    private fun readFully(input: InputStream, buf: ByteArray) {
        var off = 0
        while (off < buf.size) {
            val n = input.read(buf, off, buf.size - off)
            if (n < 0) throw IOException("unexpected end of file")
            off += n
        }
    }

    private class EncryptingStream(private val key: SecretKeySpec, private val sink: OutputStream) : OutputStream() {
        private val buf = ByteArray(CHUNK)
        private var filled = 0
        private var counter = 0L
        private var closed = false

        override fun write(b: Int) {
            write(byteArrayOf(b.toByte()), 0, 1)
        }

        override fun write(b: ByteArray, off: Int, n: Int) {
            check(!closed) { "stream closed" }
            var pos = off
            var remaining = n
            while (remaining > 0) {
                // A full buffer is only flushed once more data arrives, so the final chunk can be flagged.
                if (filled == CHUNK) flushChunk(false)
                val take = minOf(remaining, CHUNK - filled)
                System.arraycopy(b, pos, buf, filled, take)
                filled += take
                pos += take
                remaining -= take
            }
        }

        private fun flushChunk(last: Boolean) {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, nonce(counter)))
            cipher.updateAAD(aad(counter, last))
            val ct = cipher.doFinal(buf, 0, filled)
            sink.write(ByteBuffer.allocate(4).putInt(ct.size).array())
            sink.write(ct)
            counter++
            filled = 0
        }

        override fun close() {
            if (closed) return
            closed = true
            try {
                flushChunk(true)
                sink.flush()
            } finally {
                sink.close()
            }
        }
    }

    private class DecryptingStream(private val key: SecretKeySpec, private val src: InputStream) : InputStream() {
        private var counter = 0L
        private var current = ByteArray(0)
        private var pos = 0
        private var nextLen: Int = readLength()
        private var finished = false

        override fun read(): Int {
            val one = ByteArray(1)
            val n = read(one, 0, 1)
            return if (n < 0) -1 else one[0].toInt() and 0xFF
        }

        override fun read(b: ByteArray, off: Int, n: Int): Int {
            if (n == 0) return 0
            while (pos >= current.size) {
                if (finished) return -1
                loadChunk()
            }
            val take = minOf(n, current.size - pos)
            System.arraycopy(current, pos, b, off, take)
            pos += take
            return take
        }

        private fun readLength(): Int {
            val head = ByteArray(4)
            val first = src.read(head, 0, 4)
            if (first < 0) return -1
            var got = first
            while (got < 4) {
                val n = src.read(head, got, 4 - got)
                if (n < 0) throw IOException("truncated vault file")
                got += n
            }
            val len = ByteBuffer.wrap(head).int
            if (len < TAG || len > CHUNK + TAG) throw IOException("corrupt vault file")
            return len
        }

        private fun loadChunk() {
            if (nextLen < 0) throw IOException("truncated vault file")
            val ct = ByteArray(nextLen)
            readFully(src, ct)
            val following = readLength()
            val last = following < 0
            try {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, nonce(counter)))
                cipher.updateAAD(aad(counter, last))
                current = cipher.doFinal(ct)
            } catch (e: GeneralSecurityException) {
                throw IOException("vault file failed authentication", e)
            }
            pos = 0
            counter++
            nextLen = following
            if (last) finished = true
        }

        override fun close() {
            src.close()
        }
    }
}
