package dev.plattnericus.pokyh.ui.lock

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn as animateFadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import android.content.Context
import android.content.ContextWrapper
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.plattnericus.pokyh.core.biometric.BiometricAuthenticator
import dev.plattnericus.pokyh.data.model.SavedAccount
import dev.plattnericus.pokyh.ui.components.MiniBadge
import dev.plattnericus.pokyh.ui.components.UntisAvatar
import dev.plattnericus.pokyh.ui.components.avatarCacheKey
import dev.plattnericus.pokyh.ui.components.PokyhLabel
import dev.plattnericus.pokyh.ui.components.PokyhListCard
import dev.plattnericus.pokyh.ui.components.PokyhMark
import dev.plattnericus.pokyh.ui.components.PokyhRow
import dev.plattnericus.pokyh.ui.components.PokyhSecondaryButton
import dev.plattnericus.pokyh.ui.components.PokyhTextButton
import dev.plattnericus.pokyh.ui.login.AddAccountDialog
import dev.plattnericus.pokyh.ui.profile.PokyhDialog
import dev.plattnericus.pokyh.ui.theme.Brand
import dev.plattnericus.pokyh.ui.theme.PokyhDecorative
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhMotion
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhType
import dev.plattnericus.pokyh.ui.theme.centeredForm
import dev.plattnericus.pokyh.ui.theme.fadeIn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.mutableLongStateOf
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.ui.login.LoginMascotBadge
import dev.plattnericus.pokyh.ui.login.CENTERED_MASCOT_ASPECT
import androidx.compose.foundation.layout.aspectRatio
import dev.plattnericus.pokyh.ui.login.LoginMascotState
import dev.plattnericus.pokyh.ui.login.MascotEvent
import dev.plattnericus.pokyh.ui.login.MascotEventKind

/**
 * Sperrbildschirm. Auto-attempts biometric unlock once on first composition. The saved-accounts
 * list and the "Manuell anmelden" fallback are always shown together (not gated behind a
 * failed-attempt count) — only the status copy above them reacts to repeated biometric failures.
 *
 * Shares [LoginScreen]'s calm auth layout: mark, wordmark, status line, then the accounts as one
 * grouped card. The accounts used to carry their own neutral-gray row color, the only place in
 * the app with a bespoke surface — they're standard rows now.
 */
