package dev.plattnericus.pokyh.ui.navigation

import androidx.activity.BackEventCompat
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.unveilIn
import androidx.compose.animation.veilOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavGraphBuilder
import dev.plattnericus.pokyh.core.util.SchoolDates
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import dev.plattnericus.pokyh.ui.theme.PokyhMotion
import dev.plattnericus.pokyh.ui.theme.PokyhTheme

/** The 5 bottom-nav tab roots, in the bar's order — a transition between two of these is a tab
 * switch (a crossfade with a short drift towards the tab picked), not a stack push (slide), even though tab switching does go through a real `navigate()` call
 * (see [dev.plattnericus.pokyh.ui.PokyhApp]'s `AuthedShell`). */
private val TAB_ROUTES = listOf(
    PokyhDestinations.HOME,
    PokyhDestinations.TIMETABLE,
    PokyhDestinations.SCHOOL_HUB,
    PokyhDestinations.GRADES,
    PokyhDestinations.MENSA,
)

private fun AnimatedContentTransitionScope<NavBackStackEntry>.isTabSwitch(): Boolean {
    val from = initialState.destination.route
    val to = targetState.destination.route
    return from in TAB_ROUTES && to in TAB_ROUTES
}

/** 1 for a tab further right in the bar, -1 for one further left: the way its pill glides. */
private fun AnimatedContentTransitionScope<NavBackStackEntry>.tabWay(): Int =
    if (TAB_ROUTES.indexOf(targetState.destination.route) >= TAB_ROUTES.indexOf(initialState.destination.route)) 1 else -1

/** How much of the width a tab drifts: felt more than seen. */
private const val TAB_DRIFT = 24

/**
 * Page motion: one film for every way in and out.
 *
 * A page that opens slides in over the one before, which moves off the other way by a quarter of
 * the width and dims a little under it. Going back is the same film backwards, a little calmer.
 * With the back gesture the page hangs on the finger ([BackEasing] starts at the finger's own pace)
 * and glides on when it is let go. The library only gives it what the finger left over of
 * [BACK_MS], so that is long: let go of a third of the way in, it still has the half second a
 * page takes elsewhere on the phone. Without these two it would shrink the page to 70 %. A tab is
 * a place, not a step: the old one goes first, then the new one comes, with a short drift towards
 * the tab picked.
 */
private val NavEasing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
private val BackEasing = CubicBezierEasing(0.35f, 0.42f, 0.3f, 1f)
private val PopEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
private const val NAV_MS = 450
private const val POP_MS = 500
private const val BACK_MS = 780
private const val UNDER = 4
private val Shade = Color.Black.copy(alpha = 0.1f)
private const val TAB_OUT_MS = 80
private const val TAB_IN_MS = 200

/** Halves: a tap on the bar is quick, coming back to a tab takes its time like every way back. */
private const val TAPPED = 2
private const val RETURNED = 3
private fun <T> navTween() = tween<T>(NAV_MS, easing = NavEasing)
private fun <T> popTween() = tween<T>(POP_MS, easing = PopEasing)
private fun <T> backTween() = tween<T>(BACK_MS, easing = BackEasing)
private fun <T> tabTween(slow: Int) = tween<T>((TAB_OUT_MS + TAB_IN_MS) * slow / 2, easing = PopEasing)

private val NavEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
    if (isTabSwitch()) tabEnter() else slideInHorizontally(navTween()) { it }
}
private val NavExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
    if (isTabSwitch()) tabExit() else slideOutHorizontally(navTween()) { -it / UNDER } + veilOut(navTween(), Shade)
}
private val NavPopEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
    if (isTabSwitch()) tabEnter(RETURNED) else slideInHorizontally(popTween()) { -it / UNDER } + unveilIn(popTween(), Shade)
}
private val NavPopExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
    if (isTabSwitch()) tabExit(RETURNED) else slideOutHorizontally(popTween()) { it }
}

/** The way the finger pulls: to the right from the left edge, to the left from the right one. */
private fun pull(edge: Int): Int = if (edge == BackEventCompat.EDGE_RIGHT) -1 else 1
private val NavBackEnter: AnimatedContentTransitionScope<NavBackStackEntry>.(Int) -> EnterTransition = { edge ->
    slideInHorizontally(backTween()) { -pull(edge) * it / UNDER } + unveilIn(backTween(), Shade)
}
private val NavBackExit: AnimatedContentTransitionScope<NavBackStackEntry>.(Int) -> ExitTransition = { edge ->
    slideOutHorizontally(backTween()) { pull(edge) * it }
}

