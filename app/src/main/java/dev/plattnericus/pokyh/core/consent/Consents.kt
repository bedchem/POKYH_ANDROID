package dev.plattnericus.pokyh.core.consent

import dev.plattnericus.pokyh.core.checks.CheckState
import kotlinx.serialization.Serializable

/** What POKYH only does with a yes. Each is asked for on its own, and nothing is chosen beforehand. */
enum class ConsentPurpose {
    /** The use of the app linked to the account (backend routes/privacy.ts). The server keeps the answer. */
    Statistics,

    /** Signing in with the saved password while the app is closed. This phone keeps the answer. */
    Background,
}

/** The answer about one account's checks in the background: to which text it was given, and when. */
@Serializable
data class BackgroundAnswer(val agreed: Boolean, val version: Int, val at: Long)

/** The question for one account: what is still unanswered. */
data class ConsentQuestion(val username: String, val purposes: List<ConsentPurpose>)

object Consents {
    /**
     * Raised whenever what the question says about the background changes in substance: a yes to an
     * older text isn't one to the new one, so everyone is asked again and nothing runs until then.
     */
    const val BACKGROUND_VERSION = 1

    private fun answer(answers: Map<String, BackgroundAnswer>, account: String): BackgroundAnswer? =
        answers[account.lowercase()]?.takeIf { it.version == BACKGROUND_VERSION }

    /** Whether [account] may be looked at while the app is closed. Without an answer it may not. */
    fun covers(answers: Map<String, BackgroundAnswer>, account: String): Boolean = answer(answers, account)?.agreed == true

    /**
     * What to ask [account] about. A no counts as an answer and isn't asked about again; one given
     * on the website or another device counts here too, for the statistics.
     */
    fun due(
        account: String,
        statisticsAnswered: Boolean,
        answers: Map<String, BackgroundAnswer>,
        canCheck: Boolean,
        problem: CheckState.Problem?,
    ): List<ConsentPurpose> = buildList {
        if (!statisticsAnswered) add(ConsentPurpose.Statistics)
        val possible = canCheck && problem != CheckState.Problem.NeedsCode && problem != CheckState.Problem.NoUntis
        if (possible && answer(answers, account) == null) add(ConsentPurpose.Background)
    }
}
