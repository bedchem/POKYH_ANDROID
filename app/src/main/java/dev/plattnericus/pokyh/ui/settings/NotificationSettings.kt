@file:OptIn(ExperimentalMaterial3Api::class)

package dev.plattnericus.pokyh.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.plattnericus.pokyh.core.checks.CheckState
import dev.plattnericus.pokyh.core.consent.Consents
import dev.plattnericus.pokyh.core.i18n.NotifyStrings
import dev.plattnericus.pokyh.core.i18n.Strings
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.core.notifications.NotificationKind
import dev.plattnericus.pokyh.core.notifications.PokyhNotifications
import dev.plattnericus.pokyh.core.widgets.WidgetDataBridge
import dev.plattnericus.pokyh.data.backend.BackendClient
import dev.plattnericus.pokyh.data.storage.PreferencesStore
import dev.plattnericus.pokyh.state.AppState
import dev.plattnericus.pokyh.ui.components.SettingsGroup
import dev.plattnericus.pokyh.ui.components.SettingsItem
import dev.plattnericus.pokyh.ui.components.WebButton
import dev.plattnericus.pokyh.ui.components.WebButtonVariant
import dev.plattnericus.pokyh.ui.components.WebSwitch
import dev.plattnericus.pokyh.ui.privacy.BackgroundQuestionSheet
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The switches of the notifications: per kind for the open account, and per account for the checks in the background. */
@HiltViewModel
class NotificationSettingsViewModel @Inject constructor(
    private val appState: AppState,
    private val prefsStore: PreferencesStore,
    private val backendClient: BackendClient,
    private val notifications: PokyhNotifications,
    private val widgets: WidgetDataBridge,
) : ViewModel() {

    data class AccountRow(val username: String, val title: String, val on: Boolean, val state: CheckState) {
        /** Can't be looked at at all, whatever the switch says. */
        val impossible: Boolean get() = state.problem == CheckState.Problem.NeedsCode || state.problem == CheckState.Problem.NoUntis
    }

    data class UiState(
        val kinds: List<Pair<NotificationKind, Boolean>> = emptyList(),
        val dayBefore: Boolean = false,
        val accounts: List<AccountRow> = emptyList(),
    ) {
        /** Offered while one of the two it is about is on. */
        val offersDayBefore: Boolean
            get() = kinds.any { (kind, on) -> on && (kind == NotificationKind.Todos || kind == NotificationKind.Reminders) }
    }

    private val rows = combine(
        appState.accounts, appState.accountsWithPassword, prefsStore.backgroundAnswers, prefsStore.checkStates,
    ) { accounts, withPassword, answers, states ->
        accounts.filter { it.username in withPassword }.map {
            AccountRow(it.username, it.title, Consents.covers(answers, it.username), states[it.username.lowercase()] ?: CheckState())
        }
    }

    val ui: StateFlow<UiState> = combine(
        appState.session, prefsStore.notifyChoices, prefsStore.dayBefore, rows,
    ) { session, choices, dayBefore, accounts ->
        val own = session?.let { choices[it.username.lowercase()] }.orEmpty()
        UiState(NotificationKind.availableTo(session).map { it to (own[it.wire] ?: true) }, dayBefore, accounts)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState())

    /** What the account chose on another device or on the website. */
    fun pull() {
        val name = appState.session.value?.username ?: return
        viewModelScope.launch {
            val kinds = quietly { appState.withFreshApiToken { backendClient.notifyChoices(it) } } ?: return@launch
            val before = prefsStore.notifyChoices.first()[name.lowercase()].orEmpty()
            prefsStore.setWants(name, kinds)
            for ((wire, on) in kinds) {
                if (on != (before[wire] ?: true)) NotificationKind.of(wire)?.let { notifications.choiceChanged(it, name, on) }
            }
        }
    }

    /** Counts on this phone at once, and for the account's other devices as soon as the server has it. */
    fun setKind(kind: NotificationKind, on: Boolean) {
        val name = appState.session.value?.username ?: return
        viewModelScope.launch {
            prefsStore.setWants(name, mapOf(kind.wire to on))
            notifications.choiceChanged(kind, name, on)
            if (on) reschedule()
            quietly { appState.withFreshApiToken { backendClient.setNotifyChoices(mapOf(kind.wire to on), it) } }
        }
    }

    fun setDayBefore(on: Boolean) {
        viewModelScope.launch {
            prefsStore.setDayBefore(on)
            reschedule()
        }
    }

    /** The alarms of the open account anew; the other accounts' follow with their next check. */
    private suspend fun reschedule() {
        val s = appState.session.value ?: return
        quietly { appState.withFreshApiToken { notifications.scheduleTodos(backendClient.todos(s.username, it), s.username) } }
        val classId = s.classId ?: return
        quietly { appState.withFreshApiToken { notifications.scheduleReminders(backendClient.reminders(classId, it), s.username) } }
    }

    /** The answer for these accounts: a yes comes from BackgroundQuestionSheet only, a no counts at once. */
    fun answerBackground(usernames: Collection<String>, agreed: Boolean) {
        viewModelScope.launch { prefsStore.answerBackground(usernames, agreed) }
    }

    val lessonNotice: StateFlow<Boolean> = prefsStore.lessonNotice.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun setLessonNotice(on: Boolean) {
        viewModelScope.launch {
            prefsStore.setLessonNotice(on)
            widgets.refreshLessonNotice()
        }
    }

    fun sendTest() = notifications.postTest()

    /** Without a connection the choice stays on this phone; the next time the settings open it is compared again. */
    private suspend fun <T> quietly(work: suspend () -> T): T? = try {
        work()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}

/** One switch per kind the account can get, and the notice a day ahead. */
@Composable
internal fun NotificationKindItems(viewModel: NotificationSettingsViewModel = hiltViewModel()) {
    val t = strings().notify
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.pull() }
    ui.kinds.forEach { (kind, on) ->
        SettingsItem(title = t.title(kind), hint = t.hint(kind), inline = true) {
            WebSwitch(checked = on, onCheckedChange = { viewModel.setKind(kind, it) })
        }
    }
    if (ui.offersDayBefore) {
        SettingsItem(title = t.dayBefore, hint = t.dayBeforeHint, inline = true) {
            WebSwitch(checked = ui.dayBefore, onCheckedChange = viewModel::setDayBefore)
        }
    }
}

