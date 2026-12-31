package dev.plattnericus.pokyh.core.images

import coil3.decode.BlackholeDecoder
import coil3.request.CachePolicy
import android.net.ConnectivityManager
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CoroutineScope
import dev.plattnericus.pokyh.core.diagnostics.CrashLog
import dev.plattnericus.pokyh.core.calm.Work
import dev.plattnericus.pokyh.core.calm.Calm
import android.content.Context
import coil3.SingletonImageLoader
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Warms Coil's disk cache for images a screen the user has not opened yet is going to need.
 *
 * **Why bother:** every one of these images is served over the network on first sight, and the
 * two places they show up — the Mensa strip and a lesson's detail sheet — are exactly the places
 * that get opened on a school Wi-Fi that has just dropped, or on the walk in with no signal at
 * all. Fetching them while Home is on screen and the connection is still good means the picture
 * is already on the disk when it is needed, and it is there offline afterwards.
 *
 * **Deduplicated for the life of the process.** Coil would short-circuit a repeat request on its
 * own, but Home reloads on every tab return and each reload would otherwise enqueue the whole
 * strip again — dozens of no-op requests competing with whatever the visible screen is loading.
 *
 * **One after the other, while nothing moves.** All at once they were in the way of the first page they
 * were fetched on: thirty photos to unpack and to hand to the graphics chip as the app opened.
 *
 * Failures are silent by construction: nothing is waiting on these, and an image that does not
 * arrive simply falls back to the monogram or placeholder it would have shown anyway.
 */
@Singleton
class ImagePrefetcher @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    private val requested = mutableSetOf<String>()
    private val queue = Channel<ImageRequest>(Channel.UNLIMITED)

    init {
        CoroutineScope(SupervisorJob() + Work.waiting + CrashLog.background).launch {
            for (first in queue) {
                Calm.awaitLong()
                var next: ImageRequest? = first
                while (next != null) {
                    Calm.awaitLong(quiet = 80)
                    SingletonImageLoader.get(context).execute(next)
                    next = queue.tryReceive().getOrNull()
                }
            }
        }
    }

    /**
     * Queue [urls] for download into the image cache.
     *
     * [headers] carries the POKYH API key for backend-served images (subject headers), which the
     * route rejects the request without.
     *
     * [large]: only onto the disk. Unpacked, a photo as wide as the screen takes megabytes, and a week
     * of them would push everything else out of the memory. Not over a connection paid by the megabyte:
     * there a page shows its small copy until the large one is in.
     */
    fun prefetch(urls: List<String>, headers: Pair<String, String>? = null, large: Boolean = false) {
        if (large && context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered != false) return
        val fresh = synchronized(requested) {
            urls.filter { it.isNotBlank() && requested.add(it) }
        }
        if (fresh.isEmpty()) return
        fresh.forEach { url ->
            val request = ImageRequest.Builder(context)
                .data(url)
                .apply {
                    if (large) {
                        decoderFactory(BlackholeDecoder.Factory())
                        // What that decoder gives back is empty. In the memory it would be taken for the photo.
                        memoryCachePolicy(CachePolicy.DISABLED)
                    }
                    if (headers != null) {
                        httpHeaders(NetworkHeaders.Builder().add(headers.first, headers.second).build())
                    }
                }
                .build()
            queue.trySend(request)
        }
    }

    /** [urls] into the memory now, all at once: for the page that is about to be seen. Returns when they are in, or won't come. */
    suspend fun read(urls: List<String>) = coroutineScope {
        urls.filter { it.isNotBlank() }.distinct().forEach { url ->
            launch { SingletonImageLoader.get(context).execute(ImageRequest.Builder(context).data(url).build()) }
        }
    }

    /** Sign-out: the next account's images are not this one's, and nothing cached should be
     * treated as already requested. */
    fun reset() {
        synchronized(requested) { requested.clear() }
    }
}
