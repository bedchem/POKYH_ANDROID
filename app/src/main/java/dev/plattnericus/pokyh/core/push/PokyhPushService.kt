package dev.plattnericus.pokyh.core.push

import android.util.Log
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import org.unifiedpush.android.connector.FailedReason
import org.unifiedpush.android.connector.PushService
import org.unifiedpush.android.connector.data.PushEndpoint
import org.unifiedpush.android.connector.data.PushMessage

/**
 * Where the pushes come in; the system starts the app for it when it is closed. An "instance" is an
 * account (its name in lower case): each has its own address.
 */
@AndroidEntryPoint
class PokyhPushService : PushService() {
    @Inject lateinit var registrar: PushRegistrar
    @Inject lateinit var inbox: PushInbox

    override fun onNewEndpoint(endpoint: PushEndpoint, instance: String) = registrar.arrived(endpoint, instance)

    /** One that can't be decrypted isn't the server's, or was made for keys this phone no longer has. */
    override fun onMessage(message: PushMessage, instance: String) {
        Log.i(TAG, if (message.decrypted) "Push arrived" else "Push arrived, not readable")
        if (message.decrypted) inbox.received(message.content, instance)
    }

    /** No Google account, no network …: the app goes on looking by itself and asks again with the next start. */
    override fun onRegistrationFailed(reason: FailedReason, instance: String) {
        Log.w(TAG, "Push address refused: $reason")
    }

    override fun onUnregistered(instance: String) = registrar.gone(instance)

    private companion object {
        const val TAG = "POKYH"
    }
}
