package dev.plattnericus.pokyh.core.consent

import dev.plattnericus.pokyh.core.checks.CheckState
import kotlinx.serialization.Serializable

/** What POKYH only does with a yes. Each is asked for on its own, and nothing is chosen beforehand. */
enum class ConsentPurpose {
    /** The use of the app linked to the account (backend routes/privacy.ts). The server keeps the answer. */
    Statistics,

    /**
     * News while the app is closed: the server looks with the WebUntis session and pushes, and the
     * app signs in by itself with the saved password. The account keeps the answer, this phone a copy.
     */
    Background,
}

/** The answer about one account's checks in the background: to which text it was given, and when. */
@Serializable
data class BackgroundAnswer(val agreed: Boolean, val version: Int, val at: Long = 0)

/** The question for one account: what is still unanswered. */
data class ConsentQuestion(val username: String, val purposes: List<ConsentPurpose>)

object Consents {
    /**
     * Raised whenever what the question says about the background changes in substance. 2: the server
     * gets the WebUntis session (push); 1 was only about the app looking by itself.
     */
    const val BACKGROUND_VERSION = 2

    private fun answer(answers: Map<String, BackgroundAnswer>, account: String): BackgroundAnswer? = answers[account.lowercase()]

    /** Whether the app itself may look at [account] while it is closed: any yes was one to that. Without an answer it may not. */
    fun covers(answers: Map<String, BackgroundAnswer>, account: String): Boolean = answer(answers, account)?.agreed == true

    /** Whether the server may look with [account]'s session: only a yes to the text that says so. */
    fun coversPush(answers: Map<String, BackgroundAnswer>, account: String): Boolean =
        answer(answers, account)?.let { it.agreed && it.version >= BACKGROUND_VERSION } == true

    /** Which of the account's answer ([kept] by the server) and this phone's counts: the later one. */
    fun latest(kept: BackgroundAnswer?, onPhone: BackgroundAnswer?): BackgroundAnswer? = listOfNotNull(kept, onPhone).maxByOrNull { it.at }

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
        val possible = canCheck && problem != CheckState.Problem.NeedsCode && problem != CheckState.Problem.NoUntis
        val before = answer(answers, account)
        // A no stays a no, whatever the text says by now; a yes to an older one is asked for again.
        if (possible && (before == null || (before.agreed && before.version < BACKGROUND_VERSION))) add(ConsentPurpose.Background)
        if (!statisticsAnswered) add(ConsentPurpose.Statistics)
    }
}
