package dev.plattnericus.pokyh.ui

import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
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
import dev.plattnericus.pokyh.ui.components.AnimatedCheck
import dev.plattnericus.pokyh.ui.components.BrandSpinner
import dev.plattnericus.pokyh.ui.components.OfflineNotice
import dev.plattnericus.pokyh.ui.navigation.PokyhBottomNav
import dev.plattnericus.pokyh.ui.navigation.PokyhNavHost
import dev.plattnericus.pokyh.ui.navigation.PokyhNavItem
import dev.plattnericus.pokyh.ui.theme.Brand
import dev.plattnericus.pokyh.ui.theme.PokyhElevation
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhType
import dev.plattnericus.pokyh.ui.theme.appBackground
import dev.plattnericus.pokyh.ui.theme.floatingSurface
import dev.plattnericus.pokyh.ui.theme.popIn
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
    val statusText by appState.statusText.collectAsStateWithLifecycle()
    val serviceStates by appState.serviceStates.collectAsStateWithLifecycle()
    val deviceOnline by appState.deviceOnline.collectAsStateWithLifecycle()

    // Brief, skippable success confirmation on Login/Lock -> Authed, so signing in resolves
    // instead of cutting straight to the tab shell. Purely additive: reacts to the existing
    // phase StateFlow. Naturally skipped on the add-account path (phase stays Authed
    // throughout that flow, so no Authed->Authed "transition" fires here).
    var previousPhase by remember { mutableStateOf(phase) }
    var showSuccessFlash by remember { mutableStateOf(false) }
    // Signed in at the end of the intro: its own "Sieht gut aus!" with the mascot and confetti
    // in place of the plain tick.
    var showIntroSuccess by remember { mutableStateOf(false) }
    val stageContext = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(phase) {
        dev.plattnericus.pokyh.core.diagnostics.CrashLog.stage(stageContext, phase.toString().lowercase())
        if (phase == AppState.Phase.Authed && previousPhase != AppState.Phase.Authed) {
            val intro = dev.plattnericus.pokyh.ui.login.IntroCelebration.pending.value
            dev.plattnericus.pokyh.ui.login.IntroCelebration.pending.value = false
            showSuccessFlash = true
            showIntroSuccess = intro
            // Long enough for the tick to finish being drawn and register as finished.
            // At 500ms the stroke was still travelling when the overlay disappeared.
            delay(if (intro) 2300 else 950)
            showSuccessFlash = false
            showIntroSuccess = false
        }
        previousPhase = phase
    }

    // Held sideways, everything keeps clear of the camera and the navigation buttons at the sides.
    Box(Modifier.fillMaxSize().background(PokyhTheme.colors.bg).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
        // An account saved from before this version: first a one-time greeting and its school to
        // confirm, *then* whatever comes next (the lock screen, the app, or the sign-in form if a
        // password is due anyway). Shown instead of that screen, so the lock screen's fingerprint
        // prompt waits for it. The sign-in itself is never touched.
        val context = androidx.compose.ui.platform.LocalContext.current
        val accounts by appState.accounts.collectAsStateWithLifecycle()
        val session by appState.session.collectAsStateWithLifecycle()
        // Read again on every phase change: a first sign-in through the intro marked it seen.
        var welcomed by remember(phase) { mutableStateOf(dev.plattnericus.pokyh.ui.login.IntroPrefs.seen(context)) }
        val greet = !welcomed && accounts.isNotEmpty() && !showSuccessFlash
        androidx.compose.animation.AnimatedContent(
            targetState = greet,
            transitionSpec = {
                androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(450, delayMillis = 100)) togetherWith
                    androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(250))
            },
            label = "updateWelcome",
        ) { showGreeting ->
            if (showGreeting) {
                val account = accounts.firstOrNull { it.username.equals(session?.username, ignoreCase = true) }
                    ?: accounts.firstOrNull()
                // An account without a stored school signs in at the default one (as everywhere).
                val school = account?.school ?: dev.plattnericus.pokyh.data.model.School.Default
                dev.plattnericus.pokyh.ui.login.UpdateWelcome(school = school, onDone = { welcomed = true })
            } else {
                when (phase) {
                    AppState.Phase.Login -> dev.plattnericus.pokyh.ui.login.LoginScreen()
                    AppState.Phase.Lock -> dev.plattnericus.pokyh.ui.lock.LockScreen()
                    AppState.Phase.Authed -> AuthedShell(appState)
                }
            }
        }

        if (busy && phase == AppState.Phase.Authed) {
            SwitchingOverlay(statusText.ifEmpty { dev.plattnericus.pokyh.core.i18n.strings().nav.switching })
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
                // Only the success check holds it back, and only for the ~1s it is on
                // screen. It used to wait on `busy` as well, which couples the one thing
                // the user has to be told to a flag set in half a dozen places — if any of
                // them leaves it stuck, the banner never appears at all.
                ready = !showSuccessFlash,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .systemBarsPadding()
                    .padding(top = PokyhSpacing.sm),
            )
        }

        if (showSuccessFlash && !showIntroSuccess) {
            SuccessFlash()
        }
        // The intro's own "Sieht gut aus!", fading away over the app once it has had its moment.
        androidx.compose.animation.AnimatedVisibility(
            visible = showIntroSuccess,
            // No fade in: it takes over from the intro on the same background, seamlessly.
            enter = androidx.compose.animation.EnterTransition.None,
            exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(500)),
        ) {
            dev.plattnericus.pokyh.ui.login.IntroSuccess()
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

        // What needs a yes and hasn't been answered yet: one sheet, once the sign-in and its confetti
        // are over. It says what the privacy notice would, so that banner only comes without it: when
        // the notice changed and there is nothing to ask.
        val privacyNotice by appState.privacyNotice.collectAsStateWithLifecycle()
        val question by appState.consentQuestion.collectAsStateWithLifecycle()
        val settled = phase == AppState.Phase.Authed && !showSuccessFlash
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
        if (phase == AppState.Phase.Authed && !showSuccessFlash) {
            dev.plattnericus.pokyh.ui.moderation.ModerationHost()
        }

        if (settled && updateState == AppUpdater.State.Idle) {
            question?.let { dev.plattnericus.pokyh.ui.privacy.ConsentHost(appState, it) }
        }

        // Admin announcement popups (backend /popups/active). Held back while the sign-in
        // check, a notice, a question or the update prompt is on screen so they never stack.
        if (phase == AppState.Phase.Authed && !showSuccessFlash && privacyNotice == null && question == null && updateState == AppUpdater.State.Idle) {
            dev.plattnericus.pokyh.ui.popups.AnnouncementPopupHost()
        } else if (phase == AppState.Phase.Login || phase == AppState.Phase.Lock) {
            // A sign-in that failed because WebUntis is down gets its explanation here.
            dev.plattnericus.pokyh.ui.popups.AnnouncementPopupHost(asks = false)
        }

        // A recap ("Dein Schuljahr") as a story over everything; it opens by itself once, when no
        // device of the account has shown it yet.
        if (phase == AppState.Phase.Authed && !showSuccessFlash) {
            dev.plattnericus.pokyh.ui.recap.RecapHost()
        }

        // ProfileScreen's "Konto hinzufügen" row (ProfileViewModel.addAccount -> AppState.
        // addAccount) only flips `AppState.showAddAccount` — LockScreen hosts its own copy of
        // this sheet for the Lock phase, so this one only needs to cover Authed.
        if (phase == AppState.Phase.Authed) {
            val showAddAccount by appState.showAddAccount.collectAsStateWithLifecycle()
            if (showAddAccount) {
                dev.plattnericus.pokyh.ui.login.AddAccountDialog(onDismiss = appState::closeAddAccount)
            }
        }
    }
}

