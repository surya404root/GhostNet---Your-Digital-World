package io.github.surya404root.ghostnet

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.surya404root.ghostnet.data.GhostDatabase
import io.github.surya404root.ghostnet.data.MessageEntity
import io.github.surya404root.ghostnet.data.MsgStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DatabaseTest {
    private lateinit var db: GhostDatabase

    @Before
    fun open() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            GhostDatabase::class.java
        ).build()
    }

    @After
    fun close() {
        db.close()
    }

    private fun outgoing(id: String, peer: String, status: Int) =
        MessageEntity(id, peer, true, "hi", 1L, 0L, status)

    @Test
    fun duplicateMessageIdsAreIgnored() {
        runBlocking {
            val dao = db.messageDao()
            assertNotEquals(-1L, dao.insert(outgoing("m1", "p1", MsgStatus.PENDING)))
            assertEquals(-1L, dao.insert(outgoing("m1", "p1", MsgStatus.PENDING)))
        }
    }

    @Test
    fun deliveryReceiptsFromOtherPeersAreIgnored() {
        runBlocking {
            val dao = db.messageDao()
            dao.insert(outgoing("m2", "alice", MsgStatus.SENT))
            dao.markDelivered("m2", "mallory")
            assertEquals(MsgStatus.SENT, dao.observeFor("alice").first().single().status)
            dao.markDelivered("m2", "alice")
            assertEquals(MsgStatus.DELIVERED, dao.observeFor("alice").first().single().status)
        }
    }

    @Test
    fun expiredMessagesAreRemoved() {
        runBlocking {
            val dao = db.messageDao()
            dao.insert(MessageEntity("e1", "p", false, "x", 1L, 100L, MsgStatus.RECEIVED))
            dao.deleteExpired(200L)
            assertEquals(0, dao.observeFor("p").first().size)
        }
    }
}
