package dev.plattnericus.pokyh.core.biometric

import android.content.Context
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/**
 * Was der Prompt akzeptieren darf.
 *
 * Der Geräte-Code (PIN/Muster/Passwort) darf erst ab API 30 mit Biometrie kombiniert werden —
 * auf 28/29 lehnt `PromptInfo` die Kombination ab, darunter gibt es ihn gar nicht. Ältere Geräte
 * bekommen deshalb nur Biometrie (plus eigenen Abbrechen-Button, siehe unten).
 *
 * `BIOMETRIC_WEAK` statt `STRONG`, weil hier kein Schlüssel an die Authentifizierung gebunden ist
 * (siehe [dev.plattnericus.pokyh.data.storage.SecureCredentialStore]): der Prompt ist ein
 * App-Gate, kein Krypto-Gate — und Gesichtsentsperrung gilt auf vielen Geräten als „weak".
 */
private val allowedAuthenticators: Int =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) BIOMETRIC_WEAK or DEVICE_CREDENTIAL else BIOMETRIC_WEAK

/** Ob das Gerät den Entsperr-Prompt überhaupt anzeigen kann — eine Definition für UI und
 * ViewModel, damit nie die eine Stelle prüft, was die andere gar nicht anfordert. */
fun biometricUnlockAvailable(context: Context): Boolean =
    // Some phones' biometric service throws instead of answering: then there is no prompt to offer.
    runCatching { BiometricManager.from(context).canAuthenticate(allowedAuthenticators) == BiometricManager.BIOMETRIC_SUCCESS }.getOrDefault(false)

/**
 * Dünner Wrapper um `androidx.biometric.BiometricPrompt` — Android-Pendant zu iOS' `Biometric`
 * enum (Security.swift), das `LAContext`/Face ID/Touch ID kapselt.
 *
 * Erlaubt sowohl Biometrie als auch Geräte-Code (PIN/Muster/Passwort) als Fallback, analog zu
 * iOS' `.deviceOwnerAuthentication`-Policy — soweit die API-Version das hergibt.
 *
 * Braucht zwingend eine [FragmentActivity]: `BiometricPrompt` hängt sich als Fragment in deren
 * FragmentManager. Genau daran scheiterte der Fingerabdruck früher lautlos.
 */
class BiometricAuthenticator(private val activity: FragmentActivity) {

    fun canAuthenticate(): Boolean = biometricUnlockAvailable(activity)

    fun authenticate(
        title: String,
        subtitle: String,
        /** The prompt's own cancel button, where it needs one (no device code before Android 11). */
        cancelLabel: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit,
        onFailed: () -> Unit,
        /** The prompt went away without a verdict — dismissed, timed out, or cancelled by the
         * system (app backgrounded, a second prompt replacing the first). Not a wrong finger. */
        onCancel: () -> Unit = {},
    ) {
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(allowedAuthenticators)
            .apply {
                // Without the device code PromptInfo needs its own cancel button, or `build()` throws.
                if (allowedAuthenticators and DEVICE_CREDENTIAL == 0) setNegativeButtonText(cancelLabel)
            }

        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                when (errorCode) {
                    BiometricPrompt.ERROR_USER_CANCELED,
                    BiometricPrompt.ERROR_NEGATIVE_BUTTON,
                    BiometricPrompt.ERROR_CANCELED,
                    BiometricPrompt.ERROR_TIMEOUT,
                    -> onCancel()
                    else -> onError(errString.toString())
                }
            }

            override fun onAuthenticationFailed() {
                onFailed()
            }
        }

        // The prompt opens right at start. Should a phone's biometric stack throw on the way (the
        // prompt is a fragment on top of the system's own dialog), the lock screen shows the error
        // and the way in with the password instead of the app closing at every start.
        try {
            BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), callback).authenticate(promptInfo.build())
        } catch (e: RuntimeException) {
            android.util.Log.e("POKYH", "Biometric prompt failed", e)
            onError("")
        }
    }
}
