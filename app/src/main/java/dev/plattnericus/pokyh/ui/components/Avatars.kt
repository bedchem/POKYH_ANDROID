package dev.plattnericus.pokyh.ui.components

import kotlinx.coroutines.delay
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import dev.plattnericus.pokyh.core.calm.Work
import dev.plattnericus.pokyh.core.calm.Calm
import dev.plattnericus.pokyh.core.calm.HoldOpening
import coil3.decode.DataSource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import android.graphics.Bitmap
import dev.plattnericus.pokyh.data.storage.ImageDiskCache
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.launch
import dev.plattnericus.pokyh.data.model.UserSession
import dev.plattnericus.pokyh.ui.theme.PokyhFontFamily
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import dev.plattnericus.pokyh.ui.theme.senderColor
import java.net.URI

/**
 * The initial-letter avatar: a flat disc in the name's own [senderColor] with its first letter.
 *
 * Flat, not a gradient. The color is already doing the identifying work, and a gradient on a
 * 34dp disc reads as noise next to the rest of the app's flat fills — it was also the only
 * gradient in the UI outside the Mensa image placeholder.
 */
@Composable
fun InitialAvatar(
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    color: Color = senderColor(name),
    /** Set for the account's own picture: the web's two letters in this colour, on a pale [color]. */
    ink: Color? = null,
) {
    Box(
        modifier = modifier.size(size).background(color, PokyhShapes.pill),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (ink != null) initialsOf(name) else name.trim().take(1).uppercase().ifEmpty { "?" },
            color = ink ?: Color.White,
            fontFamily = PokyhFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = (size.value * if (ink != null) 0.34f else 0.40f).sp,
        )
    }
}

/**
 * The credentials a WebUntis-hosted image request has to carry. Same pair every WebUntis call in
 * [dev.plattnericus.pokyh.data.untis.UntisClient] sends.
 */
data class UntisImageAuth(val sessionId: String, val bearerToken: String, val school: dev.plattnericus.pokyh.data.model.School = dev.plattnericus.pokyh.data.model.School.Default) {
    companion object {
        fun of(session: UserSession?): UntisImageAuth? = session?.let {
            if (it.sessionId.isBlank()) null else UntisImageAuth(it.sessionId, it.bearerToken, it.schoolRef)
        }
    }
}

/**
 * A WebUntis profile picture, falling back to [InitialAvatar].
 *
 * Two things make this different from a plain [PokyhAvatar], and both are why the picture never
 * appeared before:
 *
 *  1. **The URL out of app-data is often relative** (`/WebUntis/…`), and when it is absolute it
 *     usually points at a separate CDN host (`images.webuntis.com`). [resolveUntisImageUrl]
 *     resolves it against the configured WebUntis origin, matching what the web frontend's
 *     `/api/webuntis/profile-image` route does with `new URL(path, WEBUNTIS_BASE)`.
 *  2. **The image sits behind the WebUntis session** — it needs the `JSESSIONID`/`schoolname`
 *     cookie and the bearer token, exactly like every other WebUntis request. The web frontend
 *     can't attach those from the browser (the cookie is httpOnly), so it proxies the bytes
 *     server-side; on-device we can just put the headers on the image request.
 *
 * If the user has no picture, or the load fails, the [InitialAvatar] underneath is what shows —
 * so a missing picture is a silent, correct fallback rather than an empty circle.
 */
