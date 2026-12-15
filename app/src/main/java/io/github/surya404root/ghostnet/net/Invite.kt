package io.github.surya404root.ghostnet.net

import io.github.surya404root.ghostnet.crypto.Codec
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Collections

class InviteException(message: String) : Exception(message)

/**
 * A pairing invitation. It only carries what a nearby device needs to find and authenticate
 * the inviter: its peer id (pinned during the TLS handshake), local addresses, port and a
 * one-time token. A QR code or link is not a network connection; both devices must reach each other.
 */
class Invite(
    val peerId: String,
    val name: String,
    val hosts: List<String>,
    val port: Int,
    val token: ByteArray,
    val expiresAtSec: Long
) {
    fun toLink(): String =
        "ghostnet://invite?v=1&id=$peerId&n=${Codec.b64url(name.toByteArray(Charsets.UTF_8))}" +
            "&h=${hosts.joinToString(",")}&p=$port&t=${Codec.b64url(token)}&e=$expiresAtSec"

    fun isExpired(nowMs: Long = System.currentTimeMillis()): Boolean = nowMs / 1000 > expiresAtSec

    companion object {
        private const val PREFIX = "ghostnet://invite?"

        fun parse(raw: String): Invite {
            val link = raw.trim()
            if (!link.startsWith(PREFIX)) throw InviteException("This is not a GhostNet invitation")
            val params = HashMap<String, String>()
            for (part in link.removePrefix(PREFIX).split('&')) {
                val i = part.indexOf('=')
                if (i <= 0) throw InviteException("Malformed invitation")
                params[part.substring(0, i)] = part.substring(i + 1)
            }
            if (params["v"] != "1") throw InviteException("Unsupported invitation version")
            val id = params["id"] ?: throw InviteException("Invitation has no device id")
            if (!Codec.isPeerId(id)) throw InviteException("Invitation has an invalid device id")
            try {
                val name = Names.display(String(Codec.fromB64url(params["n"] ?: ""), Charsets.UTF_8))
                val hosts = (params["h"] ?: "").split(',').filter { it.isNotEmpty() }
                if (hosts.isEmpty() || hosts.size > 4 || !hosts.all { NetUtil.isIpv4(it) }) {
                    throw InviteException("Invitation has no usable network address")
                }
                val port = params["p"]?.toIntOrNull() ?: throw InviteException("Invitation has no port")
                if (port !in 1..65535) throw InviteException("Invitation has an invalid port")
                val token = Codec.fromB64url(params["t"] ?: "")
                if (token.size != 16) throw InviteException("Invitation token is invalid")
                val exp = params["e"]?.toLongOrNull() ?: throw InviteException("Invitation has no expiry")
                return Invite(id, name, hosts, port, token, exp)
            } catch (e: IllegalArgumentException) {
                throw InviteException("Malformed invitation")
            }
        }
    }
}

object NetUtil {
    private val IPV4 = Regex("^(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)(\\.(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)){3}$")

    fun isIpv4(s: String): Boolean = IPV4.matches(s)

    /** Private IPv4 addresses of this device (Wi-Fi, hotspot, Ethernet). Empty when offline. */
    fun localIpv4(): List<String> {
        return try {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
            Collections.list(ifaces)
                .filter { it.isUp && !it.isLoopback }
                .flatMap { Collections.list(it.inetAddresses) }
                .filterIsInstance<Inet4Address>()
                .filter { it.isSiteLocalAddress }
                .mapNotNull { it.hostAddress }
                .distinct()
        } catch (e: Exception) {
            emptyList()
        }
    }
}
