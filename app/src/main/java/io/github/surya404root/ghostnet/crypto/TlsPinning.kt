package io.github.surya404root.ghostnet.crypto

import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSession
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Trust model: every device presents a self-signed certificate. TLS only proves that the peer
 * owns the key in its certificate. Who the peer is (its peer id) is decided by the application
 * after the handshake: outgoing connections compare it with the pinned id, incoming ones with
 * the trusted-device list.
 */
class SelfSignedTrustManager : X509TrustManager {
    override fun checkClientTrusted(chain: Array<X509Certificate>?, authType: String?) = verify(chain)

    override fun checkServerTrusted(chain: Array<X509Certificate>?, authType: String?) = verify(chain)

    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()

    private fun verify(chain: Array<X509Certificate>?) {
        if (chain == null || chain.isEmpty()) throw CertificateException("no certificate presented")
        val cert = chain[0]
        cert.checkValidity()
        try {
            cert.verify(cert.publicKey)
        } catch (e: GeneralSecurityException) {
            throw CertificateException("invalid self-signature", e)
        }
    }
}

object TlsFactory {
    private const val KEY_ALIAS = "ghostnet"
    private val MEMORY_PASSWORD = "ghostnet-in-memory".toCharArray()

    fun context(identity: LocalIdentity): SSLContext {
        val ks = KeyStore.getInstance(KeyStore.getDefaultType())
        ks.load(null, null)
        ks.setKeyEntry(KEY_ALIAS, identity.privateKey, MEMORY_PASSWORD, arrayOf(identity.certificate))
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
        kmf.init(ks, MEMORY_PASSWORD)
        val ctx = SSLContext.getInstance("TLS")
        ctx.init(kmf.keyManagers, arrayOf<TrustManager>(SelfSignedTrustManager()), SecureRandom())
        return ctx
    }

    fun harden(socket: SSLSocket) {
        socket.enabledProtocols = socket.supportedProtocols
            .filter { it == "TLSv1.3" || it == "TLSv1.2" }
            .toTypedArray()
    }

    fun hardenServer(socket: SSLServerSocket) {
        socket.enabledProtocols = socket.supportedProtocols
            .filter { it == "TLSv1.3" || it == "TLSv1.2" }
            .toTypedArray()
        socket.needClientAuth = true
    }

    fun peerIdOf(session: SSLSession): String {
        val cert = session.peerCertificates[0] as X509Certificate
        return IdentityCrypto.peerIdOf(cert)
    }
}
