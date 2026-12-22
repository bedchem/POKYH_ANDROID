package dev.plattnericus.pokyh.data.model

import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.core.i18n.Lang
import dev.plattnericus.pokyh.core.i18n.stringsFor

/** Mirrors `Models.swift`'s `AppError` — a typed exception carrying a backend/domain message. */
class AppError(
    message: String,
    val isSessionExpired: Boolean = false,
    /**
     * This started life as an [java.io.IOException] — the network was unreachable, not the
     * request wrong.
     *
     * **Losing that fact is what broke offline sign-in.** The clients translate connection
     * failures into an `AppError` with a readable German message, and every caller that wanted
     * to know "was this the network?" was testing `is IOException`, which by then was false. So
     * `AppState.performLogin` treated an unreachable WebUntis as a credentials-style failure,
     * refused to fall back to the stored session, and left a saved account unable to sign in
     * offline — while showing it the words "Keine Verbindung".
     */
    val isNetwork: Boolean = false,
    /** The HTTP status when the server answered with an error, so a caller can tell "try again
     * later" (5xx, 401, 429) from "this request is wrong". */
    val httpCode: Int? = null,
    /** WebUntis itself failed: it answered with an error of its own, or with nothing readable. */
    val untisFault: Boolean = false,
    /** The sign-in itself was turned down: trying the same password again cannot work. */
    val refusal: Refusal? = null,
    /** The backend's machine-readable reason, where it gives one. */
    val code: String? = null,
) : Exception(message) {
    enum class Refusal { WrongCredentials, SignedOutElsewhere }

    companion object {
        val sessionExpired = AppError("session_expired", isSessionExpired = true)
        fun noConnection(message: String = I18n.s.common.noConnection) = AppError(message, isNetwork = true)

        /**
         * Signed in offline, and this piece of data was never stored on the device.
         *
         * Thrown instead of answering with an empty list: an empty answer can't be told apart
         * from "the server says there is nothing", which is how an offline session showed
         * "Ferien" in the timetable and "Noch keine Noten" for past years — and it got written
         * over the cached copy that would otherwise have been shown.
         */
        val offlineNotSaved: AppError get() = AppError(I18n.s.common.offlineNotSaved, isNetwork = true)

        /** Whether [message] is the "offline and not stored" text, in whichever language it was made. */
        fun isOfflineNotSaved(message: String?): Boolean =
            message != null && Lang.entries.any { stringsFor(it).common.offlineNotSaved == message }
    }
}
