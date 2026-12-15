package io.github.surya404root.ghostnet

import io.github.surya404root.ghostnet.crypto.Codec
import io.github.surya404root.ghostnet.crypto.IdentityCrypto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException

class IdentityCryptoTest {
    @Test
    fun generatesValidPeerId() {
        val id = IdentityCrypto.generate()
        assertTrue(Codec.isPeerId(id.peerId))
        id.certificate.verify(id.certificate.publicKey)
    }

    @Test
    fun identitiesAreUnique() {
        assertNotEquals(IdentityCrypto.generate().peerId, IdentityCrypto.generate().peerId)
    }

    @Test
    fun encodeDecodeKeepsPeerId() {
        val id = IdentityCrypto.generate()
        val back = IdentityCrypto.decode(IdentityCrypto.encode(id))
        assertEquals(id.peerId, back.peerId)
    }

    @Test
    fun backupRoundTrip() {
        val id = IdentityCrypto.generate()
        val backup = IdentityCrypto.exportBackup(id, "correct horse".toCharArray(), iterations = 1000)
        val restored = IdentityCrypto.importBackup(backup, "correct horse".toCharArray())
        assertEquals(id.peerId, restored.peerId)
    }

    @Test
    fun backupRejectsWrongPassphrase() {
        val id = IdentityCrypto.generate()
        val backup = IdentityCrypto.exportBackup(id, "right".toCharArray(), iterations = 1000)
        try {
            IdentityCrypto.importBackup(backup, "wrong".toCharArray())
            fail("expected failure")
        } catch (e: IOException) {
            // expected
        }
    }

    @Test
    fun backupRejectsGarbage() {
        try {
            IdentityCrypto.importBackup(ByteArray(64) { 1 }, "x".toCharArray())
            fail("expected failure")
        } catch (e: IOException) {
            // expected
        }
    }
}
