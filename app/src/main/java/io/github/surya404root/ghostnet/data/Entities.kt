package io.github.surya404root.ghostnet.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** A trusted (paired) device. Removing the row revokes the device. */
@Entity(tableName = "peers")
data class PeerEntity(
    @PrimaryKey val peerId: String,
    val displayName: String,
    val pairedAt: Long,
    val vaultAccess: Boolean,
    val lastHost: String?,
    val lastPort: Int,
    val lastSeen: Long
)

object MsgStatus {
    const val PENDING = 0
    const val SENT = 1
    const val DELIVERED = 2
    const val RECEIVED = 3
}

@Entity(tableName = "messages", indices = [Index("peerId")])
data class MessageEntity(
    @PrimaryKey val id: String,
    val peerId: String,
    val outgoing: Boolean,
    val text: String,
    val timestamp: Long,
    val expiresAt: Long,
    val status: Int
)

@Entity(tableName = "transfers")
data class TransferEntity(
    @PrimaryKey val id: String,
    val peerId: String,
    val name: String,
    val size: Long,
    val outgoing: Boolean,
    val purpose: Int,
    val state: Int,
    val startedAt: Long,
    val finishedAt: Long,
    val savedPath: String?
)

@Entity(tableName = "vault_files")
data class VaultFileEntity(
    @PrimaryKey val id: String,
    val name: String,
    val size: Long,
    val createdAt: Long
)
