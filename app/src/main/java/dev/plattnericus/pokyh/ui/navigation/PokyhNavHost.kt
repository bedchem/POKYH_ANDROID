package dev.plattnericus.pokyh.ui.navigation

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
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

/** 1 for a tab further right in the bar, -1 for one further left: the way its pill glides. */
private fun AnimatedContentTransitionScope<NavBackStackEntry>.tabWay(): Int =
    if (TAB_ROUTES.indexOf(targetState.destination.route) >= TAB_ROUTES.indexOf(initialState.destination.route)) 1 else -1

/**
 * Page motion: one film for every way in and out, whether it is a tab, the profile or a page deep
 * in the settings.
 *
 * The old page goes first, then the new one comes, with a short drift towards where it lies: a
 * page opened comes from the right, the one gone back to from the left, a tab from its side of the
 * bar. With the back gesture the page first gives way under the finger ([giveBack]) and then
 * leaves the same way; the arrow in the header plays the same film without the finger.
 */
private val DriftEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/** What of the width a tab and a page drift: felt more than seen. */
private const val TAB_DRIFT = 24
private const val PAGE_DRIFT = 12
private const val OUT_MS = 80
private const val IN_MS = 200

/** Halves: a tap is quick, every way back takes its time. */
private const val TAPPED = 2
private const val RETURNED = 3

private fun arrive(way: Int, drift: Int, slow: Int): EnterTransition =
    slideInHorizontally(tween((OUT_MS + IN_MS) * slow / 2, easing = DriftEasing)) { way * it / drift } +
        fadeIn(tween(IN_MS * slow / 2, delayMillis = OUT_MS * slow / 2))

private fun leave(way: Int, drift: Int, slow: Int): ExitTransition =
    slideOutHorizontally(tween((OUT_MS + IN_MS) * slow / 2, easing = DriftEasing)) { -way * it / drift } +
        fadeOut(tween(OUT_MS * slow / 2))

private val NavEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
    if (isTabSwitch()) arrive(tabWay(), TAB_DRIFT, TAPPED) else arrive(1, PAGE_DRIFT, TAPPED)
}
private val NavExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
    if (isTabSwitch()) leave(tabWay(), TAB_DRIFT, TAPPED) else leave(1, PAGE_DRIFT, TAPPED)
}
private val NavPopEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
    if (isTabSwitch()) arrive(tabWay(), TAB_DRIFT, RETURNED) else arrive(-1, PAGE_DRIFT, RETURNED)
}
private val NavPopExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
    if (isTabSwitch()) leave(tabWay(), TAB_DRIFT, RETURNED) else leave(-1, PAGE_DRIFT, RETURNED)
}

/** The status bar's height: a page reaches up under it, its content starts below. */
private val LocalPageTop = compositionLocalOf { 0.dp }

private class TabBack(val nav: NavHostController, val leads: Boolean, val go: () -> Unit)

private val LocalTabBack = compositionLocalOf<TabBack?> { null }

/** A route's page. The old one is gone before the new one comes, so neither needs a ground of its own. */
private fun NavGraphBuilder.page(
    route: String,
    arguments: List<NamedNavArgument> = emptyList(),
    content: @Composable AnimatedContentScope.(NavBackStackEntry) -> Unit,
) = composable(route, arguments) { entry ->
    val back = LocalTabBack.current
    val give = when {
        back == null -> Modifier
        // A tab's first page leads to the tab before it, every other page to the one it was opened from.
        route in TAB_ROUTES -> Modifier.giveBack(back.nav, entry, back.leads, back.go)
        else -> Modifier.giveBack(back.nav, entry, leads = true) { back.nav.popBackStack() }
    }
    Box(Modifier.fillMaxSize().then(give).padding(top = LocalPageTop.current)) { this@composable.content(entry) }
}

/** Registers every route from [PokyhDestinations] to its real screen composable. How they change: [arrive] and [leave]. */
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
        predictivePopEnterTransition = { NavPopEnter() },
        predictivePopExitTransition = { NavPopExit() },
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
