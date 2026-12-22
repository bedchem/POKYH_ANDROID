package dev.plattnericus.pokyh.data.storage

import dev.plattnericus.pokyh.core.chat.ChatCrypto
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** This device's key pair for an account's encrypted conversations. */
class ChatDevice(val id: String, val privateKey: ByteArray) {
    val publicKey: String = ChatCrypto.publicKeyOf(privateKey)
}

/**
 * Makes it the first time and keeps it encrypted by the Android Keystore, on this device only
 * ([SecureCredentialStore]). Signing out removes it; a later sign-in is a new device, which gets
 * the history from another one.
 */
@Singleton
class ChatKeyStore @Inject constructor(private val store: SecureCredentialStore) {
    private val making = Mutex()

    private fun name(username: String) = "chat:${username.lowercase()}"

    suspend fun of(username: String): ChatDevice = making.withLock {
        store.secret(name(username))?.let { stored ->
            if (stored.size > PRIVATE_BYTES) {
                return ChatDevice(stored.copyOfRange(PRIVATE_BYTES, stored.size).toString(Charsets.UTF_8), stored.copyOf(PRIVATE_BYTES))
            }
        }
        val made = ChatDevice(UUID.randomUUID().toString(), ChatCrypto.newPrivateKey())
        store.saveSecret(name(username), made.privateKey + made.id.toByteArray())
        made
    }

    suspend fun forget(username: String) = store.deleteSecret(name(username))

    private companion object {
        const val PRIVATE_BYTES = 32
    }
}