/** A soft shadow along both sides of a page, outside it: seen only while it slides over another. */
private fun Modifier.pageEdges(): Modifier = drawWithCache {
    val width = 20.dp.toPx()
    val dark = Color.Black.copy(alpha = 0.09f)
    val left = Brush.horizontalGradient(listOf(Color.Transparent, dark), startX = -width, endX = 0f)
    val right = Brush.horizontalGradient(listOf(dark, Color.Transparent), startX = size.width, endX = size.width + width)
    onDrawBehind {
        drawRect(left, topLeft = Offset(-width, 0f), size = Size(width, size.height))
        drawRect(right, topLeft = Offset(size.width, 0f), size = Size(width, size.height))
    }
}

/** The status bar's height: a page reaches up under it, its content starts below. */
private val LocalPageTop = compositionLocalOf { 0.dp }

private class TabBack(val nav: NavHostController, val leads: Boolean, val go: () -> Unit)

private val LocalTabBack = compositionLocalOf<TabBack?> { null }

/** A route's page: solid, so nothing under it shows through while they move. */
private fun NavGraphBuilder.page(
    route: String,
    arguments: List<NamedNavArgument> = emptyList(),
    content: @Composable AnimatedContentScope.(NavBackStackEntry) -> Unit,
) = composable(route, arguments) { entry ->
    val back = LocalTabBack.current
    val give = if (route in TAB_ROUTES && back != null) Modifier.tabBack(back.nav, entry, back.leads, back.go) else Modifier
    Box(Modifier.fillMaxSize().pageEdges().background(PokyhTheme.colors.bg).then(give).padding(top = LocalPageTop.current)) { this@composable.content(entry) }
}

private fun AnimatedContentTransitionScope<NavBackStackEntry>.tabEnter(slow: Int = TAPPED): EnterTransition {
    val way = tabWay()
    return slideInHorizontally(tabTween(slow)) { way * it / TAB_DRIFT } + fadeIn(tween(TAB_IN_MS * slow / 2, delayMillis = TAB_OUT_MS * slow / 2))
}

private fun AnimatedContentTransitionScope<NavBackStackEntry>.tabExit(slow: Int = TAPPED): ExitTransition {
    val way = tabWay()
    return slideOutHorizontally(tabTween(slow)) { -way * it / TAB_DRIFT } + fadeOut(tween(TAB_OUT_MS * slow / 2))
}

/** Registers every route from [PokyhDestinations] to its real screen composable. Tab-root <->
 * tab-root switches fade through; every other page slides in over the one before, see [NavEnter]. */
@Composable
fun PokyhNavHost(
    navController: NavHostController,
    startDestination: String,
    modifier: Modifier = Modifier,
    topInset: Dp = 0.dp,
    trail: TabTrail,
    /** Whether there is a tab to go back to from this one's first page, and how. */
    backLeads: Boolean,
    onTabBack: () -> Unit,
    onTab: (AppTab) -> Unit,
) {
    val goBack by rememberUpdatedState(onTabBack)
    val back = remember(navController, backLeads) { TabBack(navController, backLeads) { goBack() } }
    CompositionLocalProvider(LocalPageTop provides topInset, LocalTabBack provides back) { Pages(navController, startDestination, modifier, trail, onTab) }
}

