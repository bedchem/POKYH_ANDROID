package dev.plattnericus.pokyh.core.art

import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Which style the app's drawings come in, from what is known: the account's own choice, or else the
// default the admins set for POKYH, or else [ArtStyle.Clean] until that was heard of. The website's
// lib/art-choice.ts; the choice is the same on every device of the account.

@Serializable
enum class ArtStyle(val key: String) {
    /** The sprites of ui/pixel. */
    @SerialName("pixel") Pixel("pixel"),
    /** The drawings of ui/clean ("Stylized Clean"). */
    @SerialName("clean") Clean("clean");

    companion object {
        fun of(key: String?): ArtStyle? = entries.find { it.key == key }
    }
}

/** The look everybody gets for a while, switched by the admins (`GET /site`); an account can do without it. */
@Serializable
enum class Season(val key: String) {
    @SerialName("none") None("none"),
    @SerialName("christmas") Christmas("christmas");

    companion object {
        fun of(key: String?): Season? = entries.find { it.key == key }
    }
}

/** What a phone shows that has not heard of POKYH's default yet: the one it has now, so nothing changes under the reader. */
private val UNTIL_KNOWN = ArtStyle.Clean

/** [own] is null for whoever never chose a style, [site] until the default was heard of. */
fun artShown(own: ArtStyle?, site: ArtStyle?): ArtStyle = own ?: site ?: UNTIL_KNOWN

/** Both styles, the default one first (the order in the settings). */
fun artOrder(site: ArtStyle?): List<ArtStyle> = ArtStyle.entries.sortedByDescending { it == artShown(null, site) }

/**
 * What this phone knows, kept for the first drawing and for when nothing can be reached. A phone can
 * hold several accounts, so each has its own choice.
 */
@Serializable
data class ArtMemory(
    /** POKYH's default, as last heard. */
    val site: ArtStyle? = null,
    /** Each account's choice; an account that never made one is not in it. */
    val own: Map<String, ArtStyle> = emptyMap(),
    /** The accounts whose choice their account has not heard of yet. */
    val unsent: Set<String> = emptySet(),
    /** The season's look, as last heard. */
    val season: Season = Season.None,
    /** The accounts that do without it. */
    val plain: Set<String> = emptySet(),
) {
    fun ownOf(account: String?): ArtStyle? = account?.let { own[key(it)] }

    fun shown(account: String?): ArtStyle = artShown(ownOf(account), site)

    /** Whether [account] wants the season's look: whoever never said no does. */
    fun festive(account: String?): Boolean = account == null || key(account) !in plain

    fun seasonFor(account: String?): Season = if (festive(account)) season else Season.None

    fun festive(account: String, on: Boolean) = copy(plain = if (on) plain - key(account) else plain + key(account))

    fun waiting(account: String): Boolean = key(account) in unsent

    /** Chosen here, on this phone; the account is told next. */
    fun chosen(account: String, style: ArtStyle) = copy(own = own + (key(account) to style), unsent = unsent + key(account))

    fun sent(account: String) = copy(unsent = unsent - key(account))

    /** What the account says itself; null means it never chose one and follows the default. A choice it has not heard of yet stays. */
    fun heard(account: String, style: ArtStyle?) = when {
        waiting(account) -> this
        style == null -> copy(own = own - key(account))
        else -> copy(own = own + (key(account) to style))
    }

    fun forgotten(account: String) = copy(own = own - key(account), unsent = unsent - key(account), plain = plain - key(account))

    private fun key(account: String) = account.trim().lowercase()
}

/** The season's look, where it is shown. */
val LocalSeason = staticCompositionLocalOf { Season.None }

/** The style to draw in here: the one chosen, or the one a part of the screen is held to (the settings' previews). */
val LocalArtStyle = staticCompositionLocalOf { UNTIL_KNOWN }
