package io.github.surya404root.ghostnet

import io.github.surya404root.ghostnet.net.Invite
import io.github.surya404root.ghostnet.net.InviteException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class InviteTest {
    private val id = "ab".repeat(32)
    private val token = ByteArray(16) { (it + 1).toByte() }

    private fun sample(hosts: List<String> = listOf("192.168.1.20", "10.0.0.5")) =
        Invite(id, "Ana's phone", hosts, 47474, token, 2_000_000_000L)

    @Test
    fun linkRoundTrip() {
        val parsed = Invite.parse(sample().toLink())
        assertEquals(id, parsed.peerId)
        assertEquals("Ana's phone", parsed.name)
        assertEquals(listOf("192.168.1.20", "10.0.0.5"), parsed.hosts)
        assertEquals(47474, parsed.port)
        assertArrayEquals(token, parsed.token)
        assertEquals(2_000_000_000L, parsed.expiresAtSec)
    }

    @Test
    fun expiryIsChecked() {
        assertFalse(sample().isExpired(1_000_000_000_000L))
        assertTrue(sample().isExpired(3_000_000_000_000L))
    }

    private fun assertRejected(link: String) {
        try {
            Invite.parse(link)
            fail("expected rejection of: $link")
        } catch (e: InviteException) {
            // expected
        }
    }

    @Test
    fun malformedLinksAreRejected() {
        val good = sample().toLink()
        assertRejected("https://example.com")
        assertRejected("")
        assertRejected(good.replace("v=1", "v=2"))
        assertRejected(good.replace(id, "xyz"))
        assertRejected(good.replace("192.168.1.20", "not-an-ip"))
        assertRejected(good.replace("p=47474", "p=70000"))
        assertRejected(good.replace(Regex("t=[^&]*"), "t=AAAA"))
        assertRejected(good.replace("&e=2000000000", ""))
    }

    @Test
    fun onlyDottedQuadHostsAreAccepted() {
        assertRejected(sample(listOf("example.com")).toLink())
        assertRejected(sample(listOf("999.1.1.1")).toLink())
    }
}
