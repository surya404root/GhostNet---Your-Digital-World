package io.github.surya404root.ghostnet.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.surya404root.ghostnet.GhostNetApp
import io.github.surya404root.ghostnet.HostService
import io.github.surya404root.ghostnet.data.MessageEntity
import io.github.surya404root.ghostnet.data.TransferEntity
import io.github.surya404root.ghostnet.data.VaultFileEntity
import io.github.surya404root.ghostnet.net.Invite
import io.github.surya404root.ghostnet.net.VaultListing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

class AppViewModel(private val app: Application) : AndroidViewModel(app) {
    private val container = (app as GhostNetApp).container
    private val db = container.db

    val node = container.node
    val settings = container.settings
    val hasIdentity: StateFlow<Boolean?> = container.hasIdentity

    val peers = db.peerDao().observeAll().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val lastMessages = db.messageDao().observeLast().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val history = db.transferDao().observeRecent().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val vaultFiles = db.vaultDao().observeAll().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val vaultUsed = db.vaultDao().observeUsed().stateIn(viewModelScope, SharingStarted.Eagerly, 0L)

    /** Invitation link received through a deep link; the Connect screen picks it up. */
    var pendingInvite by mutableStateOf<String?>(null)

    var busy by mutableStateOf(false)
        private set
    var pairing by mutableStateOf(false)
        private set
    var remoteListing by mutableStateOf<VaultListing?>(null)
        private set
    var remoteError by mutableStateOf<String?>(null)
        private set
    var remoteBusy by mutableStateOf(false)
        private set

    fun messages(peerId: String): Flow<List<MessageEntity>> = db.messageDao().observeFor(peerId)

    fun onInviteLink(link: String) {
        pendingInvite = link
    }

    private fun launchUi(block: suspend CoroutineScope.() -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                node.notice(e.message ?: "Something went wrong")
            }
        }
    }

    // ------------------------------------------------------------ identity

    fun createIdentity(name: String) = launchUi {
        busy = true
        try {
            container.createIdentity(name)
        } finally {
            busy = false
        }
    }

    fun restoreIdentity(uri: Uri, passphrase: CharArray) = launchUi {
        busy = true
        try {
            val bytes = withContext(Dispatchers.IO) {
                app.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw IOException("Cannot read the backup file")
            }
            container.restoreIdentity(bytes, passphrase)
            node.notice("Identity restored")
        } finally {
            busy = false
        }
    }

    fun exportIdentity(uri: Uri, passphrase: CharArray) = launchUi {
        busy = true
        try {
            withContext(Dispatchers.IO) {
                val data = container.exportBackup(passphrase)
                app.contentResolver.openOutputStream(uri)?.use { it.write(data) } ?: throw IOException("Cannot write the backup file")
            }
            node.notice("Identity backup saved. Keep the file and passphrase safe.")
        } finally {
            busy = false
        }
    }

    fun setDisplayName(name: String) {
        settings.setDisplayName(name)
        node.notice("Name updated. Other devices see it the next time they connect.")
    }

    fun wipeAll() = launchUi {
        setVaultHost(false)
        container.wipeAll()
        node.notice("All local data was deleted")
    }

    // ------------------------------------------------------------ connect

    fun createInvite(): Invite? = node.createInvite()

    fun pair(link: String) {
        if (pairing) return
        pairing = true
        launchUi {
            try {
                val error = node.pairWithInvite(link)
                if (error != null) node.notice(error)
            } finally {
                pairing = false
            }
        }
    }

    fun connectNow(peerId: String) = launchUi { node.connectNow(peerId) }

    fun removePeer(peerId: String) = launchUi {
        node.removePeer(peerId)
        node.notice("Device removed")
    }

    fun setPeerVaultAccess(peerId: String, allowed: Boolean) = launchUi { node.setVaultAccess(peerId, allowed) }

    fun resolvePair(id: String, accept: Boolean) = node.resolvePair(id, accept)

    fun resolveOffer(id: String, accept: Boolean) = node.resolveOffer(id, accept)

    // ------------------------------------------------------------ chat and files

    fun sendMessage(peerId: String, text: String) = launchUi { node.sendMessage(peerId, text) }

    fun sendFile(peerId: String, uri: Uri) = launchUi { node.sendFile(peerId, uri) }

    fun cancelTransfer(id: String) = launchUi { node.cancelTransfer(id) }

    fun setDisappear(seconds: Int) = settings.setDisappearSec(seconds)

    fun saveCopy(transfer: TransferEntity, target: Uri) = launchUi {
        withContext(Dispatchers.IO) {
            val path = transfer.savedPath ?: throw IOException("File is no longer available")
            val source = File(path)
            if (!source.exists()) throw IOException("File is no longer available")
            app.contentResolver.openOutputStream(target)?.use { out -> source.inputStream().use { it.copyTo(out) } }
                ?: throw IOException("Cannot write to the chosen location")
        }
        node.notice("Saved a copy")
    }

    fun deleteHistoryItem(transfer: TransferEntity) = launchUi {
        withContext(Dispatchers.IO) {
            transfer.savedPath?.let { File(it).delete() }
            db.transferDao().delete(transfer.id)
        }
    }

    // ------------------------------------------------------------ vault (host side)

    fun setVaultHost(enabled: Boolean) {
        settings.setVaultHost(enabled)
        val intent = Intent(app, HostService::class.java)
        if (enabled) ContextCompat.startForegroundService(app, intent) else app.stopService(intent)
    }

    fun vaultAddLocal(uri: Uri, name: String) = launchUi {
        busy = true
        try {
            withContext(Dispatchers.IO) {
                val input = app.contentResolver.openInputStream(uri) ?: throw IOException("Cannot read the file")
                input.use { container.vault.addFromStream(name, it) }
            }
            node.notice("Added to your vault")
        } finally {
            busy = false
        }
    }

    fun vaultExportLocal(file: VaultFileEntity, target: Uri) = launchUi {
        withContext(Dispatchers.IO) {
            val out = app.contentResolver.openOutputStream(target) ?: throw IOException("Cannot write to the chosen location")
            out.use { sink -> container.vault.openRead(file.id).use { it.copyTo(sink) } }
        }
        node.notice("Saved a decrypted copy")
    }

    fun vaultDeleteLocal(file: VaultFileEntity) = launchUi { container.vault.remove(file.id) }

    // ------------------------------------------------------------ vault (client side)

    fun remoteRefresh(peerId: String) = launchUi {
        remoteBusy = true
        remoteError = null
        try {
            remoteListing = node.vaultList(peerId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            remoteListing = null
            remoteError = e.message ?: "Could not load the vault"
        } finally {
            remoteBusy = false
        }
    }

    fun remoteClear() {
        remoteListing = null
        remoteError = null
    }

    fun remoteUpload(peerId: String, uri: Uri) = launchUi { node.vaultUpload(peerId, uri) }

    fun remoteDownload(peerId: String, name: String) = launchUi { node.vaultDownload(peerId, name) }

    fun remoteDelete(peerId: String, name: String) = launchUi {
        node.vaultDelete(peerId, name)
        remoteListing = node.vaultList(peerId)
    }
}
