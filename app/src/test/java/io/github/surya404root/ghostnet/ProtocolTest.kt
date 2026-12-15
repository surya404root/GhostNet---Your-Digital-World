package io.github.surya404root.ghostnet

import io.github.surya404root.ghostnet.net.Frame
import io.github.surya404root.ghostnet.net.FrameIO
import io.github.surya404root.ghostnet.net.Names
import io.github.surya404root.ghostnet.net.PayloadReader
import io.github.surya404root.ghostnet.net.PayloadWriter
import io.github.surya404root.ghostnet.net.Proto
import io.github.surya404root.ghostnet.net.RateLimiter
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.IOException
import java.util.UUID

class ProtocolTest {
    @Test
    fun payloadRoundTrip() {
        val id = UUID.randomUUID()
        val bytes = PayloadWriter().uuid(id).byte(7).int(-5).long(1L shl 40).str("héllo").build()
        val r = PayloadReader(bytes)
        assertEquals(id, r.uuid())
        assertEquals(7, r.byte())
        assertEquals(-5, r.int())
        assertEquals(1L shl 40, r.long())
        assertEquals("héllo", r.str())
    }

    @Test(expected = IOException::class)
    fun readerRejectsOversizedField() {
        val bytes = PayloadWriter().int(1).build()
        PayloadReader(bytes).raw(100)
    }

    @Test
    fun framesRoundTrip() {
        val out = ByteArrayOutputStream()
        val writer = FrameIO(ByteArrayInputStream(ByteArray(0)), out)
        writer.write(Proto.MESSAGE, byteArrayOf(1, 2, 3))
        writer.write(Proto.PING)
        val reader = FrameIO(ByteArrayInputStream(out.toByteArray()), ByteArrayOutputStream())
        val a: Frame = reader.read()
        assertEquals(Proto.MESSAGE, a.type)
        assertArrayEquals(byteArrayOf(1, 2, 3), a.payload)
        val b = reader.read()
        assertEquals(Proto.PING, b.type)
        assertEquals(0, b.payload.size)
    }

    @Test
    fun oversizedFrameIsRejected() {
        val bo = ByteArrayOutputStream()
        DataOutputStream(bo).use {
            it.writeByte(Proto.MESSAGE)
            it.writeInt(Proto.MAX_FRAME + 1)
        }
        val reader = FrameIO(ByteArrayInputStream(bo.toByteArray()), ByteArrayOutputStream())
        try {
            reader.read()
            fail("expected rejection")
        } catch (e: IOException) {
            // expected
        }
    }

    @Test
    fun rateLimiterBlocksBurstsAndRecovers() {
        var now = 0L
        val limiter = RateLimiter(3, 1000) { now }
        assertTrue(limiter.tryAcquire())
        assertTrue(limiter.tryAcquire())
        assertTrue(limiter.tryAcquire())
        assertFalse(limiter.tryAcquire())
        now = 1500
        assertTrue(limiter.tryAcquire())
    }

    @Test
    fun fileNamesAreSanitized() {
        assertEquals("_.._etc_passwd", Names.clean("../../etc/passwd"))
        assertFalse(Names.clean("a/b").contains('/'))
        assertEquals("a_b_c", Names.clean("a/b\\c"))
        assertEquals("file", Names.clean("..."))
        assertEquals("file", Names.clean(""))
        assertFalse(Names.clean("x".repeat(500)).length > 120)
        assertEquals("_.txt", Names.clean("\u0000.txt"))
    }

    @Test
    fun displayNamesAreCleaned() {
        assertEquals("Unknown device", Names.display("   "))
        assertEquals("Ana", Names.display("A\u0007na"))
        assertEquals(48, Names.display("n".repeat(100)).length)
    }
}
