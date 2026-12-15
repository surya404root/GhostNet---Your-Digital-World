package io.github.surya404root.ghostnet

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.surya404root.ghostnet.crypto.KeystoreSecretWrapper
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class KeystoreSecretWrapperTest {
    @Test
    fun wrapAndUnwrapRoundTrips() {
        val wrapper = KeystoreSecretWrapper("ghostnet_instrumented_test")
        val secret = ByteArray(32) { it.toByte() }
        val wrapped = wrapper.wrap(secret)
        assertFalse(wrapped.contentEquals(secret))
        assertArrayEquals(secret, wrapper.unwrap(wrapped))
    }
}
