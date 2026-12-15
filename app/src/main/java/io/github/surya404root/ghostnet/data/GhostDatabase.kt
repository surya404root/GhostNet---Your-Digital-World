package io.github.surya404root.ghostnet.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [PeerEntity::class, MessageEntity::class, TransferEntity::class, VaultFileEntity::class],
    version = 1,
    exportSchema = true
)
abstract class GhostDatabase : RoomDatabase() {
    abstract fun peerDao(): PeerDao
    abstract fun messageDao(): MessageDao
    abstract fun transferDao(): TransferDao
    abstract fun vaultDao(): VaultDao

    companion object {
        fun create(context: Context): GhostDatabase =
            Room.databaseBuilder(context.applicationContext, GhostDatabase::class.java, "ghostnet.db").build()
    }
}