/**
 * The authed tab shell. One shared [PokyhNavHost] whose start destination follows the selected
 * tab — the standard Compose "single NavHost behind a bottom bar" pattern.
 *
 * Back goes one step back, over the tabs as well: [dev.plattnericus.pokyh.ui.navigation.TabTrail].
 */
@Composable
private fun AuthedShell(appState: AppState) {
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
    val notificationRoute by dev.plattnericus.pokyh.core.notifications.NotificationRoute.pending.collectAsStateWithLifecycle()
    LaunchedEffect(notificationRoute) {
        val route = notificationRoute?.takeIf { it != dev.plattnericus.pokyh.core.notifications.NotificationRoute.SCAN } ?: return@LaunchedEffect
        // About another account of this phone: that one is unlocked first, then this runs again.
        val whose = dev.plattnericus.pokyh.core.notifications.NotificationRoute.account.value
        if (whose != null && !whose.equals(appState.session.value?.username, ignoreCase = true) && appState.lockFor(whose)) return@LaunchedEffect
        // The graph is set and the start screen is there before anything is pushed.
        navController.currentBackStackEntryFlow.first()
        dev.plattnericus.pokyh.core.notifications.NotificationRoute.consumed(route)
        val tab = AppTab.entries.firstOrNull { it.route == route }
        if (tab != null) appState.selectTab(tab) else runCatching { navController.navigate(route) }
    }

    // The website's sign-in code, read with the phone's own camera: the same confirmation as
    // after scanning it in the app ("Am Computer anmelden"). Like the notifications above, it
    // waits for the lock screen (or signing in) when the app wasn't open.
    val webSignIn = dev.plattnericus.pokyh.ui.settings.rememberWebSignIn(appState)
    // Asked for from outside the app (tile, shortcut): straight to the camera.
    LaunchedEffect(notificationRoute) {
        if (notificationRoute == dev.plattnericus.pokyh.core.notifications.NotificationRoute.SCAN) {
            dev.plattnericus.pokyh.core.notifications.NotificationRoute.consumed(dev.plattnericus.pokyh.core.notifications.NotificationRoute.SCAN)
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
        add(PokyhNavItem(AppTab.School, PokyhIcons.tabSchool, nav.school, badge = if (hasUntis) unreadMessages else 0))
        if (hasUntis) add(PokyhNavItem(AppTab.Grades, PokyhIcons.tabGrades, nav.grades))
        if (mensaAvailable != false) add(PokyhNavItem(AppTab.Mensa, PokyhIcons.tabMensa, nav.mensa))
    }
    // The tabs follow the window, as the web's frame does: a bar along the bottom on phones, a
    // floating one on mid-size windows, a side bar on wide ones (tablets on their side).
    val width = dev.plattnericus.pokyh.ui.theme.widthClass()
    // The open tab tapped again: from a page opened in it back to its first page.
    val onSelect: (AppTab) -> Unit = { tab ->
        if (tab == effectiveTab) trail.toRoot(tab)
        appState.selectTab(tab)
    }
    Row(Modifier.fillMaxSize().background(PokyhTheme.colors.bg)) {
        if (width == dev.plattnericus.pokyh.ui.theme.WidthClass.Expanded) {
            dev.plattnericus.pokyh.ui.navigation.PokyhSideNav(items = navItems, selected = effectiveTab, onSelect = onSelect)
        }
        Scaffold(
            modifier = Modifier.weight(1f),
            containerColor = PokyhTheme.colors.bg,
            bottomBar = {
                when (width) {
                    dev.plattnericus.pokyh.ui.theme.WidthClass.Compact ->
                        PokyhBottomNav(items = navItems, selected = effectiveTab, onSelect = onSelect)
                    dev.plattnericus.pokyh.ui.theme.WidthClass.Medium ->
                        dev.plattnericus.pokyh.ui.navigation.PokyhFloatingNav(items = navItems, selected = effectiveTab, onSelect = onSelect)
                    dev.plattnericus.pokyh.ui.theme.WidthClass.Expanded -> Unit
                }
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

/** Brief checkmark badge on a genuine Login/Lock -> Authed transition — see the
 * `showSuccessFlash` LaunchedEffect in [PokyhApp] for exactly when this fires. */
@Composable
private fun SuccessFlash() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(84.dp)
                .floatingSurface(shape = PokyhShapes.pill, color = Brand.accent, elevation = PokyhElevation.level4)
                .popIn(),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedCheck(color = Brand.onAccent, strokeWidth = 4.dp, modifier = Modifier.size(42.dp))
        }
    }
}

/** Full-screen dim plus a centered spinner card, e.g. while switching accounts. The dimmed
 * backdrop already separates the card, so it sits at card elevation rather than adding a
 * heavier shadow on top of a scrim. */
@Composable
private fun SwitchingOverlay(text: String) {
    Box(
        Modifier.fillMaxSize().background(PokyhTheme.colors.bg.copy(alpha = 0.72f)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .floatingSurface(shape = PokyhShapes.xl, elevation = PokyhElevation.level4)
                .padding(PokyhSpacing.xxxl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(PokyhSpacing.lg),
        ) {
            BrandSpinner(color = Brand.accent, strokeWidth = 3.dp, modifier = Modifier.size(32.dp))
            Text(text, style = PokyhType.footnote, color = PokyhTheme.colors.textSecondary)
        }
    }
}

