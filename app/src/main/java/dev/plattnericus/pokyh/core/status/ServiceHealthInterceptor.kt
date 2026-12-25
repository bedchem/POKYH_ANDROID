package dev.plattnericus.pokyh.core.status

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import dev.plattnericus.pokyh.data.network.Config
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Turns every request the app makes into a reachability observation for [ServiceHealth].
 *
 * It sits on the single shared `OkHttpClient`, which is the point: the alternative is reporting
 * from each client method, and there are dozens of those across WebUntis and the POKYH backend.
 * One of them forgetting would leave the banner claiming a server is fine while the screen in
 * front of the user is empty.
 *
 * **A 5xx counts as down, a 4xx does not.** "Unreachable" here means *this server cannot serve
 * you right now* — a 500 or a 503 qualifies even though the socket opened, while a 401 or a 404
 * is the server working correctly and saying no, and flagging those would light the banner every
 * time a session expires or a subject has no image.
 *
 * **A cancelled call is not an observation at all.** Leaving a screen, pulling to refresh twice or
 * closing a live-update stream cancels its requests, and OkHttp reports that as an IOException
 * ("Canceled"). Counting those made two quick screen changes enough to declare WebUntis down on a
 * perfectly good connection.
 */
@Singleton
class ServiceHealthInterceptor @Inject constructor(
    private val health: ServiceHealth,
    private val network: NetworkMonitor,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val service = serviceFor(chain.request().url.host)
            ?: return chain.proceed(chain.request())
        val started = System.nanoTime()
        try {
            val response = chain.proceed(chain.request())
            // Any HTTP answer, even an error page, means the phone itself is online.
            network.reportReachable()
            if (response.code >= 500) {
                health.reportDown(service, dev.plattnericus.pokyh.core.i18n.I18n.s.system.serverError(response.code))
                // What stands before the server answers for it: it is not there. A 500 comes from the server itself.
                if (response.code in 502..504 || response.code in 520..530) health.reportLost(service, homeOf(service, chain.request().url))
            } else {
                health.reportOk(service)
            }
            return response
        } catch (e: IOException) {
            val cancelled = chain.call().isCanceled()
            // A call that ran out of its time is cancelled too, by OkHttp.
            val limit = chain.call().timeout().timeoutNanos()
            val ranOut = cancelled && limit > 0 && System.nanoTime() - started >= limit / 10 * 9
            if (!cancelled || ranOut) health.reportLost(service, homeOf(service, chain.request().url))
            // Cancelled, or failed because the phone has no network (or Android is still blocking
            // it right after a return from the background): not the server's fault.
            if (!cancelled && network.failureMeansServerDown()) health.reportDown(service, describe(e))
            throw e
        }
    }

    private fun serviceFor(host: String): PokyhService? = when (host) {
        untisHost -> PokyhService.UNTIS
        backendHost -> PokyhService.BACKEND
        // Every school's WebUntis server, not only the default one's.
        else -> if (host.endsWith(".webuntis.com")) PokyhService.UNTIS else null
    }

    /** The smallest page of a server: whether it answers at all. */
    private fun homeOf(service: PokyhService, url: HttpUrl): HttpUrl =
        if (service == PokyhService.BACKEND) (Config.backendURL + "/health").toHttpUrl()
        else url.newBuilder().encodedPath("/WebUntis/").query(null).fragment(null).build()

    private fun describe(e: IOException): String = when (e) {
        is UnknownHostException -> dev.plattnericus.pokyh.core.i18n.I18n.s.system.noConn
        is SocketTimeoutException -> dev.plattnericus.pokyh.core.i18n.I18n.s.system.timeout
        else -> e.message?.takeIf { it.isNotBlank() } ?: dev.plattnericus.pokyh.core.i18n.I18n.s.system.notReachable
    }

    private val untisHost: String? by lazy { Config.untisBase.toHttpUrlOrNull()?.host }
    private val backendHost: String? by lazy { Config.backendURL.toHttpUrlOrNull()?.host }
}
