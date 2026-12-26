package dev.plattnericus.pokyh.ui.login

import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.wrapContentHeight
import dev.plattnericus.pokyh.ui.stage.WorkWords
import dev.plattnericus.pokyh.ui.stage.Wordmark
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.core.util.WordFilter
import dev.plattnericus.pokyh.data.backend.BackendClient
import dev.plattnericus.pokyh.data.model.School
import dev.plattnericus.pokyh.state.AppState
import dev.plattnericus.pokyh.ui.clean.Mood
import dev.plattnericus.pokyh.ui.clean.Moods
import dev.plattnericus.pokyh.ui.clean.Spring
import dev.plattnericus.pokyh.ui.clean.at
import dev.plattnericus.pokyh.ui.components.PixelIcon
import dev.plattnericus.pokyh.ui.components.PokyhIconButton
import dev.plattnericus.pokyh.ui.components.PokyhPrimaryButton
import dev.plattnericus.pokyh.ui.components.PokyhTextButton
import dev.plattnericus.pokyh.ui.components.PokyhTextField
import dev.plattnericus.pokyh.ui.components.WebSwitch
import dev.plattnericus.pokyh.ui.stage.Say
import dev.plattnericus.pokyh.ui.stage.Seat
import dev.plattnericus.pokyh.ui.stage.Stage
import dev.plattnericus.pokyh.ui.stage.StageScaffold
import dev.plattnericus.pokyh.ui.stage.THINGS
import dev.plattnericus.pokyh.ui.stage.lerp
import dev.plattnericus.pokyh.ui.stage.now
import dev.plattnericus.pokyh.ui.stage.stageWorks
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhType
import dev.plattnericus.pokyh.ui.theme.rememberHaptics
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

/**
 * Signing in, on the mascot's stage: a welcome (the first time), the school, the account. All of it
 * is one sheet whose contents change; the mascot stays, looks out from behind the field that is
 * typed in, and takes over the whole stage while the app signs in.
 *
 * The same for the first account, another one and a password that is due again; those begin where
 * something is left to be asked.
 */
private enum class Step { Welcome, School, Account }

private const val SCHOOL = "school"
private const val USER = "user"
private const val PASSWORD = "password"

/** Something it does and says for a moment, over what it does anyway. */
private class Moment(val mood: Mood, val words: String?, val millis: Long)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SignInFlow(stage: Stage, isAdditional: Boolean, onCancel: () -> Unit, viewModel: LoginViewModel) {
    val t = strings().login
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    val search by viewModel.search.collectAsStateWithLifecycle()
    val options by viewModel.loginOptions.collectAsStateWithLifecycle()
    val prefill by viewModel.prefillUsername.collectAsStateWithLifecycle()
    val prompt by viewModel.passwordPrompt.collectAsStateWithLifecycle()

