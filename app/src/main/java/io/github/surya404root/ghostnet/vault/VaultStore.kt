package io.github.surya404root.ghostnet.vault

import android.os.StatFs
import io.github.surya404root.ghostnet.crypto.SecretWrapper
import io.github.surya404root.ghostnet.crypto.VaultCrypto
import io.github.surya404root.ghostnet.data.VaultDao
import io.github.surya404root.ghostnet.data.VaultFileEntity
import io.github.surya404root.ghostnet.net.Names
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import java.util.UUID

/**
 * Encrypted flat file store. File bytes are encrypted with per-file keys derived from a master key
 * that is itself wrapped by the Android Keystore. Names and sizes live in the local database.
 */
class VaultStore(
    private val dir: File,
    private val wrapper: SecretWrapper,
    val dao: VaultDao
) {
    @Volatile private var cachedMaster: ByteArray? = null

    private fun master(): ByteArray =
        cachedMaster ?: synchronized(this) {
            cachedMaster ?: loadOrCreateMasterKey().also { cachedMaster = it }
        }

    init {
        dir.mkdirs()
    }

    private fun loadOrCreateMasterKey(): ByteArray {
        dir.mkdirs()
        val f = File(dir, "master.key")
        if (f.exists()) return wrapper.unwrap(f.readBytes())
        val key = ByteArray(32).also { SecureRandom().nextBytes(it) }
        f.writeBytes(wrapper.wrap(key))
        return key
    }

    fun fileFor(id: String): File = File(dir, "$id.gv")

    fun openWrite(id: String): OutputStream {
        dir.mkdirs()
        return VaultCrypto.encrypt(master(), BufferedOutputStream(FileOutputStream(fileFor(id))))
    }

    fun openRead(id: String): InputStream =
        VaultCrypto.decrypt(master(), BufferedInputStream(FileInputStream(fileFor(id))))

    fun freeBytes(): Long = StatFs(dir.apply { mkdirs() }.path).availableBytes

    suspend fun register(id: String, desiredName: String, size: Long): VaultFileEntity {
        val entity = VaultFileEntity(id, uniqueName(Names.clean(desiredName)), size, System.currentTimeMillis())
        dao.insert(entity)
        return entity
    }

    suspend fun remove(id: String) {
        fileFor(id).delete()
        dao.delete(id)
    }

    /** Encrypts [input] into the vault (used when the host adds files locally). */
    suspend fun addFromStream(name: String, input: InputStream): VaultFileEntity {
        val id = UUID.randomUUID().toString()
        var total = 0L
        try {
            openWrite(id).use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    total += n
                }
            }
            return register(id, name, total)
        } catch (e: Exception) {
            fileFor(id).delete()
            throw e
        }
    }

    fun wipe() {
        cachedMaster = null
        dir.listFiles()?.forEach { it.delete() }
    }

    private suspend fun uniqueName(base: String): String {
        if (dao.byName(base) == null) return base
        val dot = base.lastIndexOf('.')
        val stem = if (dot > 0) base.substring(0, dot) else base
        val ext = if (dot > 0) base.substring(dot) else ""
        var i = 1
        while (true) {
            val candidate = "$stem ($i)$ext"
            if (dao.byName(candidate) == null) return candidate
            i++
        }
    }
}
