package dev.plattnericus.pokyh.core.push

import dev.plattnericus.pokyh.core.calm.Work
import dev.plattnericus.pokyh.data.network.SharedAnswers
import dev.plattnericus.pokyh.core.checks.AccountChecks
import dev.plattnericus.pokyh.core.consent.Consents
import dev.plattnericus.pokyh.core.diagnostics.CrashLog
import dev.plattnericus.pokyh.core.notifications.PokyhNotifications
import dev.plattnericus.pokyh.data.storage.PreferencesStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

/**
 * What happens when a push arrives. The server only knows that there is something new; from whom, or
 * in which subject, the app looks up itself in the seconds the push keeps the phone awake. When that
 * doesn't work out, the notification says what the server said.
 */
@Singleton
class PushInbox @Inject constructor(
    private val prefsStore: PreferencesStore,
    private val registrar: PushRegistrar,
    private val checks: AccountChecks,
    private val notifications: PokyhNotifications,
) {
    private val scope = CoroutineScope(SupervisorJob() + Work.waiting + CrashLog.background)
    private val json = Json { ignoreUnknownKeys = true }

    /** [name]: the account in lower case, as it was signed up (PushRegistrar). */
    fun received(content: ByteArray, name: String) {
        // It says that something changed: what was read a moment ago no longer counts.
        SharedAnswers.forget()
        scope.launch {
            val news = runCatching { json.decodeFromString<PushPayload>(content.decodeToString()) }.getOrNull()?.let(PushNews::of) ?: return@launch
            // Signed out or withdrawn meanwhile: nothing is shown, and the address goes.
            val account = prefsStore.accounts.first().firstOrNull { it.username.equals(name, ignoreCase = true) }?.username
            if (account == null || !Consents.coversPush(prefsStore.backgroundAnswers.first(), name)) return@launch registrar.signedOut(name)
            when (news) {
                PushNews.Renew -> checks.renewSession(account)
                is PushNews.School -> if (!checks.lookNow(account, news.part)) notifications.postPushed(news.kind, account, news.count, news.changed)
                is PushNews.Due -> notifications.postDue(news, account)
                is PushNews.Said -> notifications.postSaid(news, account)
                is PushNews.Team -> notifications.postTeam(news, account)
                is PushNews.Plain -> notifications.postPlain(news.title, news.body)
            }
        }
    }
}
