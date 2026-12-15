package io.github.surya404root.ghostnet.crypto

import java.io.File

/** Persists the device identity, wrapped with a key that never leaves the Android Keystore. */
class IdentityStore(private val file: File, private val wrapper: SecretWrapper) {
    fun exists(): Boolean = file.exists()

    fun save(identity: LocalIdentity) {
        file.parentFile?.mkdirs()
        file.writeBytes(wrapper.wrap(IdentityCrypto.encode(identity)))
    }

    fun load(): LocalIdentity = IdentityCrypto.decode(wrapper.unwrap(file.readBytes()))

    fun delete() {
        file.delete()
    }
}
