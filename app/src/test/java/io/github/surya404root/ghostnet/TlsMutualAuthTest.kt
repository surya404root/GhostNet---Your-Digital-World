package io.github.surya404root.ghostnet

import io.github.surya404root.ghostnet.crypto.IdentityCrypto
import io.github.surya404root.ghostnet.crypto.TlsFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.net.Socket
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import kotlin.concurrent.thread

class TlsMutualAuthTest {
    @Test
    fun bothSidesLearnTheOtherPeerId() {
        val server = IdentityCrypto.generate()
        val client = IdentityCrypto.generate()
        val serverSocket = TlsFactory.context(server).serverSocketFactory.createServerSocket(0) as SSLServerSocket
        TlsFactory.hardenServer(serverSocket)

        var seenByServer: String? = null
        var serverError: Throwable? = null
        val worker = thread {
            try {
                val s = serverSocket.accept() as SSLSocket
                s.soTimeout = 5000
                s.startHandshake()
                seenByServer = TlsFactory.peerIdOf(s.session)
                s.outputStream.write(42)
                s.outputStream.flush()
                s.close()
            } catch (t: Throwable) {
                serverError = t
            }
        }

        val raw = Socket("127.0.0.1", serverSocket.localPort)
        val ssl = TlsFactory.context(client).socketFactory.createSocket(raw, "127.0.0.1", serverSocket.localPort, true) as SSLSocket
        ssl.useClientMode = true
        ssl.soTimeout = 5000
        TlsFactory.harden(ssl)
        ssl.startHandshake()

        assertEquals(server.peerId, TlsFactory.peerIdOf(ssl.session))
        assertEquals(42, ssl.inputStream.read())
        worker.join(5000)
        assertNull(serverError)
        assertEquals(client.peerId, seenByServer)
        ssl.close()
        serverSocket.close()
    }
}
