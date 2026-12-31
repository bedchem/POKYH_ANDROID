package dev.plattnericus.pokyh.ui

import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.runtime.CompositionLocalProvider
import dev.plattnericus.pokyh.core.calm.FirstPage
import dev.plattnericus.pokyh.core.calm.LocalFirstPage
import dev.plattnericus.pokyh.ui.theme.onePicture
import dev.plattnericus.pokyh.ui.navigation.PokyhDestinations
import dev.plattnericus.pokyh.core.notifications.NotificationRoute
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.unit.dp
import dev.plattnericus.pokyh.ui.stage.Opening
import androidx.compose.ui.graphics.Color
import dev.plattnericus.pokyh.ui.home.firstNameOf
import dev.plattnericus.pokyh.ui.stage.rememberStage
import dev.plattnericus.pokyh.ui.stage.StageWorking
import dev.plattnericus.pokyh.ui.stage.StageOpening
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import dev.plattnericus.pokyh.core.notifications.NoticePages
import dev.plattnericus.pokyh.core.update.AppUpdater
import dev.plattnericus.pokyh.state.AppState
import dev.plattnericus.pokyh.ui.update.UpdateDialogHost
import dev.plattnericus.pokyh.ui.update.UpdateViewModel
import dev.plattnericus.pokyh.ui.navigation.AppTab
import dev.plattnericus.pokyh.ui.components.OfflineNotice
import dev.plattnericus.pokyh.ui.navigation.PokyhBottomNav
import dev.plattnericus.pokyh.ui.navigation.PokyhNavHost
import dev.plattnericus.pokyh.ui.navigation.PokyhNavItem
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/**
 * Root composable. Switches between the Login/Lock screens and the authed 5-tab shell by
 * [AppState.phase], and layers the switching/offline overlays above everything.
 *
 * [appState] is field-injected by Hilt in `MainActivity` (it's a plain singleton, not a
 * `@HiltViewModel`, so it can't be fetched with `hiltViewModel()` from inside a composable) and
 * threaded down as a parameter from there.
 */