@Composable
fun LockScreen(viewModel: LockViewModel = hiltViewModel()) {
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val statusTextRaw by viewModel.statusText.collectAsStateWithLifecycle()
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val defaultUsername by viewModel.defaultUsername.collectAsStateWithLifecycle()

    var appeared by rememberSaveable { mutableStateOf(false) }
    val sheetOpen by viewModel.showAddAccount.collectAsStateWithLifecycle()
    val withPassword by viewModel.accountsWithPassword.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf(false) }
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
    val biometricAvailable = viewModel.biometricAvailable && biometricAuthenticator != null
    val showFallback = problem != null || !biometricAvailable
    val t = strings().login
    val cancelLabel = strings().common.cancel
    // The mascot greets whoever comes back, and answers a tap.
    var mascotEvent by remember { mutableStateOf<MascotEvent?>(null) }
    var taps by remember { mutableLongStateOf(0L) }

    fun attemptUnlock(username: String? = null) {
        val authenticator = biometricAuthenticator
        val target = username ?: defaultUsername?.takeIf { name -> accounts.any { it.username == name } } ?: accounts.firstOrNull()?.username
        if (username != null && username !in withPassword) {
            // Nothing stored that biometrics could open.
            viewModel.enterPassword(username)
        } else if (authenticator != null && biometricAvailable) {
            if (promptOpen || busy) return
            promptOpen = true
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

    LaunchedEffect(Unit) {
        if (!appeared) {
            appeared = true
            // After a crash its report comes first: were the prompt itself the crash, the report
            // could otherwise never be sent. A tap on an account still unlocks right away.
            dev.plattnericus.pokyh.core.diagnostics.CrashLog.waiting.first { !it }
            // Behind a tapped notification: the account it is about.
            val wanted = dev.plattnericus.pokyh.core.notifications.NotificationRoute.account.value
            attemptUnlock(wanted?.let { name -> viewModel.accounts.value.firstOrNull { it.username.equals(name, ignoreCase = true) }?.username })
        }
    }
    // Signing in by hand: the failed unlock's message no longer applies.
    LaunchedEffect(sheetOpen) {
        if (sheetOpen) {
            problem = null
            editing = false
        }
    }
    LaunchedEffect(problem) {
        if (problem != null) mascotEvent = MascotEvent(MascotEventKind.Error, System.currentTimeMillis())
    }
    // Back after an unlock, the mascot does not repeat what it did before it.
    LaunchedEffect(busy) { if (busy) mascotEvent = null }

    val statusText = when {
        busy -> statusTextRaw.ifEmpty { t.signingIn }
        problem != null -> problem + "\n" + t.lockChoose
        showFallback -> t.lockUnavailable + "\n" + t.lockChoose
        else -> t.lockPrompt
    }

    // See LoginScreen — these two screens are outside the tab shell's Scaffold and own their insets.
    BoxWithConstraints(Modifier.fillMaxSize().background(PokyhTheme.colors.bg).systemBarsPadding()) {
        // At least the screen's height, so the weights centre it; taller (many accounts, a small or
        // turned phone) it scrolls instead of losing its ends.
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .centeredForm()
                .padding(horizontal = PokyhSpacing.screenH),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(1f))

            // The mascot, as on the sign-in screen, while the accounts are offered; the mark with
            // the unlock turning around it while one signs in.
            // One fixed room for both, each centred in it: the crossfade's box used to take the
            // mascot's size and put the smaller mark at its top left, until the mascot was gone
            // and the box shrank — the mark jumped to the middle and everything below moved up.
            Crossfade(
                targetState = busy,
                label = "lockMark",
                modifier = Modifier.widthIn(max = 320.dp).fillMaxWidth().aspectRatio(CENTERED_MASCOT_ASPECT).fadeIn(),
            ) { unlocking ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (unlocking) {
                        UnlockMark(busy = true)
                    } else {
                        LoginMascotBadge(
                            state = LoginMascotState(event = mascotEvent, welcomeBack = true),
                            modifier = Modifier.fillMaxWidth(),
                            onTap = { taps++; mascotEvent = MascotEvent(MascotEventKind.Tap, taps) },
                            maxWidth = 320.dp,
                            centered = true,
                        )
                    }
                }
            }
            Spacer(Modifier.height(PokyhSpacing.xl))
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(PokyhSpacing.sm),
                modifier = Modifier.fadeIn(delayMillis = 50),
            ) {
                Text("POKYH", style = PokyhType.wordmark, color = PokyhTheme.colors.textPrimary)
                // As wide as the column, so a message of another length crossfades in the middle
                // instead of at the left edge of the one before it.
                Crossfade(targetState = statusText, label = "lockStatus", modifier = Modifier.fillMaxWidth()) { text ->
                    Text(
                        text = text,
                        style = PokyhType.callout,
                        color = if (showFallback) Brand.danger else PokyhTheme.colors.textSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                AnimatedVisibility(visible = !busy && passwordAccount != null) {
                    PokyhTextButton(
                        text = t.lockWithPassword,
                        icon = PokyhIcons.password,
                        onClick = { passwordAccount?.let(viewModel::enterPassword) },
                    )
                }
            }

            Spacer(Modifier.height(PokyhSpacing.xxxl))

            // While an unlock is in flight the screen is the mark, the wordmark and the status
            // line — nothing else. Leaving the account list, the "oder" rule and "Manuell
            // anmelden" on screen offered three things to tap that would all be ignored, and
            // made a two-second wait look like a menu. They fade back in if it fails.
            AnimatedVisibility(
                visible = !busy,
                enter = animateFadeIn(tween(PokyhMotion.durationStandard)) +
                    expandVertically(tween(PokyhMotion.durationStandard)),
                exit = fadeOut(tween(PokyhMotion.durationFast)) +
                    shrinkVertically(tween(PokyhMotion.durationStandard)),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (accounts.isNotEmpty()) {
                        AccountChooser(
                            accounts = accounts,
                            defaultUsername = defaultUsername,
                            withPassword = if (biometricAvailable) withPassword else emptySet(),
                            editing = editing,
                            onEdit = { editing = !editing },
                            onSelect = { acc -> if (editing) accountToRemove = acc else attemptUnlock(acc.username) },
                            modifier = Modifier.fadeIn(delayMillis = 150),
                        )
                        Spacer(Modifier.height(PokyhSpacing.xl))
                        OrDivider(
                            modifier = Modifier
                                .widthIn(max = 320.dp)
                                .fillMaxWidth()
                                .fadeIn(delayMillis = 150),
                        )
                        Spacer(Modifier.height(PokyhSpacing.xl))
                    }

                    PokyhSecondaryButton(
                        text = t.lockManual,
                        onClick = viewModel::addAccount,
                        icon = PokyhIcons.password,
                        modifier = Modifier
                            .widthIn(max = 300.dp)
                            .fillMaxWidth()
                            .fadeIn(delayMillis = 150),
                    )
                }
            }

            Spacer(Modifier.weight(1f))

            AnimatedVisibility(
                visible = !busy,
                enter = animateFadeIn(tween(PokyhMotion.durationStandard)),
                exit = fadeOut(tween(PokyhMotion.durationFast)),
            ) {
                PokyhTextButton(
                    text = t.lockAddOther,
                    icon = PokyhIcons.addAccount,
                    onClick = viewModel::addAccount,
                    modifier = Modifier
                        .padding(bottom = PokyhSpacing.xxl)
                        .fadeIn(delayMillis = 200),
                )
            }
        }
    }

    if (sheetOpen) AddAccountDialog(onDismiss = viewModel::closeAddAccount)

    accountToRemove?.let { acc ->
        val p = strings().profile
        PokyhDialog(
            title = p.removeAccountTitle,
            body = p.removeAccountBody(acc.title),
            onDismiss = { accountToRemove = null },
            confirmLabel = p.removeAccountConfirm,
            confirmColor = Brand.danger,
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

/**
 * The mark, with the unlock in progress drawn *around* it.
 *
 * The old loading state was a stock spinner parked in the gap below the wordmark: it appeared
 * from nothing, pushed the whole column down as it did, and sat unrelated to anything. This
 * puts the waiting where the eye already is — two counter-rotating arcs sweeping the mark, plus
 * a slow breath on the mark itself — so the screen doesn't reflow at all when an unlock starts,
 * and the motion reads as "this is working on it" rather than "something new appeared".
 *
 * Every value is an [animateFloatAsState] toward a target rather than a start/stop animation, so
 * an unlock that resolves in 200ms eases out instead of cutting.
 */
@Composable
private fun UnlockMark(busy: Boolean, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "unlock")
    val sweep by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1500, easing = LinearEasing), RepeatMode.Restart),
        label = "unlockSweep",
    )
    // Ring opacity and the mark's breath both follow the flag, so they ease in and out with it.
    val progress by animateFloatAsState(
        targetValue = if (busy) 1f else 0f,
        animationSpec = tween(PokyhMotion.durationStandard, easing = FastOutSlowInEasing),
        label = "unlockProgress",
    )
    val breath by animateFloatAsState(
        targetValue = if (busy) 1.04f else 1f,
        animationSpec = PokyhMotion.springSmooth(),
        label = "unlockBreath",
    )

    val markSize = 84.dp
    val ringInset = PokyhSpacing.md
    val accent = Brand.accent

    Box(
        modifier = modifier.size(markSize + ringInset * 2),
        contentAlignment = Alignment.Center,
    ) {
        if (progress > 0.01f) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = 3.dp.toPx()
                val inset = stroke / 2f
                val arcSize = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke)
                val topLeft = androidx.compose.ui.geometry.Offset(inset, inset)
                // Track, then two arcs turning opposite ways — a single arc at this diameter
                // reads as a slowly tipping line rather than as motion.
                drawArc(
                    color = accent.copy(alpha = 0.14f * progress),
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
                drawArc(
                    color = accent.copy(alpha = progress),
                    startAngle = sweep,
                    sweepAngle = 96f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
                drawArc(
                    color = accent.copy(alpha = 0.45f * progress),
                    startAngle = -sweep * 0.65f + 180f,
                    sweepAngle = 52f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
        }
        // Round, like the ring turning around it: the mark's square corners would stick out of it.
        PokyhMark(
            size = markSize,
            modifier = Modifier
                .graphicsLayer { scaleX = breath; scaleY = breath }
                .clip(androidx.compose.foundation.shape.CircleShape),
        )
    }
}