/**
 * "Check in the background": one switch for all accounts, and each account's own when there are
 * several. On asks first (BackgroundQuestionSheet), off takes effect at once.
 */
@Composable
internal fun BackgroundCheckItems(viewModel: NotificationSettingsViewModel = hiltViewModel()) {
    val s = strings()
    val t = s.notify
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val accounts = ui.accounts
    if (accounts.isEmpty()) return
    val possible = accounts.filterNot { it.impossible }
    val on = possible.any { it.on }
    val single = accounts.singleOrNull()
    var asking by remember { mutableStateOf<List<String>?>(null) }
    fun change(usernames: List<String>, value: Boolean) {
        if (value) asking = usernames else viewModel.answerBackground(usernames, false)
    }
    asking?.let { names ->
        BackgroundQuestionSheet(
            accounts = accounts.filter { it.username in names }.map { it.username to it.title },
            onAgree = { viewModel.answerBackground(it, true); asking = null },
            onDismiss = { asking = null },
        )
    }
    SettingsItem(
        title = t.checks,
        hint = single?.let { trouble(it, t) } ?: listOfNotNull(if (on) t.checksOn else t.checksOff, single?.takeIf { on }?.let { lastLook(it, s) }).joinToString("\n"),
        inline = true,
    ) {
        WebSwitch(checked = on, enabled = possible.isNotEmpty(), onCheckedChange = { value -> change(possible.map { it.username }, value) })
    }
    if (on && single == null) {
        accounts.forEach { account ->
            SettingsItem(title = account.title, hint = trouble(account, t) ?: lastLook(account, s).takeIf { account.on }, inline = true) {
                WebSwitch(
                    checked = account.on && !account.impossible,
                    enabled = !account.impossible,
                    onCheckedChange = { change(listOf(account.username), it) },
                )
            }
        }
    }
}

/** Why an account isn't looked at although it could be wanted; null when all is well. */
private fun trouble(account: NotificationSettingsViewModel.AccountRow, t: NotifyStrings): String? = when (account.state.problem) {
    CheckState.Problem.NeedsCode -> t.needsCode
    CheckState.Problem.Refused -> t.refused
    CheckState.Problem.NoUntis -> t.noUntis
    null -> t.paused.takeIf { account.on && account.state.isPaused(System.currentTimeMillis()) }
}

private fun lastLook(account: NotificationSettingsViewModel.AccountRow, s: Strings): String =
    account.state.lastLook?.let { s.notify.lastLook(moment(it, s)) } ?: s.notify.neverLooked

/** "heute, 08:12": today and yesterday by name, older by date. */
private fun moment(at: Long, s: Strings): String {
    val local = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
    val time = local.format(DateTimeFormatter.ofPattern("HH:mm"))
    return when (local.toLocalDate()) {
        LocalDate.now() -> s.system.todayAt(time)
        LocalDate.now().minusDays(1) -> s.system.yesterdayAt(time)
        else -> "${local.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT).withLocale(s.lang.locale))}, $time"
    }
}

/** The running lesson as a silent notification. */
@Composable
internal fun LessonNoticeItem(viewModel: NotificationSettingsViewModel = hiltViewModel()) {
    val t = strings().widget
    val on by viewModel.lessonNotice.collectAsStateWithLifecycle()
    SettingsItem(title = t.lesson, hint = t.lessonHint, inline = true) {
        WebSwitch(checked = on, onCheckedChange = viewModel::setLessonNotice)
    }
}

/** "Send test", once notifications are on. */
@Composable
internal fun NotificationTestButton(viewModel: NotificationSettingsViewModel = hiltViewModel()) {
    WebButton(strings().notify.testSend, onClick = viewModel::sendTest, variant = WebButtonVariant.Quiet)
}

/**
 * What to be told about, once right after notifications were allowed for the first time: the
 * settings' own switches. Each counts at once, so swiping it away loses nothing.
 */
@Composable
fun NotificationChooserSheet(onDismiss: () -> Unit) {
    val t = strings()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = PokyhTheme.colors.card,
        shape = PokyhShapes.topXxl,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = PokyhSpacing.screenH)
                .padding(bottom = 24.dp),
        ) {
            SettingsGroup(title = t.settings.notifications) {
                NotificationKindItems()
            }
            WebButton(t.common.done, onClick = onDismiss, modifier = Modifier.fillMaxWidth().padding(top = 20.dp))
        }
    }
}
