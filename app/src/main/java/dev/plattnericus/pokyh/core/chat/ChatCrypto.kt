package dev.plattnericus.pokyh.core.chat

import com.google.crypto.tink.subtle.X25519
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.Serializable

/**
 * End-to-end encryption of the Mensa request conversations, the same format as iOS
 * (PokyhCore/Chat/ChatCrypto.swift), the website and the admin panel: every device has an X25519
 * key pair whose private key stays on it; a conversation has one AES-256-GCM key, wrapped for each
 * device. The server sees public keys, wrapped keys and encrypted text only.
 *
 *     wrap:    kek = HKDF-SHA256(X25519(ephemeral, device), salt = epk || devicePub,
 *                                info = "pokyh mensa chat key v1|<thread>")
 *              c   = AES-256-GCM(kek, n, key, aad = "pokyh mensa chat key v1|<thread>|<device>")
 *     message: c   = AES-256-GCM(key, n, text, aad = "pokyh mensa chat v1|<thread>|<message>|<side>")
 *
 * X25519 comes from Tink: Android itself has it only from version 13 on.
 */
object ChatCrypto {
    @Serializable
    data class WrappedKey(val v: Int, val epk: String, val n: String, val c: String)

    @Serializable
    data class Sealed(val v: Int, val n: String, val c: String)

    enum class Side(val wire: String) { User("user"), Admin("admin") }

    /** Something that isn't what it should be: another format, another conversation, or changed on the way. */
    class Failure(message: String) : GeneralSecurityException(message)

    private const val KEY_INFO = "pokyh mensa chat key v1"
    private const val MESSAGE_INFO = "pokyh mensa chat v1"
    private const val KEY_BYTES = 32
    private const val NONCE_BYTES = 12
    private const val TAG_BYTES = 16
    private const val VERSION = 1

    private val random = SecureRandom()

    private fun randomBytes(count: Int) = ByteArray(count).also(random::nextBytes)

    fun newConversationKey(): ByteArray = randomBytes(KEY_BYTES)

    fun newPrivateKey(): ByteArray = X25519.generatePrivateKey()

    fun publicKeyOf(privateKey: ByteArray): String = encode(X25519.publicFromPrivate(privateKey))

    private fun encode(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

    private fun decode(text: String): ByteArray = try {
        Base64.getDecoder().decode(text)
    } catch (_: IllegalArgumentException) {
        throw Failure("not base64")
    }

    private fun publicKey(base64: String): ByteArray =
        decode(base64).also { if (it.size != KEY_BYTES) throw Failure("not a public key") }

    private fun keyEncryptionKey(own: ByteArray, other: ByteArray, epk: ByteArray, devicePublic: ByteArray, thread: String): ByteArray =
        hkdf(X25519.computeSharedSecret(own, other), salt = epk + devicePublic, info = "$KEY_INFO|$thread".toByteArray())

    /** HKDF-SHA256 for one block, which is all a 32-byte key takes (RFC 5869). */
    private fun hkdf(secret: ByteArray, salt: ByteArray, info: ByteArray): ByteArray {
        fun mac(key: ByteArray, data: ByteArray) = Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(key, "HmacSHA256"))
            doFinal(data)
        }
        return mac(mac(salt, secret), info + 1)
    }

    private fun aes(mode: Int, key: ByteArray, nonce: ByteArray, data: ByteArray, aad: String): ByteArray =
        Cipher.getInstance("AES/GCM/NoPadding").run {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BYTES * 8, nonce))
            updateAAD(aad.toByteArray())
            doFinal(data)
        }

    /** The conversation key, wrapped for one device. [ephemeral] and [nonce] are given by tests only. */
    fun wrap(
        key: ByteArray,
        thread: String,
        deviceId: String,
        devicePublicKey: String,
        ephemeral: ByteArray = X25519.generatePrivateKey(),
        nonce: ByteArray = randomBytes(NONCE_BYTES),
    ): WrappedKey {
        val device = publicKey(devicePublicKey)
        val epk = X25519.publicFromPrivate(ephemeral)
        val kek = keyEncryptionKey(ephemeral, device, epk, device, thread)
        return WrappedKey(VERSION, encode(epk), encode(nonce), encode(aes(Cipher.ENCRYPT_MODE, kek, nonce, key, "$KEY_INFO|$thread|$deviceId")))
    }

    /**
     * The conversation key from its wrap for this device; throws when it is for another device,
     * another conversation, or was changed.
     */
    fun unwrap(wrapped: WrappedKey, thread: String, deviceId: String, privateKey: ByteArray): ByteArray {
        val c = decode(wrapped.c)
        if (wrapped.v != VERSION || c.size <= TAG_BYTES) throw Failure("unknown format")
        val epk = publicKey(wrapped.epk)
        val kek = keyEncryptionKey(privateKey, epk, epk, X25519.publicFromPrivate(privateKey), thread)
        val key = aes(Cipher.DECRYPT_MODE, kek, nonce(wrapped.n), c, "$KEY_INFO|$thread|$deviceId")
        if (key.size != KEY_BYTES) throw Failure("not a conversation key")
        return key
    }

    private fun nonce(base64: String): ByteArray = decode(base64).also { if (it.size != NONCE_BYTES) throw Failure("not a nonce") }

    private fun aad(thread: String, message: String, side: Side) = "$MESSAGE_INFO|$thread|$message|${side.wire}"

    /** A message's text, encrypted and bound to its conversation, id and side. */
    fun seal(text: String, key: ByteArray, thread: String, message: String, side: Side, nonce: ByteArray = randomBytes(NONCE_BYTES)): Sealed =
        Sealed(VERSION, encode(nonce), encode(aes(Cipher.ENCRYPT_MODE, key, nonce, text.toByteArray(), aad(thread, message, side))))

    /** The text of a message; throws when it was changed, moved, or is of another conversation. */
    fun open(sealed: Sealed, key: ByteArray, thread: String, message: String, side: Side): String {
        val c = decode(sealed.c)
        if (sealed.v != VERSION || c.size < TAG_BYTES) throw Failure("unknown format")
        return aes(Cipher.DECRYPT_MODE, key, nonce(sealed.n), c, aad(thread, message, side)).toString(Charsets.UTF_8)
    }
}