@Composable
fun PokyhApp(appState: AppState) {
    val phase by appState.phase.collectAsStateWithLifecycle()
    val busy by appState.busy.collectAsStateWithLifecycle()
    val isOffline by appState.isOffline.collectAsStateWithLifecycle()
    val offlineReason by appState.offlineReason.collectAsStateWithLifecycle()
    val statusText by appState.statusText.collectAsStateWithLifecycle()
    val serviceStates by appState.serviceStates.collectAsStateWithLifecycle()
    val deviceOnline by appState.deviceOnline.collectAsStateWithLifecycle()

    // Everything around signing in happens on one stage (ui/stage), up to the app opening.
    val stage = rememberStage()
    // With reduced motion there is no scene in between: the app is open as soon as it can be.
    val still = stage.still
    // How the app opens after Login/Lock; null once it is open. Decided with the phase itself, so
    // there is no frame of the app before the stage's last scene.
    val before = remember { arrayOfNulls<AppState.Phase>(1) }
    val opening = remember(phase) {
        val from = before[0]
        before[0] = phase
        mutableStateOf(
            when {
                phase != AppState.Phase.Authed || still -> null
                from == null -> Opening.Again.takeIf { stage.starting }
                from == AppState.Phase.Lock -> Opening.Unlocked
                else -> Opening.SignedIn
            },
        )
    }
    // Behind the stage's last scene the app is built when the scene says so (StageOpening).
    var built by remember(phase) { mutableStateOf(opening.value == null || opening.value == Opening.Again) }
    // And it opens once all of its first page is there.
    val firstPage = remember(phase) { FirstPage() }
    // Otherwise the scene leaves the stage as it was in the beginning.
    if (still) LaunchedEffect(phase) { if (phase == AppState.Phase.Authed) stage.reset() }
    // The logo comes alive and leaps to where the mascot is wanted.
    LaunchedEffect(Unit) {
        if (!stage.starting || opening.value != null) return@LaunchedEffect
        stage.wake()
        stage.begin()
    }
    val stageContext = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(phase) { dev.plattnericus.pokyh.core.diagnostics.CrashLog.stage(stageContext, phase.toString().lowercase()) }
    // Another account from the profile: the sign-in comes over the app, and opens it when it worked.
    val wantsAccount by appState.showAddAccount.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }
    LaunchedEffect(wantsAccount, phase) {
        if (phase != AppState.Phase.Authed) {
            adding = false
        } else if (wantsAccount) {
            stage.reset()
            adding = true
        } else if (adding) {
            if (stage.worksAt >= 0) opening.value = Opening.SignedIn
            adding = false
        }
    }

    // Held sideways, everything keeps clear of the camera and the navigation buttons at the sides.
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
        // An account saved from before this version: first a one-time greeting and its school to
        // confirm, *then* whatever comes next (the lock screen, the app, or the sign-in form if a
        // password is due anyway). Shown instead of that screen, so the lock screen's fingerprint
        // prompt waits for it. The sign-in itself is never touched.
        val context = androidx.compose.ui.platform.LocalContext.current
        val accounts by appState.accounts.collectAsStateWithLifecycle()
        val session by appState.session.collectAsStateWithLifecycle()
        // Read again on every phase change and with the first account: a first sign-in marked it seen.
        var welcomed by remember(phase, accounts.isEmpty()) { mutableStateOf(dev.plattnericus.pokyh.ui.login.IntroPrefs.seen(context)) }
        val greet = !welcomed && accounts.isNotEmpty() && opening.value == null
        if (greet) {
            val account = accounts.firstOrNull { it.username.equals(session?.username, ignoreCase = true) }
                ?: accounts.firstOrNull()
            // An account without a stored school signs in at the default one (as everywhere).
            val school = account?.school ?: dev.plattnericus.pokyh.data.model.School.Default
            dev.plattnericus.pokyh.ui.login.UpdateWelcome(stage, school = school, onDone = { welcomed = true })
        } else {
            when (phase) {
                AppState.Phase.Login -> dev.plattnericus.pokyh.ui.login.LoginScreen(stage)
                AppState.Phase.Lock -> dev.plattnericus.pokyh.ui.lock.LockScreen(stage)
                AppState.Phase.Authed -> if (built) Box(
                    Modifier.onePicture { opening.value != null }
                        // Beneath the sign-in of another account nothing of it is read out.
                        .then(if (adding) Modifier.clearAndSetSemantics {} else Modifier),
                ) {
                    WhileOpen({ appState.phase.value == AppState.Phase.Authed }) {
                        CompositionLocalProvider(LocalFirstPage provides firstPage) { AuthedShell(appState, open = { opening.value == null }) }
                    }
                }
            }
        }

        // Above every screen and its top bar: an outage is a property of the app, not of
        // whichever tab is open, and it has to be seen without hunting for it.
        //
        // **Signed in only.** The Login and Lock screens have their own error line for a
        // failed attempt, and a banner there would be answering a question nobody has asked
        // yet — it belongs where it explains something already on screen: data that may be
        // out of date.
        if (phase == AppState.Phase.Authed) {
            OfflineNotice(
                states = serviceStates,
                isOffline = isOffline,
                deviceOnline = deviceOnline,
                reason = offlineReason,
                // Only the app's opening holds it back, and only for the 1-2s it is on
                // screen. It used to wait on `busy` as well, which couples the one thing
                // the user has to be told to a flag set in half a dozen places — if any of
                // them leaves it stuck, the banner never appears at all.
                ready = opening.value == null,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .systemBarsPadding()
                    .padding(top = PokyhSpacing.sm),
            )
        }

        // Changing accounts: the stage comes over the app and opens it again for the other one.
        var switching by remember { mutableStateOf(false) }
        val changes = busy && phase == AppState.Phase.Authed && !adding && opening.value == null
        LaunchedEffect(changes) {
            if (changes) {
                delay(180)
                switching = true
            } else if (switching) {
                if (phase == AppState.Phase.Authed && !wantsAccount && !still) opening.value = Opening.Unlocked
                switching = false
            }
        }
        androidx.compose.animation.AnimatedVisibility(
            visible = switching && phase == AppState.Phase.Authed,
            enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220)),
            exit = if (opening.value != null) androidx.compose.animation.ExitTransition.None else androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(180)),
        ) {
            // The account's own row shows that it loads; until then nothing else is touched.
            if (still) Box(Modifier.fillMaxSize().clickable(interactionSource = null, indication = null) {})
            else StageWorking(stage, statusText, register = session?.schoolRef?.isRegister == true)
        }
        androidx.compose.animation.AnimatedVisibility(
            visible = adding && phase == AppState.Phase.Authed,
            enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220)),
            exit = if (opening.value != null) androidx.compose.animation.ExitTransition.None else androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(200)),
        ) {
            dev.plattnericus.pokyh.ui.login.LoginScreen(stage, isAdditional = true, onCancel = appState::closeAddAccount)
        }
        opening.value?.let { how ->
            StageOpening(
                stage,
                how,
                name = session?.let(::firstNameOf),
                onStanding = { built = true },
                onDone = { opening.value = null },
                page = firstPage,
                register = session?.isRegister == true,
            )
        }

        // Update prompt from GitHub releases — in every phase, since an outdated app that can't
        // sign in is exactly when it matters.
        val updateViewModel: UpdateViewModel = hiltViewModel()
        val updateState by updateViewModel.updater.state.collectAsStateWithLifecycle()
        UpdateDialogHost(updateViewModel)

        // The authenticator app's code (two-factor sign-in), whichever screen asked for it.
        TwoFactorDialog(appState)

        // POKYH crashed last time: offer the report, in every phase — a crash right after
        // signing in would otherwise keep anyone from ever reaching a place to send it from.
        CrashReportDialog()

        // What needs a yes and hasn't been answered yet: one sheet, once the app has opened. It says what the privacy notice would, so that banner only comes without it: when
        // the notice changed and there is nothing to ask.
        val privacyNotice by appState.privacyNotice.collectAsStateWithLifecycle()
        val question by appState.consentQuestion.collectAsStateWithLifecycle()
        val settled = phase == AppState.Phase.Authed && opening.value == null
        if (settled && question == null) {
            dev.plattnericus.pokyh.ui.privacy.PrivacyNoticeHost(
                appState,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .systemBarsPadding()
                    .padding(top = PokyhSpacing.sm),
            )
        }

        // Android's own question comes last, and only after a yes or when there was nothing to ask.
        val mayAsk by appState.notifPermissionDue.collectAsStateWithLifecycle()
        LaunchedEffect(settled, question, mayAsk) {
            if (settled && question == null && mayAsk) appState.askForNotifPermission()
        }

        // What moderators decided about the account (ui/moderation): a popup per measure to
        // confirm, a refused write explained. Before the announcements, which wait for it.
        if (phase == AppState.Phase.Authed && opening.value == null) {
            dev.plattnericus.pokyh.ui.moderation.ModerationHost()
        }

        if (settled && updateState == AppUpdater.State.Idle) {
            question?.let { dev.plattnericus.pokyh.ui.privacy.ConsentHost(appState, it) }
        }

        // Admin announcement popups (backend /popups/active). Held back while the sign-in
        // check, a notice, a question or the update prompt is on screen so they never stack.
        if (phase == AppState.Phase.Authed && opening.value == null && privacyNotice == null && question == null && updateState == AppUpdater.State.Idle) {
            dev.plattnericus.pokyh.ui.popups.AnnouncementPopupHost()
        } else if (phase == AppState.Phase.Login || phase == AppState.Phase.Lock) {
            // A sign-in that failed because WebUntis is down gets its explanation here.
            dev.plattnericus.pokyh.ui.popups.AnnouncementPopupHost(asks = false)
        }

        // A recap ("Dein Schuljahr") as a story over everything.
        if (phase == AppState.Phase.Authed && opening.value == null) {
            dev.plattnericus.pokyh.ui.recap.RecapHost()
        }

        // One no device of the account has shown yet is announced once, and then the season's design:
        // each when nothing else wants an answer.
        val recap by hiltViewModel<dev.plattnericus.pokyh.ui.recap.RecapViewModel>().store.state.collectAsStateWithLifecycle()
        val popups by hiltViewModel<dev.plattnericus.pokyh.ui.popups.AnnouncementPopupViewModel>().stack.collectAsStateWithLifecycle()
        // Android's own question about notifications counts as well: then the window is not in front.
        val inFront = androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
        val calm = settled && question == null && privacyNotice == null && popups.current == null && updateState == AppUpdater.State.Idle
        var quiet by remember { mutableStateOf(false) }
        LaunchedEffect(calm, inFront) {
            // Something may still be on its way: Android's question comes a moment after ours closes. What
            // is up already takes the focus itself, and stays.
            if (!calm) quiet = false
            else if (inFront) {
                kotlinx.coroutines.delay(700)
                quiet = true
            }
        }
        if (quiet && recap.open == null) dev.plattnericus.pokyh.ui.recap.RecapInvite()
        if (quiet && recap.recaps != null && recap.open == null && recap.invite == null) {
            dev.plattnericus.pokyh.ui.season.SeasonTip(
                onShow = { NotificationRoute.open(PokyhDestinations.settingsPage(dev.plattnericus.pokyh.ui.settings.SettingsPage.Appearance)) },
                // Over the bar with the tabs.
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 72.dp),
            )
        }
        dev.plattnericus.pokyh.ui.season.SantaSky()

    }
}


