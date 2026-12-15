package io.github.surya404root.ghostnet

import android.app.Application
import android.util.Log
import io.github.surya404root.ghostnet.crypto.IdentityCrypto
import io.github.surya404root.ghostnet.crypto.IdentityStore
import io.github.surya404root.ghostnet.crypto.KeystoreSecretWrapper
import io.github.surya404root.ghostnet.crypto.LocalIdentity
import io.github.surya404root.ghostnet.crypto.SecretWrapper
import io.github.surya404root.ghostnet.data.AppSettings
import io.github.surya404root.ghostnet.data.GhostDatabase
import io.github.surya404root.ghostnet.net.GhostNode
import io.github.surya404root.ghostnet.vault.VaultStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class GhostNetApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

/** Hand-written dependency container; the whole graph lives for the lifetime of the process. */
class AppContainer(private val app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val settings = AppSettings(app)
    val db: GhostDatabase = GhostDatabase.create(app)
    private val wrapper: SecretWrapper = KeystoreSecretWrapper()
    val vault = VaultStore(File(app.filesDir, "vault"), wrapper, db.vaultDao())
    private val identityStore = IdentityStore(File(app.filesDir, "identity.bin"), wrapper)
    val node = GhostNode(app, db, vault, settings, scope)

    private val _hasIdentity = MutableStateFlow<Boolean?>(null)

    /** null while loading, then true/false. */
    val hasIdentity: StateFlow<Boolean?> = _hasIdentity.asStateFlow()

    @Volatile private var currentIdentity: LocalIdentity? = null

    init {
        scope.launch(Dispatchers.IO) { loadIdentity() }
    }

    private fun loadIdentity() {
        if (identityStore.exists()) {
            try {
                val id = identityStore.load()
                currentIdentity = id
                node.start(id)
                _hasIdentity.value = true
                return
            } catch (e: Exception) {
                Log.e(TAG, "Could not load identity", e)
            }
        }
        _hasIdentity.value = false
    }

    suspend fun createIdentity(displayName: String) = withContext(Dispatchers.IO) {
        settings.setDisplayName(displayName)
        install(IdentityCrypto.generate())
    }

    fun exportBackup(passphrase: CharArray): ByteArray {
        val id = currentIdentity ?: throw IllegalStateException("No identity")
        return IdentityCrypto.exportBackup(id, passphrase)
    }

    /** Replaces the identity with one from a backup. Paired devices and chats belong to the old identity and are removed. */
    suspend fun restoreIdentity(backup: ByteArray, passphrase: CharArray) = withContext(Dispatchers.IO) {
        val restored = IdentityCrypto.importBackup(backup, passphrase)
        val name = settings.displayName.value
        wipeInternal()
        if (name.isNotBlank()) settings.setDisplayName(name) else settings.setDisplayName("My device")
        install(restored)
    }

    suspend fun wipeAll() = withContext(Dispatchers.IO) {
        wipeInternal()
        _hasIdentity.value = false
    }

    private fun install(identity: LocalIdentity) {
        identityStore.save(identity)
        currentIdentity = identity
        node.start(identity)
        _hasIdentity.value = true
    }

    private fun wipeInternal() {
        node.stop()
        db.clearAllTables()
        vault.wipe()
        File(app.filesDir, "received").deleteRecursively()
        identityStore.delete()
        settings.clear()
        currentIdentity = null
    }

    private companion object {
        const val TAG = "GhostNet"
    }
}
