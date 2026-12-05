package dev.plattnericus.pokyh.ui.recap

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import coil3.SingletonImageLoader
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import dev.plattnericus.pokyh.data.model.UserSession
import dev.plattnericus.pokyh.data.storage.ImageDiskCache
import dev.plattnericus.pokyh.ui.components.UntisImageAuth
import dev.plattnericus.pokyh.ui.components.avatarCacheKey
import dev.plattnericus.pokyh.ui.components.resolveUntisImageUrl
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// The face on the school type card (RecapTypeCard.kt), as the website's cardFace.ts: the account's
// own WebUntis picture, the one the avatar shows. The copy the avatar keeps on the device is used
// first; without one it is loaded once with the WebUntis session's headers, as the avatar loads it,
// and kept the same way. Decoded ahead, so the card never waits for it while it turns. Without a
// picture (none at WebUntis, not a WebUntis account, offline with no copy) the card shows the
// first name instead.

/** Who the card shows: the first name (shown when there is no picture) and the picture; [ready] once it is known. */
internal data class CardFace(val name: String, val picture: Bitmap?, val ready: Boolean)

/** The face for every card in the story (provided once by the story, read by each card). */
internal val LocalCardFace = compositionLocalOf { CardFace("", null, true) }

/** Pictures already decoded in this run, by account. */
private val decoded = HashMap<String, Bitmap>()

@Composable
internal fun rememberCardFace(session: UserSession?, firstName: String): CardFace {
    val context = LocalContext.current.applicationContext
    val known = session?.let { synchronized(decoded) { decoded[it.username] } }
    val face by produceState(
        CardFace(firstName, known, known != null || session == null || !session.hasUntis),
        session?.username, session?.imageUrl,
    ) {
        val s = session
        value = if (s == null || !s.hasUntis) CardFace(firstName, null, true) else CardFace(firstName, loadCardPicture(context, s), true)
    }
    return face.copy(name = firstName)
}

private suspend fun loadCardPicture(context: Context, s: UserSession): Bitmap? {
    synchronized(decoded) { decoded[s.username] }?.let { return it }
    val cache = ImageDiskCache(context)
    val key = avatarCacheKey(s.username)
    val bitmap = runCatching { cache.get(key)?.let { BitmapFactory.decodeByteArray(it, 0, it.size) } }.getOrNull()
        ?: runCatching { live(context, s, cache, key) }.getOrNull()
        ?: return null
    synchronized(decoded) { decoded[s.username] = bitmap }
    return bitmap
}

private suspend fun live(context: Context, s: UserSession, cache: ImageDiskCache, key: String): Bitmap? {
    val auth = UntisImageAuth.of(s) ?: return null
    val url = resolveUntisImageUrl(s.imageUrl, auth.school) ?: return null
    val request = ImageRequest.Builder(context)
        .data(url)
        // Software, so it can be drawn into the card and kept on the disk.
        .allowHardware(false)
        .httpHeaders(
            NetworkHeaders.Builder()
                .set("Cookie", "JSESSIONID=${auth.sessionId}; schoolname=\"${auth.school.cookie}\"")
                .apply { if (auth.bearerToken.isNotEmpty()) set("Authorization", "Bearer ${auth.bearerToken}") }
                .build(),
        )
        .build()
    val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult ?: return null
    val bitmap = result.image.toBitmap()
    withContext(Dispatchers.Default) {
        val out = ByteArrayOutputStream()
        if (bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) cache.put(key, out.toByteArray())
    }
    return bitmap
}
