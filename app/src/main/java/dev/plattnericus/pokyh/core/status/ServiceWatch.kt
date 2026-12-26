package dev.plattnericus.pokyh.core.status

import dev.plattnericus.pokyh.core.calm.Work
import android.os.SystemClock
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Asks a server that gave no answer until it gives one, and says that it is [back]: a page standing there with an
 * error loads by itself then. Before, nobody asked, and it said "not reachable" until someone pressed a button.
 */
@Singleton
class ServiceWatch @Inject constructor(
    client: OkHttpClient,
    private val health: ServiceHealth,
    private val network: NetworkMonitor,
) {
    // The answer itself reaches [ServiceHealth] through the interceptor, as every other one.
    private val http = client.newBuilder().cookieJar(CookieJar.NO_COOKIES).callTimeout(ANSWER_MS, TimeUnit.MILLISECONDS).build()

    private val _back = MutableSharedFlow<PokyhService>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val back: SharedFlow<PokyhService> = _back.asSharedFlow()

    /** Watches for as long as it is not cancelled; asks only while the app is on screen. */
    suspend fun run() {
        val watches = PokyhService.entries.associateWith { service ->
            Watch(network.online, SystemClock::elapsedRealtime, ::ask) { _back.emit(service) }
        }
        ProcessLifecycleOwner.get().repeatOnLifecycle(Lifecycle.State.STARTED) {
            watches.forEach { (service, watch) -> launch { watch.follow(health.lost.map { it[service] }) } }
        }
    }

    private suspend fun ask(address: HttpUrl) {
        withContext(Work.waiting) { runCatching { http.newCall(Request.Builder().url(address).head().build()).execute().close() } }
    }

    private companion object {
        const val ANSWER_MS = 10_000L
    }
}

/** How often a server that is away is asked, and how long its return is kept back when it was told a moment ago. */
internal data class Pace(val first: Long = 2_000, val most: Long = 30_000, val quiet: Long = 5_000, val quietest: Long = 30_000, val forgets: Long = 5 * 60_000)

/** One server: [ask]ed while its address is lost, [tell]s when it answers again. */
internal class Watch(
    private val online: StateFlow<Boolean>,
    private val now: () -> Long,
    private val ask: suspend (HttpUrl) -> Unit,
    private val pace: Pace = Pace(),
    private val tell: suspend () -> Unit,
) {
    private var away = false
    private var toldAt: Long? = null
    private var quiet = 0L

    suspend fun follow(lost: Flow<HttpUrl?>) = lost.distinctUntilChanged().collectLatest { address ->
        if (address != null) {
            away = true
            askUntilCancelled(address)
        } else if (away) {
            // One request that always fails beside others that work would have its page load for ever:
            // told again and again, it is told less often.
            val last = toldAt
            if (last != null) delay(last + quiet - now())
            quiet = if (last != null && now() - last < pace.forgets) (quiet * 2).coerceAtMost(pace.quietest) else pace.quiet
            toldAt = now()
            away = false
            tell()
        }
    }

    private suspend fun askUntilCancelled(address: HttpUrl) {
        var wait = pace.first
        while (true) {
            // A network again: asked at once.
            val connected = withTimeoutOrNull(wait) { online.drop(1).first { it } } != null
            online.first { it }
            wait = if (connected) pace.first else (wait * 2).coerceAtMost(pace.most)
            ask(address)
        }
    }
}
