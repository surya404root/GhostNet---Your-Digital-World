package io.github.surya404root.ghostnet.net

import android.content.Context
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import io.github.surya404root.ghostnet.crypto.Codec
import io.github.surya404root.ghostnet.crypto.LocalIdentity
import io.github.surya404root.ghostnet.crypto.TlsFactory
import io.github.surya404root.ghostnet.data.GhostDatabase
import io.github.surya404root.ghostnet.data.AppSettings
import io.github.surya404root.ghostnet.data.MessageEntity
import io.github.surya404root.ghostnet.data.MsgStatus
import io.github.surya404root.ghostnet.data.PeerEntity
import io.github.surya404root.ghostnet.data.TransferEntity
import io.github.surya404root.ghostnet.vault.VaultStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedOutputStream
import java.io.EOFException
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import kotlin.coroutines.CoroutineContext

private class Session(
    val peerId: String,
    @Volatile var name: String,
    val io: FrameIO,
    private val socket: SSLSocket,
    val initiator: String,
    val remoteHost: String
) {
    val since: Long = System.currentTimeMillis()
    val limiter = RateLimiter(200, 10_000)
    @Volatile var rttMs: Long = -1
    @Volatile var closed = false

    fun close() {
        closed = true
        try {
            socket.close()
        } catch (ignored: IOException) {
        }
    }

    fun info() = SessionInfo(peerId, name, remoteHost, since, rttMs)
}

private class OutTransfer(val id: String, val peerId: String) {
    val accepted = CompletableDeferred<Boolean>()
    val result = CompletableDeferred<Boolean>()
    @Volatile var cancelled = false
}

private class InTransfer(
    val id: String,
    val peerId: String,
    val name: String,
    val size: Long,
    val purpose: Int,
    val file: File,
    val out: OutputStream,
    val startedAt: Long
) {
    val md: MessageDigest = MessageDigest.getInstance("SHA-256")
    var received = 0L
    var lastEmit = 0L
    val meter = Meter()

    fun abort() {
        try {
            out.close()
        } catch (ignored: IOException) {
        }
        file.delete()
    }
}

/**
 * Runs everything that talks to other devices: the TLS listener, discovery, pairing, sessions,
 * messaging, file transfer and the vault protocol. All connections use mutually authenticated TLS;
 * a device is only allowed past pairing if its peer id is in the trusted list.
 */
