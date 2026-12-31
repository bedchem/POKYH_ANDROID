package dev.plattnericus.pokyh.ui.navigation

import dev.plattnericus.pokyh.ui.theme.LocalPageArrives
import androidx.compose.animation.core.LinearEasing
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.Transition
import androidx.compose.animation.EnterExitState
import dev.plattnericus.pokyh.core.calm.HoldCalm
import dev.plattnericus.pokyh.core.calm.LocalFirstPage
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavGraphBuilder
import dev.plattnericus.pokyh.core.util.SchoolDates
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument

/** The 5 bottom-nav tab roots, in the bar's order — a transition between two of these is a tab
 * switch, not a stack push, even though tab switching does go through a real `navigate()` call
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

/**
 * Page motion: the new page fades in over the old one while that fades out, both at once. There is
 * never an empty moment between them: one page after the other, with nothing in between, flashed.
 *
 * A tab changes in its place, as the tabs of iOS and Android do: they lie beside nothing, so nothing
 * slides. A page opened comes a small step from the right, the one gone back to from the left; the
 * old one stays where it is. With the back gesture the page first gives way under the finger
 * ([giveBack]) and then leaves the same way.
 */
private val DriftEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/** What of the width a page drifts: felt more than seen. */
private const val PAGE_DRIFT = 22
private const val DRIFT_MS = 220

/**
 * The new page is nearly there before the old one is half gone: what both show at the same place (the
 * header's buttons) then keeps its strength, and two texts lie over each other for a few frames only.
 */
private const val IN_MS = 140
private const val OUT_MS = 80
private val InEasing = CubicBezierEasing(0.2f, 0.6f, 0.4f, 1f)

/** Halves: a tap is quick, every way back takes its time. */
private const val TAPPED = 2
private const val RETURNED = 3

/** The pace of the change that is on: [TAPPED] or [RETURNED]. The pages fade by it ([pageFade]). */
internal class Pace { var slow = TAPPED }

private val LocalPace = staticCompositionLocalOf { Pace() }

/**
 * How a page fades in and out. Not with the library's own fade: that paints both pages in full in
 * every frame of it. Here each is one picture while they change (as with [onePicture]), and only its
 * strength changes.
 */
@Composable
private fun Transition<EnterExitState>.pageFade(): Modifier {
    val pace = LocalPace.current
    val shown = animateFloat(
        transitionSpec = {
            if (targetState == EnterExitState.Visible) tween(IN_MS * pace.slow / 2, easing = InEasing) else tween(OUT_MS * pace.slow / 2, easing = LinearEasing)
        },
        label = "page",
    ) { if (it == EnterExitState.Visible) 1f else 0f }
    return Modifier.graphicsLayer {
        alpha = shown.value
        compositingStrategy = if (isRunning) CompositingStrategy.Offscreen else CompositingStrategy.Auto
    }
}

/** From the right (1) or from the left (-1); a tab stays in its place. */
private fun AnimatedContentTransitionScope<NavBackStackEntry>.arrive(way: Int, slow: Int): EnterTransition =
    if (isTabSwitch()) EnterTransition.None
    else slideInHorizontally(tween(DRIFT_MS * slow / 2, easing = DriftEasing)) { way * it / PAGE_DRIFT }

/** The old page stays where it is until it has faded ([pageFade]). */
private val LEAVE = ExitTransition.None

/** The status bar's height: a page reaches up under it, its content starts below. */
private val LocalPageTop = compositionLocalOf { 0.dp }

private class TabBack(val nav: NavHostController, val leads: Boolean, val go: () -> Unit)

private val LocalTabBack = compositionLocalOf<TabBack?> { null }

/** A route's page. */
private fun NavGraphBuilder.page(
    route: String,
    arguments: List<NamedNavArgument> = emptyList(),
    content: @Composable AnimatedContentScope.(NavBackStackEntry) -> Unit,
) = composable(route, arguments) { entry ->
    // Two pages move at once here: what the new one still waits for comes when it has arrived.
    HoldCalm { transition.isRunning }
    val back = LocalTabBack.current
    val give = when {
        back == null -> Modifier
        // A tab's first page leads to the tab before it, every other page to the one it was opened from.
        route in TAB_ROUTES -> Modifier.giveBack(back.nav, entry, back.leads, back.go)
        else -> Modifier.giveBack(back.nav, entry, leads = true) { back.nav.popBackStack() }
    }
    val arrives = remember { transition.isRunning }
    CompositionLocalProvider(LocalPageArrives provides arrives) {
        Box(Modifier.fillMaxSize().then(give).then(transition.pageFade()).padding(top = LocalPageTop.current)) { this@composable.content(entry) }
    }
    // After its content, which may still hold the app's opening.
    val first = LocalFirstPage.current
    SideEffect { first?.isThere() }
}

/** Registers every route from [PokyhDestinations] to its real screen composable. How they change: [arrive] and [pageFade]. */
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
    CompositionLocalProvider(LocalPageTop provides topInset, LocalTabBack provides back, LocalPace provides remember { Pace() }) { Pages(navController, startDestination, modifier, trail, onTab) }
}

@Composable
private fun Pages(navController: NavHostController, startDestination: String, modifier: Modifier, trail: TabTrail, onTab: (AppTab) -> Unit) {
    // A link to a tab's own page changes the tab, as the bar does: the way back then knows of it.
    val open: (String) -> Unit = { route ->
        val tab = AppTab.entries.firstOrNull { it.route == route }
        if (tab != null) onTab(tab) else navController.navigate(route)
    }
    val pace = LocalPace.current
    NavHost(
        navController = navController,
        startDestination = startDestination,
        modifier = modifier,
        enterTransition = {
            val back = targetState.id == trail.returnedTo
            pace.slow = if (back) RETURNED else TAPPED
            arrive(if (back) -1 else 1, pace.slow)
        },
        exitTransition = {
            val back = targetState.id == trail.returnedTo
            pace.slow = if (back) RETURNED else TAPPED
            LEAVE
        },
        popEnterTransition = { pace.slow = RETURNED; arrive(-1, RETURNED) },
        popExitTransition = { pace.slow = RETURNED; LEAVE },
        predictivePopEnterTransition = { pace.slow = RETURNED; arrive(-1, RETURNED) },
        predictivePopExitTransition = { pace.slow = RETURNED; LEAVE },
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
        page(PokyhDestinations.PARENT_DAYS) {
            dev.plattnericus.pokyh.ui.parentdays.ParentDaysScreen(onNavigateBack = { navController.popBackStack() })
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
                onBlockedPeople = { navController.navigate(PokyhDestinations.BLOCKED_PEOPLE) },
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
        page(PokyhDestinations.BLOCKED_PEOPLE) {
            dev.plattnericus.pokyh.ui.profile.BlockedPeopleScreen(
                onNavigateBack = { navController.popBackStack() },
            )
        }
        page(PokyhDestinations.CONNECTION_STATUS) {
            dev.plattnericus.pokyh.ui.profile.ConnectionStatusScreen(
                onNavigateUp = { navController.popBackStack() },
            )
        }
    }
}