    var school by remember { mutableStateOf(viewModel.rememberedSchool) }
    var step by rememberSaveable {
        mutableStateOf(
            when {
                !isAdditional && prefill == null && viewModel.firstRun -> Step.Welcome
                prefill != null || viewModel.rememberedSchool != null -> Step.Account
                else -> Step.School
            },
        )
    }
    val first = remember { step }
    var query by rememberSaveable { mutableStateOf("") }
    var username by rememberSaveable { mutableStateOf("") }
    // Only in memory: saved state leaves the app.
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var save by rememberSaveable { mutableStateOf(true) }
    /** The field that was left empty. */
    var missing by remember { mutableStateOf<String?>(null) }
    var refusals by remember { mutableIntStateOf(0) }
    var focus by remember { mutableStateOf<String?>(null) }
    var moment by remember { mutableStateOf<Moment?>(null) }
    // Sent off: the keyboard, the sheet and the mascot leave in one move, not one after the other.
    var sent by remember { mutableStateOf(false) }
    LaunchedEffect(sent, ui.busy) { if (sent && !ui.busy) { delay(900); sent = false } }
    val working = stageWorks(stage, ui.busy || sent, failed = ui.error != null, patience = 0)
    var officeOpen by remember { mutableStateOf(false) }
    var resetting by rememberSaveable { mutableStateOf(false) }
    val passwordFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        viewModel.clearError()
        // Brought back without its school (the app was closed in between): ask for it again.
        if (school == null && step == Step.Account && prefill == null) step = Step.School
    }
    LaunchedEffect(prefill) {
        val name = prefill ?: return@LaunchedEffect
        username = name
        step = Step.Account
        // A saved account signs in at its own school; an older one without any at the default one.
        if (viewModel.hasAccount(name)) school = viewModel.schoolOf(name) ?: School.Default
        if (school == null) step = Step.School
    }
    LaunchedEffect(school) { viewModel.loadLoginOptions(school) }

    // Closing the keyboard is done with the field, too: the form is whole again.
    val typing = WindowInsets.isImeVisible
    var typed by remember { mutableStateOf(false) }
    LaunchedEffect(typing) {
        if (typed && !typing) focusManager.clearFocus()
        typed = typing
    }

    // ── Where the mascot is and what it feels ──

    // What was found is looked at from the search, too, when the keyboard is gone again.
    val searching = step == Step.School && (focus == SCHOOL || query.isNotBlank())
    LaunchedEffect(focus, searching, step, working) {
        if (working) return@LaunchedEffect
        val key = focus ?: SCHOOL.takeIf { searching }
        // From one field to the next there is a moment without any.
        if (key == null) delay(70)
        stage.sit(if (key != null) Seat.Field(key) else Seat.Edge)
    }
    val answer = (search as? LoginViewModel.Search.Result)?.answer
    val rude = WordFilter.isOffensive(username.trim())
    val feels = moment?.mood ?: when {
        step == Step.Welcome -> null
        step == Step.School -> when {
            query.isBlank() || answer == null -> if (focus == SCHOOL) Moods.search else Moods.scan
            answer is BackendClient.SchoolSearch.Done && answer.schools.isNotEmpty() -> Moods.found
            answer is BackendClient.SchoolSearch.Done || answer == BackendClient.SchoolSearch.Failed -> Moods.nothingFound
            else -> Moods.search
        }
        focus == PASSWORD -> if (showPassword) Moods.peek else Moods.coverEyes
        rude -> Moods.angry
        focus == USER -> Moods.reading
        username.isNotBlank() && password.isNotBlank() && ui.error == null -> Moods.thumbsUp
        else -> Moods.calm
    }
    LaunchedEffect(feels, working) { if (feels != null && !working) stage.feel(feels) }
    LaunchedEffect(moment) { moment?.let { delay(it.millis); moment = null } }
    // Its eyes follow what is written.
    val written = when (focus) { SCHOOL -> query.length; USER -> username.length; PASSWORD -> if (showPassword) password.length else -1; else -> -1 }
    LaunchedEffect(written) { if (written < 0) stage.film.gazeFree() else stage.film.gaze(lerp(-1f, 0.35f, (written / 24f).coerceAtMost(1f)), 1f) }
    val name = username.trim()
    val says = when {
        working -> null
        moment != null -> moment?.words?.let { Say(it) }
        step == Step.Welcome -> Say(t.mascotHello)
        step == Step.Account && rude -> Say(t.mascotAngry)
        step == Step.Account && name.isNotEmpty() && ui.error == null -> Say(t.mascotHelloName(name.take(24).replaceFirstChar(Char::uppercase)), "hello")
        else -> null
    }
    LaunchedEffect(says?.key, says?.words, working) { if (!working) stage.say = says }

    if (step == Step.Welcome) LaunchedEffect(Unit) {
        delay(500)
        while (true) {
            stage.feel(Moods.wave, again = true); delay(2600)
            stage.feel(Moods.calm); delay(3400)
            stage.feel(Moods.lookLeft); delay(1100)
            stage.feel(Moods.lookRight); delay(1100)
            stage.feel(Moods.calm); delay(3600)
        }
    }

    // ── Signing in ──

    LaunchedEffect(working) { if (working) officeOpen = false }
    LaunchedEffect(ui.error) {
        if (ui.error == null) return@LaunchedEffect
        sent = false
        haptics.refused()
        refusals++
        moment = Moment(Moods.ohNo, t.mascotOops, 2600)
    }
    val stillAsked by viewModel.showAddAccount.collectAsStateWithLifecycle()
    LaunchedEffect(isAdditional, stillAsked) { if (isAdditional && !stillAsked) onCancel() }

    fun submit() {
        missing = when {
            username.isBlank() -> USER
            password.isBlank() -> PASSWORD
            else -> null
        }
        if (missing != null) {
            refusals++
            haptics.refused()
            return
        }
        sent = true
        focusManager.clearFocus()
        IntroPrefs.markSeen(context)
        viewModel.submit(username.trim(), password, save, school)
    }

    fun pick(picked: School) {
        haptics.picked()
        focusManager.clearFocus()
        school = picked
        viewModel.pickSchool(picked)
        step = Step.Account
        moment = Moment(Moods.thumbsUp, t.reactSchoolSub, 2400)
        scope.launch { delay(400); query = ""; viewModel.searchSchools("") }
    }

    val canGoBack = step != first && !(step == Step.School && first == Step.Account && school == null)
    fun back() {
        if (ui.busy) return
        focusManager.clearFocus()
        viewModel.clearError()
        missing = null
        when {
            canGoBack && step == Step.Account -> step = Step.School
            canGoBack && first == Step.Account -> step = Step.Account
            canGoBack -> step = Step.Welcome
            isAdditional -> onCancel()
        }
    }
    BackHandler(enabled = !ui.busy && (canGoBack || isAdditional)) { back() }

    // Several characters at once is the phone filling the form in: it is surprised, then glad.
    fun filled(old: String, new: String) {
        stage.key()
        if (missing != null) missing = null
        if (new.length - old.length >= 3 && moment == null) moment = Moment(Moods.startled, null, 800)
    }

    StageScaffold(
        stage = stage,
        full = searching,
        away = working,
        picture = step == Step.Welcome,
        bar = {
            AnimatedVisibility(visible = !working && (canGoBack || isAdditional), enter = fadeIn(tween(180)), exit = fadeOut(tween(120))) {
                PokyhIconButton(
                    icon = if (canGoBack) PokyhIcons.back else PokyhIcons.close,
                    contentDescription = if (canGoBack) t.introBack else strings().common.close,
                    onClick = ::back,
                    size = 44.dp,
                    iconSize = 22.dp,
                )
            }
        },
        behind = {
            Wordmark(stage, shown = step == Step.Welcome && !working)
            WelcomeThings(stage, shown = step == Step.Welcome && !working)
            AnimatedVisibility(visible = working, enter = fadeIn(tween(220, delayMillis = 260)), exit = fadeOut(tween(90))) {
                Box(Modifier.fillMaxSize()) { WorkWords(stage, ui.statusText, register = school?.isRegister == true) }
            }
        },
        footer = {
            AnimatedContent(targetState = step, transitionSpec = { calm() }, label = "signInKey") { s ->
                Column(Modifier.fillMaxWidth().padding(horizontal = PokyhSpacing.xxl).padding(top = if (s == Step.School) 0.dp else 12.dp, bottom = if (s == Step.School) 0.dp else 16.dp)) {
                    when (s) {
                        Step.Welcome -> {
                            PokyhPrimaryButton(t.introStart, onClick = { haptics.picked(); IntroPrefs.markSeen(context); step = if (school != null) Step.Account else Step.School }, modifier = Modifier.fillMaxWidth())
                        }
                        Step.School -> Unit
                        Step.Account -> if (options?.password != false) {
                            PokyhPrimaryButton(t.signIn, onClick = ::submit, loading = ui.busy, modifier = Modifier.fillMaxWidth())
                        } else {
                            PokyhPrimaryButton(t.office, onClick = { officeOpen = true }, loading = ui.busy, modifier = Modifier.fillMaxWidth())
                        }
                    }
                    AnimatedVisibility(s != Step.School && focus == null, enter = fadeIn(tween(200, delayMillis = 90)) + expandVertically(), exit = fadeOut(tween(90)) + shrinkVertically()) { FinePrint(Modifier.padding(top = 12.dp)) }
                }
            }
        },
    ) {
        AnimatedContent(targetState = step, transitionSpec = { calm() }, label = "signInStep") { s ->
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = PokyhSpacing.xxl)) {
                // The mascot's paws lie over the sheet's edge: the words begin below them.
                Spacer(Modifier.height(36.dp))
                when (s) {
                    Step.Welcome -> {
                        Text(t.welcomeTitle, style = PokyhType.display, color = PokyhTheme.colors.textPrimary, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().semantics { heading() })
                        Spacer(Modifier.height(12.dp))
                        Text(t.welcomeSub, style = PokyhType.body, color = PokyhTheme.colors.textSecondary, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(20.dp))
                    }
                    Step.School -> {
                        AnimatedContent(searching, transitionSpec = { calm() }, label = "schoolTitle") { short -> Column(Modifier.fillMaxWidth()) { Title(if (short) t.schoolYours else t.introSchoolTitle, null) } }
                        SchoolStep(
                            query = query,
                            onQuery = { stage.key(); query = it; viewModel.searchSchools(it) },
                            search = search,
                            last = school ?: viewModel.rememberedSchool,
                            onPick = ::pick,
                            onFocusChange = { has -> if (has) focus = SCHOOL else if (focus == SCHOOL) focus = null },
                            onPlaced = { stage.field(SCHOOL, it) },
                        )
                        Spacer(Modifier.height(24.dp))
                    }
                    Step.Account -> {
                        val reason = when (prompt?.reason) {
                            AppState.PromptReason.WrongPassword -> t.promptWrong
                            AppState.PromptReason.WrongKey -> t.promptWrongKey
                            AppState.PromptReason.SignedOutElsewhere -> t.promptSignedOut
                            AppState.PromptReason.Missing, null -> null
                        }
                        Title(if (prompt == null) t.signIn else t.promptTitle, reason, action = if (school == null) null else { { Quiet(t.schoolOther) { focusManager.clearFocus(); step = Step.School } } })
                        // It stays while one types: nothing above the fields moves then.
                        AnimatedVisibility(school != null, enter = fadeIn(tween(200, delayMillis = 90)) + expandVertically(), exit = fadeOut(tween(110)) + shrinkVertically()) {
                            school?.let { SchoolLine(it) }
                        }
                        AnimatedVisibility(options?.password != false, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                            Column(Modifier.shaken(refusals)) {
                                Spacer(Modifier.height(20.dp))
                                PokyhTextField(
                                    value = username,
                                    onValueChange = { filled(username, it); username = it },
                                    placeholder = t.username,
                                    enabled = !ui.busy,
                                    modifier = Modifier.fillMaxWidth(),
                                    onFocusChange = { has -> if (has) focus = USER else if (focus == USER) focus = null },
                                    onPlaced = { stage.field(USER, it) },
                                    contentType = ContentType.Username,
                                    error = if (missing == USER) t.errUserMissing else null,
                                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Text, capitalization = KeyboardCapitalization.None, imeAction = ImeAction.Next),
                                    keyboardActions = KeyboardActions(onNext = { passwordFocus.requestFocus() }),
                                )
                                // Room for the mascot to look out over the password.
                                Spacer(Modifier.height(26.dp))
                                PokyhTextField(
                                    value = password,
                                    onValueChange = { filled(password, it); password = it; if (ui.error != null) viewModel.clearError() },
                                    placeholder = t.password,
                                    enabled = !ui.busy,
                                    isPassword = true,
                                    passwordVisible = showPassword,
                                    modifier = Modifier.fillMaxWidth(),
                                    focusRequester = passwordFocus,
                                    onFocusChange = { has -> if (has) focus = PASSWORD else if (focus == PASSWORD) focus = null },
                                    onPlaced = { stage.field(PASSWORD, it) },
                                    contentType = ContentType.Password,
                                    error = if (missing == PASSWORD) t.errPasswordMissing else ui.error,
                                    trailing = {
                                        PokyhIconButton(
                                            icon = if (showPassword) PokyhIcons.hidePassword else PokyhIcons.showPassword,
                                            contentDescription = if (showPassword) t.hidePassword else t.showPassword,
                                            onClick = { showPassword = !showPassword },
                                            tint = PokyhTheme.colors.textTertiary,
                                            size = 40.dp,
                                            iconSize = 19.dp,
                                        )
                                    },
                                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password, capitalization = KeyboardCapitalization.None, imeAction = ImeAction.Go),
                                    keyboardActions = KeyboardActions(onGo = { submit() }),
                                )
                                Quiet(t.forgotPassword, Modifier.align(Alignment.End).padding(top = 4.dp).offset(x = 12.dp)) { resetting = true }
                            }
                        }
                        if (viewModel.biometricAvailable) SaveRow(t.saveBiometric, save) { save = it }
                        AnimatedVisibility(options?.office365 == true && options?.password != false, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                            OfficeButton(onClick = { focusManager.clearFocus(); officeOpen = true }, modifier = Modifier.padding(top = 12.dp))
                        }
                        Spacer(Modifier.height(4.dp))
                    }
                }
            }
        }
    }

    // A password that is due again: straight to it.
    LaunchedEffect(prefill, school) {
        if (prefill != null && school != null) { delay(650); runCatching { passwordFocus.requestFocus() } }
    }

    if (resetting) PasswordResetSheet(viewModel = viewModel, initialUsername = username, onDismiss = { resetting = false }, school = school)
    val officeSchool = school
    if (officeOpen && officeSchool != null) {
        OfficeSignInSheet(
            school = officeSchool,
            initialUser = username,
            busy = ui.busy,
            error = ui.error,
            onSubmit = { u, k ->
                username = u
                viewModel.submit(u, dev.plattnericus.pokyh.data.untis.AppKey.PREFIX + k, save, officeSchool)
            },
            onDismiss = { officeOpen = false },
        )
    }
}