@Composable
private fun OrDivider(modifier: Modifier = Modifier) {
    val lineColor = PokyhTheme.colors.border
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.md),
    ) {
        HorizontalDivider(modifier = Modifier.weight(1f), color = lineColor)
        Text(strings().login.lockOr, style = PokyhType.caption, color = PokyhTheme.colors.textTertiary)
        HorizontalDivider(modifier = Modifier.weight(1f), color = lineColor)
    }
}

@Composable
private fun AccountChooser(
    accounts: List<SavedAccount>,
    defaultUsername: String?,
    /** The accounts biometrics can open; the others ask for their password. */
    withPassword: Set<String>,
    editing: Boolean,
    onEdit: () -> Unit,
    onSelect: (SavedAccount) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.widthIn(max = 340.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(PokyhSpacing.md),
    ) {
        // Side by side, not one laid over the other: together they are wider than a small phone in
        // some languages, and then the label wraps instead of running into the button.
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            PokyhLabel(strings().login.lockSaved, modifier = Modifier.weight(1f).padding(start = PokyhSpacing.lg))
            PokyhTextButton(
                text = if (editing) strings().common.done else strings().common.edit,
                onClick = onEdit,
            )
        }
        PokyhListCard(items = accounts) { acc ->
            PokyhRow(
                title = acc.title,
                subtitle = acc.subtitle(parent = strings().profile.parent),
                onClick = { onSelect(acc) },
                showChevron = !editing,
                // No session exists yet on the Lock screen, so nothing can load live — the picture
                // stored the last time this account was signed in shows, or its initial.
                leading = {
                    UntisAvatar(
                        rawImageUrl = null,
                        name = acc.username,
                        auth = null,
                        cacheKey = avatarCacheKey(acc.username),
                        size = 36.dp,
                        color = PokyhDecorative.periwinkle(PokyhTheme.colors.isDark).fill,
                        ink = PokyhDecorative.periwinkle(PokyhTheme.colors.isDark).ink,
                    )
                },
                trailing = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.sm),
                    ) {
                        if (editing) {
                            Icon(
                                imageVector = PokyhIcons.delete,
                                contentDescription = strings().profile.removeAccountConfirm,
                                tint = Brand.danger,
                                modifier = Modifier.size(18.dp),
                            )
                        } else {
                            if (acc.username == defaultUsername) {
                                MiniBadge(strings().login.lockDefault, Brand.accent, icon = PokyhIcons.starFilled)
                            }
                            val opens = acc.username in withPassword
                            Icon(
                                imageVector = if (opens) PokyhIcons.biometrics else PokyhIcons.password,
                                contentDescription = if (opens) null else strings().profile.needsPassword,
                                tint = PokyhTheme.colors.textTertiary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                },
            )
        }
    }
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