class GhostNode(
    private val context: Context,
    private val db: GhostDatabase,
    private val vault: VaultStore,
    private val settings: AppSettings,
    private val scope: CoroutineScope
) {
    @Volatile private var identity: LocalIdentity? = null
    @Volatile private var tls: SSLContext? = null
    @Volatile private var runJob: Job = SupervisorJob()
    @Volatile private var serverSocket: SSLServerSocket? = null

    private val discovery = Discovery(context)
    private val registerLock = Any()

    private val active = ConcurrentHashMap<String, Session>()
    private val dialing: MutableSet<String> = ConcurrentHashMap.newKeySet<String>()
    private val invites = ConcurrentHashMap<String, Long>()
    private val untrusted = ConcurrentHashMap<String, RateLimiter>()
    private val outbound = ConcurrentHashMap<String, OutTransfer>()
    private val inbound = ConcurrentHashMap<String, InTransfer>()
    private val pendingDownloads = ConcurrentHashMap<String, String>()
    private val pendingRequests = ConcurrentHashMap<String, CompletableDeferred<Frame>>()
    private val pairWaits = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()
    private val offerWaits = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()

    private val _localPeerId = MutableStateFlow<String?>(null)
    val localPeerId: StateFlow<String?> = _localPeerId.asStateFlow()
    private val _listenPort = MutableStateFlow(0)
    val listenPort: StateFlow<Int> = _listenPort.asStateFlow()
    private val _sessions = MutableStateFlow<Map<String, SessionInfo>>(emptyMap())
    val sessions: StateFlow<Map<String, SessionInfo>> = _sessions.asStateFlow()
    val nearby: StateFlow<Map<String, NearbyDevice>> get() = discovery.devices
    private val _transfers = MutableStateFlow<Map<String, TransferProgress>>(emptyMap())
    val transfers: StateFlow<Map<String, TransferProgress>> = _transfers.asStateFlow()
    private val _pairRequests = MutableStateFlow<List<PairRequest>>(emptyList())
    val pairRequests: StateFlow<List<PairRequest>> = _pairRequests.asStateFlow()
    private val _offers = MutableStateFlow<List<IncomingOffer>>(emptyList())
    val offers: StateFlow<List<IncomingOffer>> = _offers.asStateFlow()
    private val _log = MutableStateFlow<List<String>>(emptyList())
    val logLines: StateFlow<List<String>> = _log.asStateFlow()
    private val _notices = MutableSharedFlow<String>(extraBufferCapacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val notices: SharedFlow<String> = _notices.asSharedFlow()

    fun notice(message: String) {
        _notices.tryEmit(message)
    }

    fun log(line: String) {
        val stamp = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        _log.update { (it + "$stamp  $line").takeLast(100) }
    }

    private fun launchSafe(ctx: CoroutineContext = Dispatchers.IO, block: suspend () -> Unit): Job =
        scope.launch(runJob + ctx) {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                log("internal error: ${e.javaClass.simpleName}: ${e.message}")
            }
        }

    // ---------------------------------------------------------------- lifecycle

    fun start(id: LocalIdentity) {
        synchronized(registerLock) {
            if (identity != null) return
            identity = id
        }
        runJob = SupervisorJob()
        _localPeerId.value = id.peerId
        val ctx = TlsFactory.context(id)
        tls = ctx
        val factory = ctx.serverSocketFactory
        val raw = try {
            factory.createServerSocket(DEFAULT_PORT)
        } catch (e: IOException) {
            factory.createServerSocket(0)
        }
        val server = raw as SSLServerSocket
        TlsFactory.hardenServer(server)
        serverSocket = server
        _listenPort.value = server.localPort
        discovery.start(id.peerId, settings.displayName.value, server.localPort)
        launchSafe { acceptLoop(server) }
        launchSafe { maintenanceLoop() }
        launchSafe { discovery.devices.collect { reconnectTrusted() } }
        log("Listening on port ${server.localPort} (TLS, mutual authentication)")
    }

    fun stop() {
        runJob.cancel()
        discovery.stop()
        try {
            serverSocket?.close()
        } catch (ignored: IOException) {
        }
        serverSocket = null
        active.values.forEach { it.close() }
        active.clear()
        inbound.values.forEach { it.abort() }
        inbound.clear()
        outbound.clear()
        invites.clear()
        pendingDownloads.clear()
        pendingRequests.clear()
        _sessions.value = emptyMap()
        _transfers.value = emptyMap()
        _pairRequests.value = emptyList()
        _offers.value = emptyList()
        tls = null
        identity = null
        _localPeerId.value = null
        _listenPort.value = 0
    }

    // ---------------------------------------------------------------- listener and dialing

    private fun acceptLoop(server: SSLServerSocket) {
        while (!server.isClosed) {
            try {
                val sock = server.accept() as SSLSocket
                launchSafe { handleInbound(sock) }
            } catch (e: IOException) {
                if (server.isClosed) return
                log("accept failed: ${e.message}")
                Thread.sleep(200)
            }
        }
    }

    private suspend fun handleInbound(sock: SSLSocket) {
        val ip = (sock.remoteSocketAddress as? InetSocketAddress)?.address?.hostAddress ?: "unknown"
        try {
            TlsFactory.harden(sock)
            sock.soTimeout = 10_000
            sock.keepAlive = true
            sock.startHandshake()
            runSession(sock, true, null, ip, 0, null, null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logEnd(ip, e)
        } finally {
            try {
                sock.close()
            } catch (ignored: IOException) {
            }
        }
    }

    private suspend fun dial(
        host: String,
        port: Int,
        expected: String,
        pairToken: ByteArray?,
        outcome: CompletableDeferred<String?>?
    ) {
        val ctx = tls ?: throw IOException("node not started")
        val raw = Socket()
        var sock: SSLSocket? = null
        try {
            raw.connect(InetSocketAddress(host, port), 5_000)
            val ssl = ctx.socketFactory.createSocket(raw, host, port, true) as SSLSocket
            sock = ssl
            ssl.useClientMode = true
            TlsFactory.harden(ssl)
            ssl.soTimeout = 10_000
            ssl.keepAlive = true
            ssl.startHandshake()
            runSession(ssl, false, expected, host, port, pairToken, outcome)
        } finally {
            try {
                (sock ?: raw).close()
            } catch (ignored: IOException) {
            }
        }
    }

    private fun logEnd(who: String, e: Exception) {
        val benign = e is EOFException || e is SocketException || e is SocketTimeoutException
        log(if (benign) "Connection with $who closed" else "Connection with $who ended: ${e.message}")
    }

    private suspend fun reconnectTrusted() {
        if (identity == null) return
        val seen = discovery.devices.value.values.associateBy { it.peerId }
        for (p in db.peerDao().all()) {
            if (active.containsKey(p.peerId)) continue
            val nearbyDevice = seen[p.peerId]
            val host: String
            val port: Int
            if (nearbyDevice != null) {
                host = nearbyDevice.host
                port = nearbyDevice.port
            } else if (p.lastHost != null && p.lastPort > 0) {
                host = p.lastHost
                port = p.lastPort
            } else {
                continue
            }
            if (!dialing.add(p.peerId)) continue
            launchSafe {
                try {
                    dial(host, port, p.peerId, null, null)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Peer is simply not reachable right now.
                } finally {
                    dialing.remove(p.peerId)
                }
            }
        }
    }

    private suspend fun maintenanceLoop() {
        delay(3_000)
        while (true) {
            val now = System.currentTimeMillis()
            db.messageDao().deleteExpired(now)
            invites.entries.removeIf { it.value < now }
            reconnectTrusted()
            delay(15_000)
        }
    }

    // ---------------------------------------------------------------- pairing API

    fun createInvite(): Invite? {
        val me = identity ?: return null
        val hosts = NetUtil.localIpv4()
        if (hosts.isEmpty() || _listenPort.value == 0) return null
        val now = System.currentTimeMillis()
        invites.entries.removeIf { it.value < now }
        if (invites.size >= 5) return null
        val token = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val expires = now + INVITE_TTL_MS
        invites[Codec.toHex(token)] = expires
        return Invite(me.peerId, settings.displayName.value, hosts.take(4), _listenPort.value, token, expires / 1000)
    }

    private fun consumeInvite(token: ByteArray): Boolean {
        val expires = invites.remove(Codec.toHex(token)) ?: return false
        return expires >= System.currentTimeMillis()
    }

    /** Returns null on success or a human-readable error. */
    suspend fun pairWithInvite(link: String): String? = withContext(Dispatchers.IO) {
        val invite = try {
            Invite.parse(link)
        } catch (e: InviteException) {
            return@withContext e.message
        }
        if (invite.isExpired()) return@withContext "This invitation has expired. Ask for a new one."
        if (invite.peerId == identity?.peerId) return@withContext "That invitation was created by this device."
        val outcome = CompletableDeferred<String?>()
        launchSafe {
            var lastError = "Could not reach the other device. Are both devices on the same network?"
            for (host in invite.hosts) {
                try {
                    dial(host, invite.port, invite.peerId, invite.token, outcome)
                    break
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (outcome.isCompleted) break
                    lastError = e.message ?: lastError
                }
            }
            outcome.complete(lastError)
        }
        try {
            withTimeout(90_000) { outcome.await() }
        } catch (e: TimeoutCancellationException) {
            "Timed out waiting for the other device"
        }
    }

    fun resolvePair(id: String, accept: Boolean) {
        pairWaits[id]?.complete(accept)
    }

    fun resolveOffer(id: String, accept: Boolean) {
        offerWaits[id]?.complete(accept)
    }

    // ---------------------------------------------------------------- session core

    private suspend fun runSession(
        sock: SSLSocket,
        isInbound: Boolean,
        expected: String?,
        remoteHost: String,
        remotePort: Int,
        pairToken: ByteArray?,
        outcome: CompletableDeferred<String?>?
    ) {
        val me = identity ?: throw IOException("node stopped")
        val peerId = TlsFactory.peerIdOf(sock.session)
        if (peerId == me.peerId) throw IOException("refusing connection to self")
        if (expected != null && peerId != expected) throw IOException("device identity does not match the expected device")

        val io = FrameIO(sock.inputStream, sock.outputStream)
        var peer = db.peerDao().get(peerId)
        if (isInbound && peer == null) {
            val limiter = untrusted.getOrPut(remoteHost) { RateLimiter(10, 60_000) }
            if (!limiter.tryAcquire()) throw IOException("too many attempts from $remoteHost")
        }

        io.write(
            Proto.HELLO,
            PayloadWriter().byte(Proto.VERSION).str(settings.displayName.value).int(_listenPort.value).build()
        )
        val hello = io.read()
        if (hello.type != Proto.HELLO) throw IOException("protocol error: expected HELLO")
        val hr = PayloadReader(hello.payload)
        val version = hr.byte()
        if (version != Proto.VERSION) throw IOException("unsupported protocol version $version")
        val peerName = Names.display(hr.str())
        val peerPort = hr.int().let { if (it in 1..65535) it else 0 }
        val savedPort = if (isInbound) peerPort else remotePort
        val savedHost = if (NetUtil.isIpv4(remoteHost)) remoteHost else null

        if (pairToken != null) {
            // Outgoing pairing: present the one-time token and wait for the other side's decision.
            io.write(Proto.PAIR_REQUEST, PayloadWriter().raw(pairToken).str(settings.displayName.value).build())
            sock.soTimeout = 75_000
            val reply = io.read()
            when (reply.type) {
                Proto.PAIR_ACCEPT -> {
                    peer = upsertPeer(peerId, peerName, savedHost, savedPort, peer)
                    notice("Paired with $peerName")
                    outcome?.complete(null)
                }
                Proto.PAIR_REJECT -> {
                    outcome?.complete("$peerName declined the pairing request")
                    return
                }
                else -> throw IOException("protocol error during pairing")
            }
        } else if (peer == null) {
            if (!isInbound) throw IOException("device is no longer paired")
            sock.soTimeout = 15_000
            val req = io.read()
            if (req.type != Proto.PAIR_REQUEST) throw IOException("unpaired device sent frame ${req.type}")
            val r = PayloadReader(req.payload)
            val token = r.raw(16)
            val theirName = Names.display(r.str())
            if (!consumeInvite(token)) {
                io.write(Proto.PAIR_REJECT)
                throw IOException("invalid or expired invitation from $remoteHost")
            }
            val request = PairRequest(UUID.randomUUID().toString(), peerId, theirName, remoteHost)
            sock.soTimeout = 75_000
            if (!awaitPairDecision(request)) {
                io.write(Proto.PAIR_REJECT)
                return
            }
            peer = upsertPeer(peerId, theirName, savedHost, savedPort, null)
            io.write(Proto.PAIR_ACCEPT)
            notice("Paired with $theirName")
        }

        val trusted = peer ?: throw IOException("device is not paired")
        db.peerDao().upsert(
            trusted.copy(
                displayName = peerName,
                lastHost = savedHost ?: trusted.lastHost,
                lastPort = if (savedHost != null && savedPort > 0) savedPort else trusted.lastPort,
                lastSeen = System.currentTimeMillis()
            )
        )

        sock.soTimeout = 90_000
        val session = Session(peerId, peerName, io, sock, if (isInbound) peerId else me.peerId, remoteHost)
        val preferred = minOf(me.peerId, peerId)
        synchronized(registerLock) {
            val existing = active[peerId]
            if (existing != null && existing.initiator == preferred && session.initiator != preferred) {
                throw IOException("duplicate connection; keeping the existing one")
            }
            active.put(peerId, session)?.close()
        }
        publishSessions()
        log("Connected to $peerName ($remoteHost)")

        val pinger = launchSafe { pingLoop(session) }
        launchSafe { flushPending(session) }
        try {
            readLoop(session)
        } finally {
            pinger.cancel()
            active.remove(peerId, session)
            publishSessions()
            session.close()
            withContext(NonCancellable) { failTransfersOf(session) }
        }
    }

    private suspend fun upsertPeer(
        peerId: String,
        name: String,
        host: String?,
        port: Int,
        existing: PeerEntity?
    ): PeerEntity {
        val now = System.currentTimeMillis()
        val base = existing ?: PeerEntity(peerId, name, now, false, host, port, now)
        val updated = base.copy(displayName = name, lastHost = host ?: base.lastHost, lastPort = if (port > 0) port else base.lastPort, lastSeen = now)
        db.peerDao().upsert(updated)
        return updated
    }

    private suspend fun awaitPairDecision(request: PairRequest): Boolean {
        val decision = CompletableDeferred<Boolean>()
        pairWaits[request.id] = decision
        _pairRequests.update { it + request }
        try {
            return withTimeoutOrNull(60_000) { decision.await() } ?: false
        } finally {
            pairWaits.remove(request.id)
            _pairRequests.update { list -> list.filterNot { it.id == request.id } }
        }
    }

    private fun publishSessions() {
        _sessions.value = active.mapValues { it.value.info() }
    }

    private suspend fun pingLoop(s: Session) {
        delay(2_000)
        while (true) {
            s.io.write(Proto.PING, PayloadWriter().long(System.nanoTime()).build())
            delay(25_000)
        }
    }

    private suspend fun readLoop(s: Session) {
        while (true) {
            val frame = try {
                s.io.read()
            } catch (e: SocketTimeoutException) {
                throw IOException("connection idle for too long")
            }
            if (frame.type != Proto.FILE_CHUNK && !s.limiter.tryAcquire()) throw IOException("rate limit exceeded")
            dispatch(s, frame)
        }
    }

    /** Replies are sent off the read loop so a slow peer can never stall incoming frames. */
    private fun reply(s: Session, type: Int, payload: ByteArray = ByteArray(0)) {
        launchSafe {
            try {
                s.io.write(type, payload)
            } catch (e: IOException) {
                s.close()
            }
        }
    }

    private suspend fun dispatch(s: Session, f: Frame) {
        when (f.type) {
            Proto.PING -> reply(s, Proto.PONG, f.payload)
            Proto.PONG -> onPong(s, f)
            Proto.PAIR_REQUEST -> reply(s, Proto.PAIR_ACCEPT)
            Proto.MESSAGE -> onMessage(s, f)
            Proto.MESSAGE_ACK -> db.messageDao().markDelivered(PayloadReader(f.payload).uuid().toString(), s.peerId)
            Proto.FILE_OFFER -> onOffer(s, f)
            Proto.FILE_ACCEPT -> outFor(s, f)?.accepted?.complete(true)
            Proto.FILE_REJECT -> outFor(s, f)?.accepted?.complete(false)
            Proto.FILE_RESULT -> {
                val r = PayloadReader(f.payload)
                val t = outbound[r.uuid().toString()]
                if (t != null && t.peerId == s.peerId) t.result.complete(r.byte() == 1)
            }
            Proto.FILE_CHUNK -> onChunk(s, f)
            Proto.FILE_END -> onEnd(s, f)
            Proto.FILE_CANCEL -> onCancel(s, f)
            Proto.VAULT_LIST -> onVaultList(s, f)
            Proto.VAULT_GET -> onVaultGet(s, f)
            Proto.VAULT_DELETE -> onVaultDelete(s, f)
            Proto.VAULT_LIST_RESP, Proto.VAULT_OK, Proto.VAULT_ERROR -> onVaultResponse(s, f)
            else -> Unit
        }
    }

    private fun outFor(s: Session, f: Frame): OutTransfer? {
        val t = outbound[PayloadReader(f.payload).uuid().toString()]
        return if (t != null && t.peerId == s.peerId) t else null
    }

    private fun onPong(s: Session, f: Frame) {
        if (f.payload.size != 8) return
        val sent = PayloadReader(f.payload).long()
        val rtt = (System.nanoTime() - sent) / 1_000_000
        if (rtt in 0..60_000) {
            s.rttMs = rtt
            publishSessions()
        }
    }

    // ---------------------------------------------------------------- messaging

    private suspend fun onMessage(s: Session, f: Frame) {
        val r = PayloadReader(f.payload)
        val id = r.uuid()
        val ttl = r.int()
        val text = r.str()
        if (text.isEmpty() || text.toByteArray(Charsets.UTF_8).size > Proto.MAX_TEXT_BYTES) return
        val now = System.currentTimeMillis()
        val expires = if (ttl in 1..Proto.MAX_TTL_SEC) now + ttl * 1000L else 0L
        db.messageDao().insert(MessageEntity(id.toString(), s.peerId, false, text, now, expires, MsgStatus.RECEIVED))
        reply(s, Proto.MESSAGE_ACK, PayloadWriter().uuid(id).build())
    }

    suspend fun sendMessage(peerId: String, text: String) = withContext(Dispatchers.IO) {
        val clean = text.trim()
        if (clean.isEmpty()) return@withContext
        if (clean.toByteArray(Charsets.UTF_8).size > Proto.MAX_TEXT_BYTES) throw IOException("Message is too long")
        val id = UUID.randomUUID()
        val now = System.currentTimeMillis()
        val ttl = settings.disappearSec.value
        val expires = if (ttl > 0) now + ttl * 1000L else 0L
        db.messageDao().insert(MessageEntity(id.toString(), peerId, true, clean, now, expires, MsgStatus.PENDING))
        active[peerId]?.let { trySendMessage(it, id, ttl, clean) }
        Unit
    }

    private suspend fun trySendMessage(s: Session, id: UUID, ttl: Int, text: String): Boolean {
        return try {
            s.io.write(Proto.MESSAGE, PayloadWriter().uuid(id).int(ttl).str(text).build())
            db.messageDao().markSent(id.toString())
            true
        } catch (e: IOException) {
            s.close()
            false
        }
    }

    private suspend fun flushPending(s: Session) {
        val now = System.currentTimeMillis()
        for (m in db.messageDao().pendingFor(s.peerId)) {
            val ttl = if (m.expiresAt > 0) ((m.expiresAt - now) / 1000).toInt().coerceAtLeast(1) else 0
            if (!trySendMessage(s, UUID.fromString(m.id), ttl, m.text)) return
            delay(30)
        }
    }

    // ---------------------------------------------------------------- peers

    suspend fun connectNow(peerId: String) = withContext(Dispatchers.IO) {
        if (active.containsKey(peerId)) return@withContext
        val seen = discovery.devices.value.values.firstOrNull { it.peerId == peerId }
        val p = db.peerDao().get(peerId) ?: return@withContext
        val host = seen?.host ?: p.lastHost
        val port = seen?.port ?: p.lastPort
        if (host == null || port <= 0) throw IOException("No known address yet. Make sure both devices are on the same network.")
        try {
            dial(host, port, peerId, null, null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw IOException("Could not connect: ${e.message ?: "device unreachable"}")
        }
    }

    suspend fun removePeer(peerId: String) = withContext(Dispatchers.IO) {
        db.peerDao().delete(peerId)
        db.messageDao().deleteForPeer(peerId)
        active[peerId]?.close()
    }

    suspend fun setVaultAccess(peerId: String, allowed: Boolean) = withContext(Dispatchers.IO) {
        db.peerDao().setVaultAccess(peerId, allowed)
    }

    // ---------------------------------------------------------------- file transfer

    private fun receivedDir(): File = File(context.filesDir, "received").apply { mkdirs() }

    private fun hasRoom(size: Long): Boolean =
        StatFs(context.filesDir.path).availableBytes > size + 64L * 1024 * 1024

    private fun emit(p: TransferProgress) {
        _transfers.update { it + (p.id to p) }
    }

    private suspend fun finishTransfer(
        id: String,
        peerId: String,
        name: String,
        size: Long,
        outgoing: Boolean,
        purpose: Int,
        state: Int,
        savedPath: String?
    ) {
        val started = _transfers.value[id]?.startedAt ?: System.currentTimeMillis()
        _transfers.update { it - id }
        db.transferDao().insert(
            TransferEntity(id, peerId, name, size, outgoing, purpose, state, started, System.currentTimeMillis(), savedPath)
        )
    }

    suspend fun sendFile(peerId: String, uri: Uri) = withContext(Dispatchers.IO) {
        startUpload(peerId, uri, Proto.PURPOSE_SHARE)
    }

    private fun startUpload(peerId: String, uri: Uri, purpose: Int) {
        val s = active[peerId] ?: throw IOException("Device is not connected")
        val (name, size) = queryMeta(uri)
        if (size < 0) throw IOException("Could not determine the file size")
        if (outbound.size + inbound.size >= Proto.MAX_CONCURRENT_TRANSFERS) throw IOException("Too many active transfers")
        startSending(s, UUID.randomUUID(), purpose, name, size) {
            context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open the file")
        }
    }

    private fun queryMeta(uri: Uri): Pair<String, Long> {
        var name = "file"
        var size = -1L
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val si = c.getColumnIndex(OpenableColumns.SIZE)
                if (ni >= 0 && !c.isNull(ni)) name = c.getString(ni)
                if (si >= 0 && !c.isNull(si)) size = c.getLong(si)
            }
        }
        return Names.clean(name) to size
    }

    private fun startSending(s: Session, id: UUID, purpose: Int, name: String, size: Long, open: () -> InputStream) {
        val t = OutTransfer(id.toString(), s.peerId)
        outbound[t.id] = t
        val started = System.currentTimeMillis()
        emit(TransferProgress(t.id, s.peerId, s.name, name, size, 0, true, purpose, TransferState.WAITING, 0, started))
        launchSafe {
            var state = TransferState.FAILED
            try {
                s.io.write(Proto.FILE_OFFER, PayloadWriter().uuid(id).byte(purpose).str(name).long(size).build())
                val accepted = withTimeoutOrNull(120_000) { t.accepted.await() } ?: false
                if (t.cancelled) {
                    state = TransferState.CANCELLED
                } else if (!accepted) {
                    state = if (s.closed) TransferState.FAILED else TransferState.REJECTED
                } else {
                    var sent = 0L
                    var lastEmit = 0L
                    val meter = Meter()
                    val md = MessageDigest.getInstance("SHA-256")
                    val idBytes = uuidToBytes(id)
                    open().use { input ->
                        val buf = ByteArray(Proto.CHUNK)
                        while (!t.cancelled) {
                            val n = input.read(buf)
                            if (n < 0) break
                            md.update(buf, 0, n)
                            val payload = ByteArray(16 + n)
                            System.arraycopy(idBytes, 0, payload, 0, 16)
                            System.arraycopy(buf, 0, payload, 16, n)
                            s.io.write(Proto.FILE_CHUNK, payload)
                            sent += n
                            meter.update(sent)
                            val now = System.currentTimeMillis()
                            if (now - lastEmit > 250) {
                                lastEmit = now
                                emit(TransferProgress(t.id, s.peerId, s.name, name, size, sent, true, purpose, TransferState.RUNNING, meter.rate, started))
                            }
                        }
                    }
                    if (t.cancelled) {
                        state = TransferState.CANCELLED
                    } else if (sent != size) {
                        s.io.write(Proto.FILE_CANCEL, idBytes)
                        state = TransferState.FAILED
                    } else {
                        s.io.write(Proto.FILE_END, PayloadWriter().uuid(id).raw(md.digest()).build())
                        val ok = withTimeoutOrNull(60_000) { t.result.await() } ?: false
                        state = if (ok) TransferState.DONE else TransferState.FAILED
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("Transfer of $name failed: ${e.message}")
                state = if (t.cancelled) TransferState.CANCELLED else TransferState.FAILED
            } finally {
                withContext(NonCancellable) {
                    if (state == TransferState.FAILED) {
                        try {
                            s.io.write(Proto.FILE_CANCEL, uuidToBytes(id))
                        } catch (ignored: IOException) {
                        }
                    }
                    outbound.remove(t.id)
                    finishTransfer(t.id, s.peerId, name, size, true, purpose, state, null)
                }
            }
        }
    }

    private suspend fun onOffer(s: Session, f: Frame) {
        val r = PayloadReader(f.payload)
        val id = r.uuid()
        val purpose = r.byte()
        val name = Names.clean(r.str())
        val size = r.long()
        val key = id.toString()
        val busy = inbound.size + outbound.size >= Proto.MAX_CONCURRENT_TRANSFERS
        if (size < 0 || busy || inbound.containsKey(key)) {
            reply(s, Proto.FILE_REJECT, uuidToBytes(id))
            return
        }
        try {
            when (purpose) {
                Proto.PURPOSE_SHARE -> {
                    launchSafe { decideShare(s, id, name, size) }
                }
                Proto.PURPOSE_VAULT_UPLOAD -> {
                    if (vaultAuthorized(s.peerId) && hasRoom(size)) acceptIncoming(s, id, name, size, purpose)
                    else reply(s, Proto.FILE_REJECT, uuidToBytes(id))
                }
                Proto.PURPOSE_VAULT_DOWNLOAD -> {
                    if (pendingDownloads.remove(key) == s.peerId && hasRoom(size)) acceptIncoming(s, id, name, size, purpose)
                    else reply(s, Proto.FILE_REJECT, uuidToBytes(id))
                }
                else -> reply(s, Proto.FILE_REJECT, uuidToBytes(id))
            }
        } catch (e: IOException) {
            reply(s, Proto.FILE_REJECT, uuidToBytes(id))
        }
    }

    private suspend fun decideShare(s: Session, id: UUID, name: String, size: Long) {
        val offer = IncomingOffer(id.toString(), s.peerId, s.name, name, size)
        val decision = CompletableDeferred<Boolean>()
        offerWaits[offer.transferId] = decision
        _offers.update { it + offer }
        val accepted = try {
            withTimeoutOrNull(120_000) { decision.await() } ?: false
        } finally {
            offerWaits.remove(offer.transferId)
            _offers.update { list -> list.filterNot { it.transferId == offer.transferId } }
        }
        if (accepted && hasRoom(size) && !s.closed) {
            try {
                acceptIncoming(s, id, name, size, Proto.PURPOSE_SHARE)
            } catch (e: IOException) {
                reply(s, Proto.FILE_REJECT, uuidToBytes(id))
            }
        } else {
            reply(s, Proto.FILE_REJECT, uuidToBytes(id))
        }
    }

    private fun acceptIncoming(s: Session, id: UUID, name: String, size: Long, purpose: Int) {
        val key = id.toString()
        val file: File
        val out: OutputStream
        if (purpose == Proto.PURPOSE_VAULT_UPLOAD) {
            file = vault.fileFor(key)
            out = vault.openWrite(key)
        } else {
            file = File(receivedDir(), "$key.part")
            out = BufferedOutputStream(FileOutputStream(file))
        }
        val started = System.currentTimeMillis()
        inbound[key] = InTransfer(key, s.peerId, name, size, purpose, file, out, started)
        emit(TransferProgress(key, s.peerId, s.name, name, size, 0, false, purpose, TransferState.RUNNING, 0, started))
        reply(s, Proto.FILE_ACCEPT, uuidToBytes(id))
    }

    private suspend fun onChunk(s: Session, f: Frame) {
        if (f.payload.size <= 16) return
        val key = bytesToUuid(f.payload, 0).toString()
        val t = inbound[key] ?: return
        if (t.peerId != s.peerId) return
        val n = f.payload.size - 16
        if (t.received + n > t.size) {
            abortIncoming(s, t, TransferState.FAILED)
            return
        }
        try {
            t.out.write(f.payload, 16, n)
        } catch (e: IOException) {
            abortIncoming(s, t, TransferState.FAILED)
            return
        }
        t.md.update(f.payload, 16, n)
        t.received += n
        t.meter.update(t.received)
        val now = System.currentTimeMillis()
        if (now - t.lastEmit > 250) {
            t.lastEmit = now
            emit(TransferProgress(t.id, t.peerId, s.name, t.name, t.size, t.received, false, t.purpose, TransferState.RUNNING, t.meter.rate, t.startedAt))
        }
    }

    private suspend fun abortIncoming(s: Session, t: InTransfer, state: Int) {
        inbound.remove(t.id)
        t.abort()
        reply(s, Proto.FILE_CANCEL, uuidToBytes(UUID.fromString(t.id)))
        finishTransfer(t.id, t.peerId, t.name, t.size, false, t.purpose, state, null)
    }

    private suspend fun onEnd(s: Session, f: Frame) {
        val r = PayloadReader(f.payload)
        val id = r.uuid()
        val hash = r.raw(32)
        val t = inbound[id.toString()] ?: return
        if (t.peerId != s.peerId) return
        inbound.remove(t.id)
        var savedPath: String? = null
        var ok = false
        try {
            t.out.close()
            ok = t.received == t.size && MessageDigest.isEqual(t.md.digest(), hash)
            if (ok) savedPath = finalizeIncoming(t)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            log("Could not store ${t.name}: ${e.message}")
            ok = false
        }
        if (!ok) t.file.delete()
        reply(s, Proto.FILE_RESULT, PayloadWriter().uuid(id).byte(if (ok) 1 else 0).build())
        finishTransfer(t.id, t.peerId, t.name, t.size, false, t.purpose, if (ok) TransferState.DONE else TransferState.FAILED, savedPath)
        if (ok && t.purpose == Proto.PURPOSE_SHARE) notice("Received ${t.name}")
    }

    private suspend fun finalizeIncoming(t: InTransfer): String? {
        if (t.purpose == Proto.PURPOSE_VAULT_UPLOAD) {
            vault.register(t.id, t.name, t.size)
            return null
        }
        val dest = uniqueFile(receivedDir(), t.name)
        if (!t.file.renameTo(dest)) {
            t.file.copyTo(dest, overwrite = false)
            t.file.delete()
        }
        return dest.absolutePath
    }

    private fun uniqueFile(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val dot = name.lastIndexOf('.')
        val stem = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var i = 1
        while (candidate.exists()) {
            candidate = File(dir, "$stem ($i)$ext")
            i++
        }
        return candidate
    }

    private suspend fun onCancel(s: Session, f: Frame) {
        val id = PayloadReader(f.payload).uuid().toString()
        val out = outbound[id]
        if (out != null && out.peerId == s.peerId) {
            out.cancelled = true
            out.accepted.complete(false)
            out.result.complete(false)
        }
        val inc = inbound[id]
        if (inc != null && inc.peerId == s.peerId) {
            inbound.remove(id)
            inc.abort()
            finishTransfer(id, inc.peerId, inc.name, inc.size, false, inc.purpose, TransferState.CANCELLED, null)
        }
    }

    suspend fun cancelTransfer(id: String) = withContext(Dispatchers.IO) {
        val out = outbound[id]
        if (out != null) {
            out.cancelled = true
            out.accepted.complete(false)
            out.result.complete(false)
            active[out.peerId]?.let { runCatching { it.io.write(Proto.FILE_CANCEL, uuidToBytes(UUID.fromString(id))) } }
        }
        val inc = inbound.remove(id)
        if (inc != null) {
            inc.abort()
            active[inc.peerId]?.let { runCatching { it.io.write(Proto.FILE_CANCEL, uuidToBytes(UUID.fromString(id))) } }
            finishTransfer(id, inc.peerId, inc.name, inc.size, false, inc.purpose, TransferState.CANCELLED, null)
        }
    }

    private suspend fun failTransfersOf(s: Session) {
        for (t in outbound.values.filter { it.peerId == s.peerId }) {
            t.accepted.complete(false)
            t.result.complete(false)
        }
        for (t in inbound.values.filter { it.peerId == s.peerId }) {
            inbound.remove(t.id)
            t.abort()
            finishTransfer(t.id, t.peerId, t.name, t.size, false, t.purpose, TransferState.FAILED, null)
        }
    }

    // ---------------------------------------------------------------- GhostVault protocol

    private suspend fun vaultAuthorized(peerId: String): Boolean =
        settings.vaultHost.value && db.peerDao().get(peerId)?.vaultAccess == true

    private fun vaultError(s: Session, req: UUID, message: String) {
        reply(s, Proto.VAULT_ERROR, PayloadWriter().uuid(req).str(message).build())
    }

    private suspend fun onVaultList(s: Session, f: Frame) {
        val req = PayloadReader(f.payload).uuid()
        if (!vaultAuthorized(s.peerId)) {
            vaultError(s, req, "This device is not authorized to use the vault")
            return
        }
        val entries = PayloadWriter()
        var count = 0
        for (e in vault.dao.all()) {
            if (entries.size() > 100_000) break
            entries.str(e.name).long(e.size).long(e.createdAt)
            count++
        }
        val body = PayloadWriter()
            .uuid(req)
            .long(vault.dao.used())
            .long(vault.freeBytes())
            .int(count)
            .raw(entries.build())
            .build()
        reply(s, Proto.VAULT_LIST_RESP, body)
    }

    private suspend fun onVaultGet(s: Session, f: Frame) {
        val r = PayloadReader(f.payload)
        val req = r.uuid()
        val name = Names.clean(r.str())
        if (!vaultAuthorized(s.peerId)) {
            vaultError(s, req, "This device is not authorized to use the vault")
            return
        }
        val entry = vault.dao.byName(name)
        if (entry == null) {
            vaultError(s, req, "File not found")
            return
        }
        startSending(s, req, Proto.PURPOSE_VAULT_DOWNLOAD, entry.name, entry.size) { vault.openRead(entry.id) }
    }

    private suspend fun onVaultDelete(s: Session, f: Frame) {
        val r = PayloadReader(f.payload)
        val req = r.uuid()
        val name = Names.clean(r.str())
        if (!vaultAuthorized(s.peerId)) {
            vaultError(s, req, "This device is not authorized to use the vault")
            return
        }
        val entry = vault.dao.byName(name)
        if (entry == null) {
            vaultError(s, req, "File not found")
            return
        }
        vault.remove(entry.id)
        reply(s, Proto.VAULT_OK, PayloadWriter().uuid(req).build())
    }

    private fun onVaultResponse(s: Session, f: Frame) {
        val r = PayloadReader(f.payload)
        val req = r.uuid().toString()
        val waiter = pendingRequests[req]
        if (waiter != null) {
            waiter.complete(f)
        } else if (f.type == Proto.VAULT_ERROR && pendingDownloads.remove(req) != null) {
            notice(r.str())
        }
    }

    private fun requireSession(peerId: String): Session =
        active[peerId] ?: throw IOException("Device is not connected")

    private suspend fun request(peerId: String, type: Int, build: (UUID) -> ByteArray): Frame {
        val s = requireSession(peerId)
        val req = UUID.randomUUID()
        val waiter = CompletableDeferred<Frame>()
        pendingRequests[req.toString()] = waiter
        try {
            s.io.write(type, build(req))
            val frame = withTimeout(15_000) { waiter.await() }
            if (frame.type == Proto.VAULT_ERROR) {
                val r = PayloadReader(frame.payload)
                r.uuid()
                throw IOException(r.str())
            }
            return frame
        } finally {
            pendingRequests.remove(req.toString())
        }
    }

    suspend fun vaultList(peerId: String): VaultListing = withContext(Dispatchers.IO) {
        val frame = request(peerId, Proto.VAULT_LIST) { PayloadWriter().uuid(it).build() }
        val r = PayloadReader(frame.payload)
        r.uuid()
        val used = r.long()
        val free = r.long()
        val n = r.int()
        if (n !in 0..5000) throw IOException("Invalid listing")
        val entries = ArrayList<VaultEntry>(n)
        repeat(n) { entries.add(VaultEntry(r.str(), r.long(), r.long())) }
        VaultListing(peerId, entries, used, free)
    }

    suspend fun vaultDelete(peerId: String, name: String) = withContext(Dispatchers.IO) {
        request(peerId, Proto.VAULT_DELETE) { PayloadWriter().uuid(it).str(name).build() }
        Unit
    }

    suspend fun vaultUpload(peerId: String, uri: Uri) = withContext(Dispatchers.IO) {
        startUpload(peerId, uri, Proto.PURPOSE_VAULT_UPLOAD)
    }

    suspend fun vaultDownload(peerId: String, name: String) = withContext(Dispatchers.IO) {
        val s = requireSession(peerId)
        val req = UUID.randomUUID()
        pendingDownloads[req.toString()] = peerId
        try {
            s.io.write(Proto.VAULT_GET, PayloadWriter().uuid(req).str(name).build())
        } catch (e: IOException) {
            pendingDownloads.remove(req.toString())
            throw e
        }
        launchSafe {
            delay(60_000)
            pendingDownloads.remove(req.toString())
        }
        Unit
    }

    companion object {
        const val DEFAULT_PORT = 47474
        private const val INVITE_TTL_MS = 10 * 60 * 1000L
    }
}