@Composable
private fun Pages(navController: NavHostController, startDestination: String, modifier: Modifier, trail: TabTrail, onTab: (AppTab) -> Unit) {
    // A link to a tab's own page changes the tab, as the bar does: the way back then knows of it.
    val open: (String) -> Unit = { route ->
        val tab = AppTab.entries.firstOrNull { it.route == route }
        if (tab != null) onTab(tab) else navController.navigate(route)
    }
    NavHost(
        navController = navController,
        startDestination = startDestination,
        modifier = modifier,
        enterTransition = { if (targetState.id == trail.returnedTo) NavPopEnter() else NavEnter() },
        exitTransition = { if (targetState.id == trail.returnedTo) NavPopExit() else NavExit() },
        popEnterTransition = NavPopEnter,
        popExitTransition = NavPopExit,
        predictivePopEnterTransition = NavBackEnter,
        predictivePopExitTransition = NavBackExit,
    ) {
        page(PokyhDestinations.HOME) {
            dev.plattnericus.pokyh.ui.home.HomeScreen(
                onNavigate = open,
            )
        }
        page(PokyhDestinations.TIMETABLE) {
            dev.plattnericus.pokyh.ui.timetable.TimetableScreen(
                onNavigate = open,
            )
        }
        page(PokyhDestinations.SCHOOL_HUB) {
            dev.plattnericus.pokyh.ui.school.SchoolHubScreen(
                onNavigate = open,
            )
        }
        page(PokyhDestinations.GRADES) {
            dev.plattnericus.pokyh.ui.grades.GradesScreen(
                onSubjectClick = { lessonId, year -> navController.navigate(PokyhDestinations.gradeSubject(lessonId, year)) },
                onNavigate = open,
            )
        }
        page(
            route = PokyhDestinations.GRADE_SUBJECT,
            arguments = listOf(
                navArgument("subjectId") { type = NavType.IntType },
                navArgument("year") {
                    type = NavType.IntType
                    defaultValue = SchoolDates.currentSchoolYear
                },
            ),
        ) {
            dev.plattnericus.pokyh.ui.grades.GradeSubjectScreen(
                onNavigateBack = { navController.popBackStack() },
            )
        }
        page(PokyhDestinations.MENSA) {
            dev.plattnericus.pokyh.ui.mensa.MensaScreen(
                onDishClick = { dishId -> navController.navigate(PokyhDestinations.dishDetail(dishId)) },
                onNavigate = open,
            )
        }
        page(
            route = PokyhDestinations.MENSA_DISH,
            arguments = listOf(navArgument("dishId") { type = NavType.StringType }),
        ) {
            dev.plattnericus.pokyh.ui.mensa.DishDetailScreen(
                onBack = { navController.popBackStack() },
                onNavigate = open,
            )
        }
        page(PokyhDestinations.MENSA_CHAT) {
            dev.plattnericus.pokyh.ui.mensa.MensaChatScreen(onNavigateBack = { navController.popBackStack() })
        }
        page(
            route = "${PokyhDestinations.TODOS}?new={new}",
            arguments = listOf(navArgument("new") { type = NavType.BoolType; defaultValue = false }),
        ) { entry ->
            dev.plattnericus.pokyh.ui.todos.TodosScreen(
                openNew = entry.arguments?.getBoolean("new") == true,
                onNavigateBack = { navController.popBackStack() },
            )
        }
        page(PokyhDestinations.REMINDERS) {
            dev.plattnericus.pokyh.ui.reminders.RemindersScreen(
                onReminderClick = { id -> navController.navigate(PokyhDestinations.reminderDetail(id)) },
                onNavigateBack = { navController.popBackStack() },
            )
        }
        page(
            route = PokyhDestinations.REMINDER_DETAIL,
            arguments = listOf(navArgument("reminderId") { type = NavType.StringType }),
        ) {
            dev.plattnericus.pokyh.ui.reminders.ReminderDetailScreen(
                onNavigateBack = { navController.popBackStack() },
            )
        }
        page(
            route = "${PokyhDestinations.ABSENCES}?report={report}",
            arguments = listOf(androidx.navigation.navArgument("report") { type = androidx.navigation.NavType.BoolType; defaultValue = false }),
        ) { entry ->
            dev.plattnericus.pokyh.ui.absences.AbsencesScreen(
                onNavigateBack = { navController.popBackStack() },
                onNavigate = open,
                openReport = entry.arguments?.getBoolean("report") == true,
            )
        }
        page(
            route = PokyhDestinations.ABSENCE_CALC,
            arguments = listOf(
                navArgument("absent") { type = NavType.StringType; defaultValue = "" },
                navArgument("total") { type = NavType.StringType; defaultValue = "" },
                navArgument("year") { type = NavType.StringType; defaultValue = "" },
            ),
        ) { entry ->
            dev.plattnericus.pokyh.ui.absences.AbsenceCalculatorScreen(
                absent = entry.arguments?.getString("absent").orEmpty(),
                total = entry.arguments?.getString("total").orEmpty(),
                yearTotal = entry.arguments?.getString("year").orEmpty(),
                onNavigateBack = { navController.popBackStack() },
            )
        }
        page(PokyhDestinations.SEARCH) {
            dev.plattnericus.pokyh.ui.search.SearchScreen(
                onNavigateBack = { navController.popBackStack() },
                onNavigate = open,
            )
        }
        page(PokyhDestinations.DEVICES) {
            dev.plattnericus.pokyh.ui.settings.DevicesScreen(onNavigateBack = { navController.popBackStack() })
        }
        page(PokyhDestinations.SETTINGS_PAGE) { entry ->
            val page = dev.plattnericus.pokyh.ui.settings.SettingsPage.entries.find { it.name == entry.arguments?.getString("page") }
            dev.plattnericus.pokyh.ui.settings.SettingsPageScreen(
                page = page ?: dev.plattnericus.pokyh.ui.settings.SettingsPage.Appearance,
                onNavigateBack = { navController.popBackStack() },
                onNavigate = open,
            )
        }
        page(PokyhDestinations.SETTINGS) {
            dev.plattnericus.pokyh.ui.settings.SettingsScreen(
                onNavigateBack = { navController.popBackStack() },
                onNavigate = open,
            )
        }
        page(
            route = "${PokyhDestinations.MESSAGES}?compose={compose}",
            arguments = listOf(androidx.navigation.navArgument("compose") { type = androidx.navigation.NavType.BoolType; defaultValue = false }),
        ) { entry ->
            dev.plattnericus.pokyh.ui.messages.MessagesScreen(
                openCompose = entry.arguments?.getBoolean("compose") == true,
                onMessageClick = { id, reply -> navController.navigate(PokyhDestinations.messageDetail(id, reply)) },
                onNavigateBack = { navController.popBackStack() },
            )
        }
        page(
            route = PokyhDestinations.MESSAGE_DETAIL,
            arguments = listOf(
                navArgument("id") { type = NavType.IntType },
                navArgument("reply") { type = NavType.BoolType; defaultValue = false },
            ),
        ) { entry ->
            val id = entry.arguments?.getInt("id") ?: 0
            dev.plattnericus.pokyh.ui.messages.MessageDetailScreen(
                id = id,
                canReply = entry.arguments?.getBoolean("reply") ?: false,
                onNavigateBack = { navController.popBackStack() },
            )
        }
        page(PokyhDestinations.CLASSREG_EVENTS) {
            dev.plattnericus.pokyh.ui.classreg.ClassregEventsScreen(
                onNavigateBack = { navController.popBackStack() },
            )
        }
        page(PokyhDestinations.REGISTER_NOTEBOOK) {
            dev.plattnericus.pokyh.ui.register.RegisterNotebookScreen(onNavigateBack = { navController.popBackStack() })
        }
        page(PokyhDestinations.REGISTER_DOCUMENTS) {
            dev.plattnericus.pokyh.ui.register.RegisterDocumentsScreen(onNavigateBack = { navController.popBackStack() })
        }
        page(PokyhDestinations.CLASSROOM) {
            dev.plattnericus.pokyh.ui.classroom.ClassScreen(
                onNavigateBack = { navController.popBackStack() },
                onNavigate = open,
            )
        }
        page(PokyhDestinations.PROFILE) {
            dev.plattnericus.pokyh.ui.profile.ProfileScreen(
                onNavigateUp = { navController.popBackStack() },
                onConnectionStatus = { navController.navigate(PokyhDestinations.CONNECTION_STATUS) },
                onOpenStats = { navController.navigate(PokyhDestinations.PROFILE_STATS) },
                onOpenSettings = { navController.navigate(PokyhDestinations.SETTINGS) },
                onOpenPrivacy = { navController.navigate(PokyhDestinations.settingsPage(dev.plattnericus.pokyh.ui.settings.SettingsPage.Privacy)) },
            )
        }
        page(PokyhDestinations.PROFILE_STATS) {
            dev.plattnericus.pokyh.ui.profile.StatsScreen(
                onNavigateBack = { navController.popBackStack() },
            )
        }
        page(PokyhDestinations.CONNECTION_STATUS) {
            dev.plattnericus.pokyh.ui.profile.ConnectionStatusScreen(
                onNavigateUp = { navController.popBackStack() },
            )
        }
        page(PokyhDestinations.LOGIN) {
            // The primary (non-additional) Login/Lock phases are rendered directly by PokyhApp's
            // `AppState.phase` switch, not pushed here (ContentView.swift's phase switch isn't a
            // NavigationStack push). This route entry is what a pushed "Konto hinzufügen" flow
            // (e.g. from ProfileScreen) lands on, so it's always the `isAdditional = true` sheet.
            dev.plattnericus.pokyh.ui.login.LoginScreen(
                isAdditional = true,
                onCancel = { navController.popBackStack() },
            )
        }
        page(PokyhDestinations.LOCK) {
            dev.plattnericus.pokyh.ui.lock.LockScreen()
        }
    }
}
