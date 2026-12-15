package io.github.surya404root.ghostnet.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PeerDao {
    @Query("SELECT * FROM peers ORDER BY displayName COLLATE NOCASE")
    fun observeAll(): Flow<List<PeerEntity>>

    @Query("SELECT * FROM peers")
    suspend fun all(): List<PeerEntity>

    @Query("SELECT * FROM peers WHERE peerId = :id")
    suspend fun get(id: String): PeerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(peer: PeerEntity)

    @Query("DELETE FROM peers WHERE peerId = :id")
    suspend fun delete(id: String)

    @Query("UPDATE peers SET vaultAccess = :allowed WHERE peerId = :id")
    suspend fun setVaultAccess(id: String, allowed: Boolean)
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE peerId = :peerId ORDER BY timestamp ASC")
    fun observeFor(peerId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages m WHERE m.timestamp = (SELECT MAX(timestamp) FROM messages WHERE peerId = m.peerId)")
    fun observeLast(): Flow<List<MessageEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(message: MessageEntity): Long

    @Query("SELECT * FROM messages WHERE peerId = :peerId AND outgoing = 1 AND status = 0 ORDER BY timestamp ASC LIMIT 100")
    suspend fun pendingFor(peerId: String): List<MessageEntity>

    @Query("UPDATE messages SET status = 1 WHERE id = :id AND status = 0")
    suspend fun markSent(id: String)

    @Query("UPDATE messages SET status = 2 WHERE id = :id AND peerId = :peerId AND outgoing = 1 AND status < 2")
    suspend fun markDelivered(id: String, peerId: String)

    @Query("DELETE FROM messages WHERE expiresAt > 0 AND expiresAt < :now")
    suspend fun deleteExpired(now: Long)

    @Query("DELETE FROM messages WHERE peerId = :peerId")
    suspend fun deleteForPeer(peerId: String)
}

@Dao
interface TransferDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(transfer: TransferEntity)

    @Query("SELECT * FROM transfers ORDER BY startedAt DESC LIMIT 50")
    fun observeRecent(): Flow<List<TransferEntity>>

    @Query("DELETE FROM transfers WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface VaultDao {
    @Query("SELECT * FROM vault_files ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<VaultFileEntity>>

    @Query("SELECT * FROM vault_files")
    suspend fun all(): List<VaultFileEntity>

    @Query("SELECT * FROM vault_files WHERE name = :name LIMIT 1")
    suspend fun byName(name: String): VaultFileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(file: VaultFileEntity)

    @Query("DELETE FROM vault_files WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT COALESCE(SUM(size), 0) FROM vault_files")
    fun observeUsed(): Flow<Long>

    @Query("SELECT COALESCE(SUM(size), 0) FROM vault_files")
    suspend fun used(): Long
}
