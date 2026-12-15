package io.github.surya404root.ghostnet.crypto

import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.math.BigInteger
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * A device identity: an ECDSA P-256 key pair plus a self-signed X.509 certificate.
 * The peer id is the SHA-256 of the certificate's public key (hex, 64 chars).
 */
class LocalIdentity(val privateKey: PrivateKey, val certificate: X509Certificate) {
    val peerId: String = IdentityCrypto.peerIdOf(certificate)
}

object IdentityCrypto {
    private const val DAY_MS = 24L * 60 * 60 * 1000
    const val DEFAULT_ITERATIONS = 210_000
    private val BACKUP_MAGIC = "GNID".toByteArray(Charsets.US_ASCII) + byteArrayOf(1)
    private val random = SecureRandom()

    fun generate(): LocalIdentity {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"), random)
        val kp = kpg.generateKeyPair()
        val now = System.currentTimeMillis()
        val subject = X500Name("CN=ghostnet")
        val serial = BigInteger(63, random).add(BigInteger.ONE)
        val builder = JcaX509v3CertificateBuilder(
            subject, serial, Date(now - DAY_MS), Date(now + 20L * 365 * DAY_MS), subject, kp.public
        )
        val signer = JcaContentSignerBuilder("SHA256withECDSA").build(kp.private)
        val cert = JcaX509CertificateConverter().getCertificate(builder.build(signer))
        return LocalIdentity(kp.private, cert)
    }

    fun peerIdOf(cert: X509Certificate): String =
        Codec.toHex(MessageDigest.getInstance("SHA-256").digest(cert.publicKey.encoded))

    fun encode(id: LocalIdentity): ByteArray {
        val bo = ByteArrayOutputStream()
        DataOutputStream(bo).use { out ->
            out.writeInt(1)
            val key = id.privateKey.encoded
            out.writeInt(key.size)
            out.write(key)
            val cert = id.certificate.encoded
            out.writeInt(cert.size)
            out.write(cert)
        }
        return bo.toByteArray()
    }

    fun decode(bytes: ByteArray): LocalIdentity {
        return DataInputStream(ByteArrayInputStream(bytes)).use { din ->
            if (din.readInt() != 1) throw IOException("unsupported identity format")
            val keyLen = din.readInt()
            if (keyLen !in 1..4096) throw IOException("corrupt identity")
            val key = ByteArray(keyLen)
            din.readFully(key)
            val certLen = din.readInt()
            if (certLen !in 1..8192) throw IOException("corrupt identity")
            val cert = ByteArray(certLen)
            din.readFully(cert)
            try {
                val pk = KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(key))
                val x509 = CertificateFactory.getInstance("X.509")
                    .generateCertificate(ByteArrayInputStream(cert)) as X509Certificate
                LocalIdentity(pk, x509)
            } catch (e: GeneralSecurityException) {
                throw IOException("corrupt identity", e)
            }
        }
    }

    /** Passphrase-protected identity backup (PBKDF2-HMAC-SHA256 + AES-256-GCM). */
    fun exportBackup(
        identity: LocalIdentity,
        passphrase: CharArray,
        iterations: Int = DEFAULT_ITERATIONS
    ): ByteArray {
        require(passphrase.isNotEmpty()) { "passphrase required" }
        val salt = ByteArray(16).also { random.nextBytes(it) }
        val iv = ByteArray(12).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, deriveKey(passphrase, salt, iterations), GCMParameterSpec(128, iv))
        cipher.updateAAD(BACKUP_MAGIC)
        val ct = cipher.doFinal(encode(identity))
        val bo = ByteArrayOutputStream()
        DataOutputStream(bo).use { out ->
            out.write(BACKUP_MAGIC)
            out.writeInt(iterations)
            out.write(salt)
            out.write(iv)
            out.write(ct)
        }
        return bo.toByteArray()
    }

    fun importBackup(data: ByteArray, passphrase: CharArray): LocalIdentity {
        return DataInputStream(ByteArrayInputStream(data)).use { din ->
            val magic = ByteArray(BACKUP_MAGIC.size)
            din.readFully(magic)
            if (!magic.contentEquals(BACKUP_MAGIC)) throw IOException("Not a GhostNet identity backup")
            val iterations = din.readInt()
            if (iterations !in 1000..2_000_000) throw IOException("Unsupported backup parameters")
            val salt = ByteArray(16)
            din.readFully(salt)
            val iv = ByteArray(12)
            din.readFully(iv)
            val ct = din.readBytes()
            try {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, deriveKey(passphrase, salt, iterations), GCMParameterSpec(128, iv))
                cipher.updateAAD(BACKUP_MAGIC)
                decode(cipher.doFinal(ct))
            } catch (e: GeneralSecurityException) {
                throw IOException("Wrong passphrase or damaged backup", e)
            }
        }
    }

    private fun deriveKey(passphrase: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(passphrase, salt, iterations, 256)
        try {
            val raw = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            return SecretKeySpec(raw, "AES")
        } finally {
            spec.clearPassword()
        }
    }
}
