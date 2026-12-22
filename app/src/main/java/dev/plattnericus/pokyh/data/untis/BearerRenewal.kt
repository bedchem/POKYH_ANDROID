package dev.plattnericus.pokyh.data.untis

import dev.plattnericus.pokyh.data.json.JsonDyn
import dev.plattnericus.pokyh.data.network.Config
import java.io.IOException
import java.util.Base64
import java.util.concurrent.TimeUnit
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/** What a WebUntis bearer token says about itself; nothing here is verified, only read. */
internal object JwtClaims {
    fun of(token: String): JsonDyn? {
        val payload = token.split('.').getOrNull(1) ?: return null
        val text = runCatching { String(Base64.getUrlDecoder().decode(payload.trimEnd('=')), Charsets.UTF_8) }.getOrNull() ?: return null
        return JsonDyn.parse(text)
    }

    fun expiryMs(token: String): Long? = of(token)?.get("exp")?.long?.times(1000)
}

/** The token in an answer of `/api/token/new`: bare, quoted or inside an object. */
internal fun mintedToken(body: String): String? {
    val text = body.trim()
    val token = if (text.startsWith("{")) {
        val json = JsonDyn.parse(text)
        json["accessToken"].string ?: json["token"].string ?: json["access_token"].string ?: json["jwt"].string
    } else {
        text.trim('"')
    }
    return token?.takeIf { t -> t.count { it == '.' } == 2 && t.none { it.isWhitespace() || it == '<' } }
}

/**
 * WebUntis' bearer tokens run out after some minutes, long before the session does. Before one is
 * sent with less than [SPARE_MS] left, a new one is minted from the session cookie, as WebUntis'
 * own web client does; without it every REST call came back 401 and read as "signed out".
 */
internal class BearerRenewal(
    private val plain: OkHttpClient,
    private val now: () -> Long = System::currentTimeMillis,
) : Interceptor {
    private class Kept(val token: String, val until: Long)

    /** By session cookie. Only the newest few sessions: every sign-in makes another one. */
    private val kept = object : LinkedHashMap<String, Kept>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Kept>?): Boolean = size > MAX_KEPT
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val token = request.header("Authorization")?.removePrefix(PREFIX)
        val cookie = request.header("Cookie")
        val at = request.url.encodedPath.indexOf(CONTEXT)
        if (token == null || cookie == null || at < 0 || request.url.encodedPath.endsWith(Config.Routes.token)) return chain.proceed(request)
        val expiry = JwtClaims.expiryMs(token)
        // A token without an expiry has nothing to renew by.
        if (expiry == null || expiry > now() + SPARE_MS) return chain.proceed(request)
        val fresh = renewed(request, cookie, request.url.encodedPath.substring(0, at + CONTEXT.length)) ?: return chain.proceed(request)
        return chain.proceed(request.newBuilder().header("Authorization", PREFIX + fresh).build())
    }

    /** One at a time: calls that go out together share the token the first one brings. */
    @Synchronized
    private fun renewed(request: Request, cookie: String, base: String): String? {
        val key = "${request.url.host} $cookie"
        kept[key]?.takeIf { it.until > now() + SPARE_MS }?.let { return it.token }
        val url = request.url.newBuilder().encodedPath(base + Config.Routes.token).query(null).build()
        val token = try {
            plain.newCall(Request.Builder().url(url).header("Cookie", cookie).header("Accept", "application/json").build()).execute()
                .use { if (it.code == 200) mintedToken(it.body?.string().orEmpty()) else null }
        } catch (_: IOException) {
            null
        } ?: return null
        kept[key] = Kept(token, JwtClaims.expiryMs(token) ?: (now() + WITHOUT_EXPIRY_MS))
        return token
    }

    companion object {
        private const val PREFIX = "Bearer "

        /** Every school's WebUntis lives under this path. */
        private const val CONTEXT = "/WebUntis"
        private const val MAX_KEPT = 8
        const val SPARE_MS = 60_000L
        private const val WITHOUT_EXPIRY_MS = 5 * 60_000L

        fun client(from: OkHttpClient): OkHttpClient = from.newBuilder()
            .addInterceptor(BearerRenewal(from.newBuilder().callTimeout(10, TimeUnit.SECONDS).build()))
            .build()
    }
}