@Composable
fun UntisAvatar(
    rawImageUrl: String?,
    name: String,
    auth: UntisImageAuth?,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    color: Color = senderColor(name),
    /**
     * Where this person's picture is kept on the device ([avatarCacheKey]).
     *
     * The live request needs a WebUntis session, and an offline session has none — so without a
     * stored copy the avatar fell back to the initial the moment the connection was gone. Every
     * successful live load refreshes the copy; the copy is drawn underneath until then.
     */
    cacheKey: String? = null,
    ink: Color? = null,
    /** The app opens with this one: its picture is waited for, unless there is none. */
    opens: Boolean = false,
) {
    val context = LocalContext.current
    val resolved = remember(rawImageUrl, auth?.school) { resolveUntisImageUrl(rawImageUrl, auth?.school ?: dev.plattnericus.pokyh.data.model.School.Default) }
    val diskCache = remember { ImageDiskCache(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var looked by remember(cacheKey) { mutableStateOf(false) }
    val stored by produceState<ByteArray?>(initialValue = null, cacheKey) {
        value = cacheKey?.let { diskCache.get(it) }
        looked = true
    }

    // Under a photo that is there the letters go: whenever the page fades they would shine through the face.
    var pictured by remember(cacheKey, resolved) { mutableStateOf(false) }
    var arrived by remember(cacheKey, resolved) { mutableStateOf(false) }
    // Which of the two pictures won't come: the stored one, the live one.
    var spoilt by remember(cacheKey) { mutableStateOf(false) }
    var refused by remember(resolved, auth) { mutableStateOf(resolved == null || auth == null) }
    if (opens) HoldOpening { arrived || looked && (stored == null || spoilt) && refused }
    LaunchedEffect(arrived) {
        if (!arrived) return@LaunchedEffect
        delay(PICTURE_FADE)
        pictured = true
    }

    Box(modifier = modifier.size(size).clip(PokyhShapes.pill)) {
        if (!pictured) InitialAvatar(name = name, size = size, color = color, ink = ink)
        stored?.let { bytes ->
            AsyncImage(
                model = ImageRequest.Builder(context).data(bytes).build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onSuccess = { arrived = true },
                onError = { spoilt = true },
                modifier = Modifier.size(size).clip(PokyhShapes.pill),
            )
        }
        if (resolved != null && auth != null) {
            val request = remember(resolved, auth, cacheKey) {
                ImageRequest.Builder(context)
                    .data(resolved)
                    // Software bitmap, so the success listener can re-encode it for the disk.
                    .allowHardware(cacheKey == null)
                    .listener(
                        onSuccess = { _, result ->
                            // Written down once, not every time it is shown.
                            if (cacheKey != null && (stored == null || result.dataSource == DataSource.NETWORK)) {
                                val bitmap = result.image.toBitmap()
                                scope.launch(Work.reading) {
                                    Calm.awaitLong()
                                    val out = ByteArrayOutputStream()
                                    if (bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                                        diskCache.put(cacheKey, out.toByteArray())
                                    }
                                }
                            }
                        },
                    )
                    .httpHeaders(
                        NetworkHeaders.Builder()
                            .set("Cookie", "JSESSIONID=${auth.sessionId}; schoolname=\"${auth.school.cookie}\"")
                            .apply {
                                if (auth.bearerToken.isNotEmpty()) {
                                    set("Authorization", "Bearer ${auth.bearerToken}")
                                }
                            }
                            .build(),
                    )
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onSuccess = { arrived = true },
                onError = { refused = true },
                modifier = Modifier.size(size).clip(PokyhShapes.pill),
            )
        }
    }
}

/** A little longer than a picture takes to fade in (PokyhApplication.newImageLoader). */
private const val PICTURE_FADE = 220L

/**
 * Absolute URL for a WebUntis `imageUrl`, or null when there's nothing usable.
 *
 * Mirrors the web frontend's resolution: an absolute `http(s)` URL is used as-is, anything else
 * is treated as root-absolute against the WebUntis origin. Non-https absolute URLs are dropped
 * rather than upgraded — the same "only fetch from the WebUntis domain family" caution the web
 * route applies, since this value comes from a server response.
 */
internal fun resolveUntisImageUrl(raw: String?, school: dev.plattnericus.pokyh.data.model.School = dev.plattnericus.pokyh.data.model.School.Default): String? {
    val url = raw?.trim().orEmpty()
    if (url.isEmpty()) return null

    if (url.startsWith("https://")) return url
    if (url.startsWith("http://")) return null

    val base = runCatching { URI(school.base) }.getOrNull() ?: return null
    val scheme = base.scheme ?: return null
    val authority = base.authority ?: return null
    val path = if (url.startsWith("/")) url else "/$url"
    return "$scheme://$authority$path"
}

/** The on-device key for a WebUntis account's profile picture — per account, not per URL, because
 * an offline session often has no image URL at all. */
fun avatarCacheKey(username: String): String = "avatar-${username.trim().lowercase()}"