/** Not while the app opens: every flake would paint the picture anew that opens. By itself, so its coming builds nothing else anew. */
@Composable
private fun SnowOnceOpen(open: () -> Boolean) {
    if (open()) dev.plattnericus.pokyh.ui.season.Snowfall()
}

/**
 * The authed tab shell. One shared [PokyhNavHost] whose start destination follows the selected
 * tab — the standard Compose "single NavHost behind a bottom bar" pattern.
 *
 * Back goes one step back, over the tabs as well: [dev.plattnericus.pokyh.ui.navigation.TabTrail].
 */
@Composable
private fun AuthedShell(appState: AppState, open: () -> Boolean) {
    val session by appState.session.collectAsStateWithLifecycle()
    val selectedTab by appState.selectedTab.collectAsStateWithLifecycle()
    val hasUntis = session?.hasUntis ?: true

    // A hidden tab can still be the persisted selection (e.g. right after switching to a
    // POKYH-only account) — fall back to Home instead of an empty bar.
    val effectiveTab = if (!hasUntis && (selectedTab == AppTab.Timetable || selectedTab == AppTab.Grades)) {
        AppTab.Home
    } else {
        selectedTab
    }

    // Before anyone asks for it: the timetable takes longest to get ready.
    dev.plattnericus.pokyh.ui.timetable.KeepWeeksReady(session)

    val navController = rememberNavController()

    /**
     * The NavHost's start destination, fixed for the lifetime of the shell.
     *
     * It used to be `effectiveTab.route`, which looks harmless and is not: `NavHost` rebuilds
     * its graph whenever `startDestination` changes and assigns it to the controller, and
     * assigning a graph **resets the entire back stack** — every saved tab state and every
     * NavBackStackEntry-scoped ViewModel with it. So each tab switch raced its own
     * `navigate()` below: the freshly created ViewModel could be torn down mid-load (Mensa
     * arriving back from Home with nothing on screen and no request in flight was this), and a
     * pop had no stack left to animate back through.
     *
     * Switching tabs is the `navigate()` call's job alone. The initial value is the persisted
     * tab, so the app still opens where it was left, with no visible transition on launch, and
     * it is saved so a configuration change doesn't reset the graph either.
     */
    val startRoute = rememberSaveable { effectiveTab.route }

    /** Which tabs one came through: back goes the same way (ui/navigation/TabTrail.kt). */
    val trail = dev.plattnericus.pokyh.ui.navigation.rememberTabTrail(navController)
    val tabThere: (AppTab) -> Boolean = { hasUntis || (it != AppTab.Timetable && it != AppTab.Grades) }

    /** The tab whose stack is currently on screen — the one being left when [effectiveTab] changes. */
    var shownTab by rememberSaveable { mutableStateOf(effectiveTab) }

    LaunchedEffect(effectiveTab) {
        val leaving = shownTab
        shownTab = effectiveTab
        // The same tab again (the phone was turned): what is open in it stays.
        if (leaving == effectiveTab || navController.currentDestination?.route == effectiveTab.route) return@LaunchedEffect
        // The old tab is kept with the pages opened in it (Profil, Nachrichten, a subject), for the
        // way back. The new one shows its root, with its scroll position and its ViewModel.
        trail.open(effectiveTab, from = leaving)
    }

    // A tapped notification's screen (a new grade's subject, a message, a reminder). This shell
    // only exists once the app is unlocked, so a notification tapped while it was locked — or
    // not running — waits for the lock screen and lands here after it. A tab's own root is
    // selected like a tap on the bar; anything else is pushed onto the tab that is open.
    val notificationRoute by NotificationRoute.pending.collectAsStateWithLifecycle()
    LaunchedEffect(notificationRoute) {
        val route = notificationRoute?.takeIf { it != NotificationRoute.SCAN } ?: return@LaunchedEffect
        // About another account of this phone: that one is unlocked first, then this runs again.
        val whose = NotificationRoute.account.value
        if (whose != null && !whose.equals(appState.session.value?.username, ignoreCase = true) && appState.lockFor(whose)) return@LaunchedEffect
        // The graph is set and the start screen is there before anything is pushed.
        navController.currentBackStackEntryFlow.first()
        NotificationRoute.consumed(route)
        val tab = AppTab.entries.firstOrNull { it.route == route }
        if (tab != null) appState.selectTab(tab) else runCatching { navController.navigate(route) }
    }

    // The website's sign-in code, read with the phone's own camera: the same confirmation as
    // after scanning it in the app ("Am Computer anmelden"). Like the notifications above, it
    // waits for the lock screen (or signing in) when the app wasn't open.
    val webSignIn = dev.plattnericus.pokyh.ui.settings.rememberWebSignIn(appState)
    // Asked for from outside the app (tile, shortcut): straight to the camera.
    LaunchedEffect(notificationRoute) {
        if (notificationRoute == NotificationRoute.SCAN) {
            NotificationRoute.consumed(NotificationRoute.SCAN)
            webSignIn.scan()
        }
    }
    val webSignInCode by dev.plattnericus.pokyh.ui.settings.WebSignInLink.pending.collectAsStateWithLifecycle()
    LaunchedEffect(webSignInCode) {
        val code = webSignInCode ?: return@LaunchedEffect
        dev.plattnericus.pokyh.ui.settings.WebSignInLink.consumed(code)
        webSignIn.open(code)
    }
    dev.plattnericus.pokyh.ui.settings.WebSignInDialogs(webSignIn)

    // The other direction: the system back button pops the stack without going through the
    // bar, so it could land on another tab's root while the bar still highlighted the old one.
    // Whenever the stack settles on a tab root, that tab becomes the selection. `shownTab` is
    // set first so the effect above sees nothing left to navigate.
    val currentEntry by navController.currentBackStackEntryAsState()
    LaunchedEffect(currentEntry) {
        // Read live rather than from `currentEntry`: a tab switch pops to the old root and then
        // navigates in one go, and acting on that in-between root would flip the bar back.
        val route = navController.currentBackStackEntry?.destination?.route ?: return@LaunchedEffect
        val tab = AppTab.entries.firstOrNull { it.route == route } ?: return@LaunchedEffect
        if (tab != effectiveTab) {
            shownTab = tab
            appState.selectTab(tab)
        }
    }

    // Also when the app comes back to the page it was on.
    androidx.lifecycle.compose.LifecycleResumeEffect(currentEntry, session?.username) {
        currentEntry?.let { entry ->
            @Suppress("DEPRECATION")
            appState.pageOpened(NoticePages.page(entry.destination.route.orEmpty()) { entry.arguments?.get(it)?.toString() })
        }
        onPauseOrDispose {}
    }

    val unreadMessages by appState.unreadMessages.collectAsStateWithLifecycle()
    val mensaAvailable by appState.mensaAvailable.collectAsStateWithLifecycle()
    val navItems = buildList {
        val nav = dev.plattnericus.pokyh.core.i18n.strings().nav
        add(PokyhNavItem(AppTab.Home, PokyhIcons.tabHome, nav.home))
        if (hasUntis) add(PokyhNavItem(AppTab.Timetable, PokyhIcons.tabTimetable, nav.timetable))
        add(PokyhNavItem(AppTab.School, PokyhIcons.tabSchool, nav.school, badge = if (hasUntis) unreadMessages else 0, iconSize = 26.dp))
        if (hasUntis) add(PokyhNavItem(AppTab.Grades, PokyhIcons.tabGrades, nav.grades))
        if (mensaAvailable != false) add(PokyhNavItem(AppTab.Mensa, PokyhIcons.tabMensa, nav.mensa))
    }
    // The tabs follow the window, as on iOS: a bar along the bottom on phones, at the left edge on
    // tablets, upright or on their side.
    val sideBar = dev.plattnericus.pokyh.ui.theme.widthClass() != dev.plattnericus.pokyh.ui.theme.WidthClass.Compact
    // The open tab tapped again: from a page opened in it back to its first page, there to its top.
    val onSelect: (AppTab) -> Unit = { tab ->
        if (tab == effectiveTab) {
            // Already on its first page: back to the top of it.
            if (navController.currentDestination?.route == tab.route) dev.plattnericus.pokyh.ui.components.TabReselect.taps.tryEmit(Unit)
            trail.toRoot(tab)
        }
        appState.selectTab(tab)
    }
    SnowOnceOpen(open)
    Row(Modifier.fillMaxSize()) {
        if (sideBar) {
            dev.plattnericus.pokyh.ui.navigation.PokyhSideNav(items = navItems, selected = effectiveTab, onSelect = onSelect)
        }
        Scaffold(
            modifier = Modifier.weight(1f),
            containerColor = Color.Transparent,
            contentColor = PokyhTheme.colors.textPrimary,
            bottomBar = {
                if (!sideBar) PokyhBottomNav(items = navItems, selected = effectiveTab, onSelect = onSelect)
            },
        ) { innerPadding ->
            val direction = LocalLayoutDirection.current
            PokyhNavHost(
                navController = navController,
                startDestination = startRoute,
                // Consumed, not just applied: the tab screens are Scaffolds of their own, and an
                // inner Scaffold still sees the raw navigation-bar inset and pads for it a second
                // time — a bare strip of canvas between the content and the nav bar.
                modifier = Modifier
                    .padding(
                        start = innerPadding.calculateStartPadding(direction),
                        end = innerPadding.calculateEndPadding(direction),
                        bottom = innerPadding.calculateBottomPadding(),
                    )
                    .consumeWindowInsets(innerPadding)
                    .imePadding()
                    .fillMaxSize()
                    .clipToBounds(),
                topInset = innerPadding.calculateTopPadding(),
                trail = trail,
                backLeads = trail.leads(effectiveTab, tabThere),
                onTabBack = {
                    trail.back(effectiveTab, tabThere)?.let { tab ->
                        // Set first, so the effect above sees nothing left to navigate.
                        shownTab = tab
                        appState.returnToTab(tab)
                    }
                },
                onTab = appState::selectTab,
            )
        }
    }
}
