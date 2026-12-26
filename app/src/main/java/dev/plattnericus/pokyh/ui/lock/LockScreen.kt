package dev.plattnericus.pokyh.ui.lock

import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.Lifecycle
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.runtime.mutableIntStateOf
import dev.plattnericus.pokyh.ui.theme.rememberHaptics
import dev.plattnericus.pokyh.ui.login.calm
import dev.plattnericus.pokyh.ui.login.LoginViewModel
import dev.plattnericus.pokyh.data.model.School
import androidx.compose.ui.platform.LocalFocusManager
import dev.plattnericus.pokyh.ui.stage.WorkWords
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.layout.offset
import dev.plattnericus.pokyh.ui.components.PokyhFittedText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.vector.ImageVector
import dev.plattnericus.pokyh.ui.theme.pressable
import dev.plattnericus.pokyh.ui.theme.pressHighlight
import dev.plattnericus.pokyh.ui.components.PokyhIconButton
import dev.plattnericus.pokyh.data.model.byUse
import dev.plattnericus.pokyh.data.model.ACCOUNTS_SHOWN
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.key
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.background
import androidx.activity.compose.BackHandler
import dev.plattnericus.pokyh.ui.stage.Wordmark
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.plattnericus.pokyh.core.biometric.BiometricAuthenticator
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.data.model.SavedAccount
import dev.plattnericus.pokyh.ui.clean.Moods
import dev.plattnericus.pokyh.ui.components.PokyhPrimaryButton
import dev.plattnericus.pokyh.ui.components.PokyhTextButton
import dev.plattnericus.pokyh.ui.components.UntisAvatar
import dev.plattnericus.pokyh.ui.components.avatarCacheKey
import dev.plattnericus.pokyh.ui.login.LoginScreen
import dev.plattnericus.pokyh.ui.profile.PokyhDialog
import dev.plattnericus.pokyh.ui.stage.Say
import dev.plattnericus.pokyh.ui.stage.Seat
import dev.plattnericus.pokyh.ui.stage.Stage
import dev.plattnericus.pokyh.ui.stage.StageScaffold
import dev.plattnericus.pokyh.ui.stage.stageWorks
import dev.plattnericus.pokyh.ui.theme.Brand
import dev.plattnericus.pokyh.ui.theme.PokyhDecorative
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhType
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * The lock screen, on the same stage as the sign-in: the mascot is glad about whoever comes back and
 * the sheet has the saved accounts. Asks for biometrics by itself, each time one comes to it; the one button asks again,
 * a tap on an account opens that one. The password always gets in, too.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LockScreen(stage: Stage, viewModel: LockViewModel = hiltViewModel(), login: LoginViewModel = hiltViewModel()) {
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val statusTextRaw by viewModel.statusText.collectAsStateWithLifecycle()
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val defaultUsername by viewModel.defaultUsername.collectAsStateWithLifecycle()
    val recent by viewModel.recentUsernames.collectAsStateWithLifecycle()

    val sheetOpen by viewModel.showAddAccount.collectAsStateWithLifecycle()
    val withPassword by viewModel.accountsWithPassword.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf(false) }
    // More accounts than fit well: the first few, and all of them on the whole sheet.
    var showsAll by rememberSaveable { mutableStateOf(false) }
    var accountToRemove by remember { mutableStateOf<SavedAccount?>(null) }
    // The account whose unlock came to nothing: its own password still gets in.
    var passwordAccount by rememberSaveable { mutableStateOf<String?>(null) }
    // What actually went wrong, in words. The old screen had one message for everything —
    // "Biometrie fehlgeschlagen" — so a fingerprint or PIN that was accepted, followed by a
    // WebUntis login that failed, told the user their finger was wrong.
    var problem by rememberSaveable { mutableStateOf<String?>(null) }
    // One prompt at a time: opening a second one cancels the first, and that cancel used to be
    // counted as a failed attempt.
    var promptOpen by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val activity = LocalContext.current.findFragmentActivity()
    val biometricAuthenticator = remember(activity) { activity?.let { BiometricAuthenticator(it) } }
    val canAsk by viewModel.biometricAvailable.collectAsStateWithLifecycle()
    val biometricAvailable = canAsk && biometricAuthenticator != null
    val t = strings().login
    val cancelLabel = strings().common.cancel
    val target = (listOf(defaultUsername) + recent).firstOrNull { name -> accounts.any { it.username == name } } ?: accounts.firstOrNull()?.username

    // Without a stored password biometrics would open nothing: then the button asks for it right away.
    val opens = biometricAvailable && target in withPassword

    fun attemptUnlock(username: String? = null) {
        val authenticator = biometricAuthenticator
        val target = username ?: target
        if (username != null && username !in withPassword) {
            // Nothing stored that biometrics could open.
            viewModel.enterPassword(username)
        } else if (authenticator != null && biometricAvailable) {
            if (promptOpen || busy) return
            promptOpen = true
            scope.launch {
                if (authenticator.stuck) {
                    authenticator.forget()
                    delay(FORGOTTEN_MS)
                }
                authenticator.authenticate(
                    title = t.lockTitle,
                    subtitle = t.lockSubtitle,
                    cancelLabel = cancelLabel,
                    onSuccess = {
                        promptOpen = false
                        problem = null
                        passwordAccount = null
                        scope.launch {
                            val ok = viewModel.unlock(username)
                            // The identity check passed — anything failing now is the login, and the
                            // message says so instead of blaming the fingerprint.
                            if (!ok && !viewModel.showAddAccount.value) {
                                problem = viewModel.error.value ?: t.lockFailed
                                passwordAccount = target
                            }
                        }
                    },
                    onError = { message ->
                        promptOpen = false
                        problem = message.ifBlank { t.lockNoBiometric }
                        passwordAccount = target
                    },
                    onFailed = {},
                    onCancel = {
                        promptOpen = false
                        passwordAccount = target
                    },
                )
            }
        } else {
            // **No usable biometric is a dead end, not a failed attempt.** Counting a failure and
            // stopping is what this used to do, and on a device with no enrolled fingerprint — or
            // one sitting in biometric lockout — tapping your own saved account then did visibly
            // nothing at all, forever. Signing in unverified is not the answer either, so it
            // opens the password sheet on that account: still a credential check, and one that
            // works with no internet, against the stored password.
            if (username != null) viewModel.enterPassword(username)
        }
    }

    val currentTarget by rememberUpdatedState(target)
    // Each time the app leaves the screen the system takes the prompt away: come back to, it asks anew.
    var returns by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LifecycleStartEffect(Unit) {
        viewModel.lookAgain()
        onStopOrDispose { returns++ }
    }
    LaunchedEffect(returns) {
        // After a crash its report comes first: were the prompt itself the crash, the report
        // could otherwise never be sent. A tap on an account still unlocks right away.
        dev.plattnericus.pokyh.core.diagnostics.CrashLog.waiting.first { !it }
        // The phone's own question comes over the lock screen, not over the logo.
        snapshotFlow { stage.starting }.first { !it }
        // And only once the app is on screen: asked for any earlier, it never comes.
        lifecycle.currentStateFlow.first { it == Lifecycle.State.RESUMED }
        if (returns > 0) {
            // Whatever the old prompt still had to say has been said by then.
            delay(FORGOTTEN_MS)
            promptOpen = false
        }
        // Something else is being done here.
        if (viewModel.showAddAccount.value || viewModel.busy.value || editing || showsAll || accountToRemove != null) return@LaunchedEffect
        // Behind a tapped notification: the account it is about.
        val wanted = dev.plattnericus.pokyh.core.notifications.NotificationRoute.account.value
        val asked = wanted?.let { name -> viewModel.accounts.value.firstOrNull { it.username.equals(name, ignoreCase = true) }?.username } ?: currentTarget
        // By itself it only asks for a finger that opens something, never for a password.
        if (asked in viewModel.accountsWithPassword.value) attemptUnlock(asked)
    }
    // With the prompt open the app does not have the focus. Has it, there is none: it never came or went
    // without an answer, and the button has to work again.
    val focused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(promptOpen, focused) {
        if (!promptOpen || !focused) return@LaunchedEffect
        delay(PROMPT_COMES_MS)
        promptOpen = false
    }
    // Signing in by hand: the failed unlock's message no longer applies.
    LaunchedEffect(sheetOpen) {
        if (sheetOpen) {
            problem = null
            editing = false
        }
    }
    // The password of an account that is here is typed on this very sheet, in the place of the others.
    val prompt by viewModel.passwordPrompt.collectAsStateWithLifecycle()
    val asked = prompt?.username?.takeIf { sheetOpen }?.let { name -> accounts.firstOrNull { it.username.equals(name, ignoreCase = true) } }
    // Another account: the same stage, its sheet turns into the whole form.
    if (sheetOpen && asked == null) {
        LoginScreen(stage, isAdditional = true, onCancel = viewModel::closeAddAccount)
        return
    }

    val entry = remember { PasswordEntry() }
    val refusal by viewModel.error.collectAsStateWithLifecycle()
    val options by login.loginOptions.collectAsStateWithLifecycle()
    val haptics = rememberHaptics()
    val focusManager = LocalFocusManager.current
    LaunchedEffect(asked?.username) {
        entry.clear()
        if (asked != null) login.loadLoginOptions(asked.school ?: School.Default)
    }
    // Sent off: the keyboard, the sheet and the mascot leave in one move, not one after the other.
    var sent by remember { mutableStateOf(false) }
    LaunchedEffect(sent, busy) { if (sent && !busy) { delay(900); sent = false } }
    LaunchedEffect(refusal) {
        if (refusal == null || asked == null) return@LaunchedEffect
        sent = false
        entry.refusals++
        haptics.refused()
    }
    fun submit(password: String) {
        val account = asked ?: return
        if (password.isBlank()) {
            entry.missing = true
            entry.refusals++
            haptics.refused()
            return
        }
        sent = true
        entry.office = false
        focusManager.clearFocus()
        login.submit(account.username, password, entry.save, account.school ?: School.Default)
    }
    fun leavePassword() {
        focusManager.clearFocus()
        viewModel.closeAddAccount()
    }

    val working = stageWorks(stage, busy || sent, failed = problem != null || refusal != null, patience = if (sent) 0 else 300)
    LaunchedEffect(working) { if (!working) stage.sit(Seat.Edge) }
    val listed = remember(accounts, target, recent) { accounts.byUse(target, recent) }
    val folded = listed.size > ACCOUNTS_SHOWN
    val open = showsAll && folded && asked == null
    // While the password is typed it rides along on the sheet's edge and does not look.
    LaunchedEffect(asked != null, entry.typing, entry.shown, refusal, working) {
        if (asked == null || working) return@LaunchedEffect
        stage.say = null
        if (refusal != null) {
            stage.feel(Moods.ohNo, again = true)
            stage.say = Say(t.mascotOops)
            delay(1900)
            stage.say = null
        }
        stage.feel(if (!entry.typing) Moods.calm else if (entry.shown) Moods.peek else Moods.coverEyes)
    }
    LaunchedEffect(problem, working, stage.starting, open, asked != null) {
        if (asked != null) return@LaunchedEffect
        // Over all of the accounts there is no room to talk.
        if (open) stage.say = null
        if (working || stage.starting || open) return@LaunchedEffect
        if (problem != null) {
            stage.feel(Moods.ohNo, again = true)
            stage.say = Say(t.mascotOops)
            delay(2600)
            stage.say = null
        } else {
            delay(420)
            stage.feel(Moods.wave, again = true)
            stage.say = Say(t.mascotBack)
            delay(3200)
        }
        stage.feel(Moods.calm)
    }

    BackHandler(open && !working) { showsAll = false }
    BackHandler(asked != null && !busy) { leavePassword() }

    StageScaffold(
        stage,
        full = open,
        away = working,
        picture = asked == null && !open,
        bar = {
            AnimatedVisibility((open || asked != null) && !working, enter = fadeIn(tween(180)), exit = fadeOut(tween(120))) {
                PokyhIconButton(PokyhIcons.back, contentDescription = t.introBack, onClick = { if (asked != null) leavePassword() else showsAll = false }, size = 44.dp, iconSize = 22.dp)
            }
        },
        behind = {
            Wordmark(stage, shown = !working && !open && asked == null && !stage.starting, large = true)
            AnimatedVisibility(working, enter = fadeIn(tween(220, delayMillis = 260)), exit = fadeOut(tween(90))) {
                Box(Modifier.fillMaxSize()) { WorkWords(stage, statusTextRaw, register = accounts.firstOrNull { it.username == target }?.school?.isRegister == true) }
            }
        },
        footer = {
            if (!open) AnimatedContent(asked != null, transitionSpec = { calm() }, label = "lockButtons") { typed ->
                Column(Modifier.fillMaxWidth().padding(start = PokyhSpacing.xxl, end = PokyhSpacing.xxl, top = if (typed) PokyhSpacing.md else PokyhSpacing.lg, bottom = if (opens && !typed) PokyhSpacing.xs else PokyhSpacing.lg), horizontalAlignment = Alignment.CenterHorizontally) {
                    when {
                        typed && options?.password == false -> PokyhPrimaryButton(t.office, onClick = { entry.office = true }, loading = busy, modifier = Modifier.fillMaxWidth())
                        typed -> PokyhPrimaryButton(t.signIn, onClick = { submit(entry.text) }, loading = busy, modifier = Modifier.fillMaxWidth())
                        opens -> {
                            PokyhPrimaryButton(t.lockTitle, onClick = { attemptUnlock(target) }, icon = PokyhIcons.biometrics, loading = busy, modifier = Modifier.fillMaxWidth())
                            PokyhTextButton(t.lockWithPassword, onClick = { (passwordAccount ?: target)?.let(viewModel::enterPassword) }, modifier = Modifier.padding(top = PokyhSpacing.sm))
                        }
                        else -> PokyhPrimaryButton(t.lockWithPassword, onClick = { target?.let(viewModel::enterPassword) }, loading = busy, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        },
    ) {
        AnimatedContent(asked, contentKey = { it?.username }, transitionSpec = { calm() }, label = "lockSheet") { account ->
        if (account != null) PasswordStep(
            account = account,
            entry = entry,
            login = login,
            reason = prompt?.reason,
            error = refusal,
            busy = busy,
            options = options,
            card = { AccountCard(account, next = true, isDefault = false, opens = true, editing = false, onClick = {}) },
            onSubmit = ::submit,
        ) else Column(Modifier.fillMaxWidth().padding(horizontal = PokyhSpacing.xxl)) {
            Spacer(Modifier.height(if (open) PokyhSpacing.xl else 36.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(if (open) strings().profile.accounts else t.lockWelcome, style = PokyhType.title1, color = PokyhTheme.colors.textPrimary, modifier = Modifier.weight(1f).semantics { heading() })
                PokyhTextButton(if (editing) strings().common.done else strings().common.edit, onClick = { editing = !editing }, modifier = Modifier.offset(x = PokyhSpacing.md))
            }
            // Only what went wrong is said; that one can unlock, the button says.
            AnimatedContent(problem, transitionSpec = { fadeIn(tween(200, delayMillis = 90)) togetherWith fadeOut(tween(110)) }, label = "lockProblem") { text ->
                if (text != null) Text(text, style = PokyhType.callout, color = PokyhTheme.colors.dangerText, modifier = Modifier.fillMaxWidth().padding(top = PokyhSpacing.xs))
                else Spacer(Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(PokyhSpacing.md))
            Column(
                // The heading stays; what is scrolled goes under it, and to the lower edge of the sheet.
                Modifier.weight(1f, fill = false).verticalScroll(key(open) { rememberScrollState() }).padding(bottom = if (open) PokyhSpacing.xxl else PokyhSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(PokyhSpacing.sm),
            ) {
                (if (open || !folded) listed else listed.take(ACCOUNTS_SHOWN)).forEach { acc ->
                    key(acc.username) {
                        AccountCard(
                            account = acc,
                            // The one the button below opens.
                            next = listed.size > 1 && acc.username == target,
                            isDefault = listed.size > 1 && acc.username == defaultUsername,
                            opens = biometricAvailable && acc.username in withPassword,
                            editing = editing,
                            onClick = { if (editing) accountToRemove = acc else attemptUnlock(acc.username) },
                        )
                    }
                }
                // What else there is about accounts stands with them, so below there is one button only.
                Row(horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.sm)) {
                    if (folded && !open) MoreTile(PokyhIcons.classMembers, t.lockAll(listed.size), onClick = { showsAll = true })
                    MoreTile(PokyhIcons.add, t.lockOther, onClick = viewModel::addAccount)
                }
            }
        }
        }
    }

    accountToRemove?.let { acc ->
        val p = strings().profile
        PokyhDialog(
            title = p.removeAccountTitle,
            body = p.removeAccountBody(acc.title),
            onDismiss = { accountToRemove = null },
            confirmLabel = p.removeAccountConfirm,
            danger = true,
            confirmIcon = PokyhIcons.delete,
            onConfirm = {
                accountToRemove = null
                if (passwordAccount == acc.username) {
                    passwordAccount = null
                    problem = null
                }
                if (accounts.size <= 1) editing = false
                viewModel.removeAccount(acc.username)
            },
        )
    }
}

/** A saved account on a card of its own: tapped, it opens. */
@Composable
private fun AccountCard(
    account: SavedAccount,
    /** The one the button below opens. */
    next: Boolean,
    isDefault: Boolean,
    /** Biometrics can open it; the others ask for their password. */
    opens: Boolean,
    editing: Boolean,
    onClick: () -> Unit,
) {
    val colors = PokyhTheme.colors
    val tone = PokyhDecorative.periwinkle(colors.isDark)
    AccountSurface(if (next) tone.fill else colors.cardAlt, onClick) {
        // No session yet, so nothing can load: the picture stored the last time, or the initial.
        UntisAvatar(
            rawImageUrl = null, name = account.username, auth = null, cacheKey = avatarCacheKey(account.username), size = 44.dp,
            color = if (next) Brand.accent else tone.fill, ink = if (next) Brand.onAccent else tone.ink,
        )
        Column(Modifier.weight(1f)) {
            Text(account.title, style = PokyhType.headline, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(account.subtitle(parent = strings().profile.parent), style = PokyhType.footnote, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (editing) {
            Icon(PokyhIcons.delete, contentDescription = strings().profile.removeAccountConfirm, tint = colors.dangerText, modifier = Modifier.size(20.dp))
        } else {
            if (isDefault) Icon(PokyhIcons.starFilled, contentDescription = strings().login.lockDefault, tint = tone.ink, modifier = Modifier.size(16.dp))
            if (!opens) Icon(PokyhIcons.password, contentDescription = strings().profile.needsPassword, tint = colors.textSecondary, modifier = Modifier.size(18.dp))
        }
    }
}

/** Under the accounts: all of them, or another one. */
@Composable
private fun RowScope.MoreTile(icon: ImageVector, label: String, onClick: () -> Unit) {
    val colors = PokyhTheme.colors
    val source = remember { MutableInteractionSource() }
    Row(
        Modifier
            .weight(1f)
            .pressable(source)
            .clip(PokyhShapes.lg)
            .background(colors.cardAlt)
            .pressHighlight(source, PokyhShapes.lg)
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick)
            .height(56.dp)
            .padding(horizontal = PokyhSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.sm, Alignment.CenterHorizontally),
    ) {
        Icon(icon, contentDescription = null, tint = colors.accentText, modifier = Modifier.size(18.dp))
        PokyhFittedText(label, style = PokyhType.callout.copy(fontWeight = FontWeight.SemiBold), color = colors.textPrimary, maxLines = 1)
    }
}

@Composable
private fun AccountSurface(fill: Color, onClick: () -> Unit, content: @Composable RowScope.() -> Unit) {
    val source = remember { MutableInteractionSource() }
    Row(
        Modifier
            .fillMaxWidth()
            .pressable(source)
            .clip(PokyhShapes.lg)
            .background(fill)
            .pressHighlight(source, PokyhShapes.lg)
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .heightIn(min = 68.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        content = content,
    )
}

/**
 * `LocalContext` is not necessarily the Activity itself — Compose can hand back a
 * `ContextWrapper` (theme, locale, config wrappers), and a plain `as?` cast then quietly yields
 * null. That is silent: no biometric authenticator, no prompt, no error. Walk the wrapper chain
 * instead of casting.
 */
private fun Context.findFragmentActivity(): FragmentActivity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is FragmentActivity) return current
        current = current.baseContext
    }
    return null
}

/** What a prompt taken away still has to say arrives within this. */
private const val FORGOTTEN_MS = 300L

/** By then the prompt lies over the app, on the slowest phone too. */
private const val PROMPT_COMES_MS = 2_500L