/** One thing after the other in the same place: the old one is gone before the new one is there, the sheet follows. */
internal fun calm() = ContentTransform(
    fadeIn(tween(200, delayMillis = 110)),
    fadeOut(tween(110)),
    sizeTransform = SizeTransform(clip = false) { _, _ -> spring(dampingRatio = 1f, stiffness = 340f) },
)

@Composable
internal fun Title(title: String, sub: String?, action: @Composable (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = PokyhType.title1, color = PokyhTheme.colors.textPrimary, modifier = Modifier.weight(1f).semantics { heading() })
        // No taller than the words beside it, and its own words end where the fields do.
        if (action != null) Box(Modifier.height(32.dp).wrapContentHeight(unbounded = true).offset(x = 12.dp)) { action() }
    }
    if (sub != null) Text(sub, style = PokyhType.callout, color = PokyhTheme.colors.textSecondary, modifier = Modifier.padding(top = 6.dp))
    Spacer(Modifier.height(16.dp))
}

@Composable
private fun Quiet(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    PokyhTextButton(text, onClick, modifier)
}

@Composable
internal fun SaveRow(text: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(PokyhIcons.biometrics, contentDescription = null, tint = PokyhTheme.colors.textSecondary, modifier = Modifier.size(20.dp))
        Text(text, style = PokyhType.callout, color = PokyhTheme.colors.textPrimary, modifier = Modifier.weight(1f))
        WebSwitch(on, onChange, name = text)
    }
}

/** A short shake of the head for what was refused. */
@Composable
internal fun Modifier.shaken(times: Int): Modifier {
    val p = remember { Animatable(1f) }
    LaunchedEffect(times) { if (times > 0) { p.snapTo(0f); p.animateTo(1f, tween(420)) } }
    return graphicsLayer { translationX = sin(p.value * PI.toFloat() * 5) * (1 - p.value) * 9.dp.toPx() }
}

/** What the app is for, around the mascot on the welcome. */
@Composable
private fun BoxScope.WelcomeThings(stage: Stage, shown: Boolean) {
    THINGS.forEachIndexed { i, icon ->
        val there = remember { Animatable(0f) }
        LaunchedEffect(shown) {
            if (shown) { if (!stage.still) delay(900L + i * 140L); there.animateTo(1f, tween(460, easing = { Spring.at(it) })) } else there.animateTo(0f, tween(170))
        }
        Box(
            Modifier
                .align(Alignment.TopStart)
                .size(WELCOME_THING)
                .graphicsLayer {
                    val t = stage.now()
                    val p = stage.where(t)
                    if (p == null || there.value <= 0f) { alpha = 0f; return@graphicsLayer }
                    // In an arc over its head: two on either side, what it says between them.
                    val side = if (i % 2 == 0) -1 else 1
                    val upper = i < 2
                    val u = p.unit
                    val drift = if (stage.still) 0f else sin((t / 5.2f + i * 0.27f) * 2 * PI.toFloat()) * 4.dp.toPx()
                    val head = (if (stage.panel != null) p.y else stage.sheetTop) - 32 * u
                    // The outer ones stay on the screen, however narrow it is.
                    val wide = (if (stage.panel != null) stage.panel!!.width else stage.width) / 2 - 46.dp.toPx()
                    translationX = p.x + side * minOf((if (upper) 11.6f else 20.6f) * u, wide) - size.width / 2
                    translationY = head + (if (upper) -10f else 0.6f) * u - size.height / 2 + drift
                    scaleX = there.value; scaleY = there.value
                    rotationZ = side * (if (upper) 8f else 14f)
                    alpha = (there.value * 2).coerceAtMost(1f)
                },
        ) { PixelIcon(icon, size = WELCOME_THING) }
    }
}

private val WELCOME_THING = 70.dp
