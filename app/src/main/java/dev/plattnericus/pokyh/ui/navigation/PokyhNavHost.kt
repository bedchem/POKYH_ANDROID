package dev.plattnericus.pokyh.ui.navigation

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
 * Push/pop timing.
 *
 * Every half of every transition runs for [NAV_MS] on the same easing, and
 * that symmetry is the whole point: the outgoing screen used to fade in
 * [PokyhMotion.durationFast] while still sliding for the full standard duration, so on a back
 * gesture the screen you were leaving vanished a third of the way through the movement and left
 * a visibly empty slide — the "broken" back animation. Two halves of one gesture have to agree.
 *
 * The incoming screen also starts only a quarter of the way off-screen rather than fully off:
 * at a full screen width the movement reads as a shove, which is exactly the kind of oversized
 * motion this app avoids.
 */
private val NavEasing = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0f, 0f, 1f)
private const val NAV_MS = 320
private fun <T> navTween() = tween<T>(NAV_MS, easing = NavEasing)

private val NavEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
    if (isTabSwitch()) {
        val way = tabWay()
        slideInHorizontally(navTween()) { way * it / TAB_DRIFT } + fadeIn(navTween())
    } else {
        slideInHorizontally(navTween()) { it / 4 } + fadeIn(navTween())
    }
}
private val NavExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
    if (isTabSwitch()) {
        val way = tabWay()
        slideOutHorizontally(navTween()) { -way * it / TAB_DRIFT } + fadeOut(navTween())
    } else {
        slideOutHorizontally(navTween()) { -it / 4 } + fadeOut(navTween())
    }
}
private val NavPopEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
    if (isTabSwitch()) {
        val way = tabWay()
        slideInHorizontally(navTween()) { way * it / TAB_DRIFT } + fadeIn(navTween())
    } else {
        slideInHorizontally(navTween()) { -it / 4 } + fadeIn(navTween())
    }
}
private val NavPopExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
    if (isTabSwitch()) {
        val way = tabWay()
        slideOutHorizontally(navTween()) { -way * it / TAB_DRIFT } + fadeOut(navTween())
    } else {
        slideOutHorizontally(navTween()) { it / 4 } + fadeOut(navTween())
    }
}

/** Registers every route from [PokyhDestinations] to its real screen composable. Tab-root <->
 * tab-root switches crossfade; every other push/pop slides+fades — see [PokyhMotion]. */
@Composable
fun PokyhNavHost(
    navController: NavHostController,
    startDestination: String,
    modifier: Modifier = Modifier,
) {
    NavHost(
        navController = navController,
        startDestination = startDestination,
        modifier = modifier,
        enterTransition = NavEnter,
        exitTransition = NavExit,
        popEnterTransition = NavPopEnter,
        popExitTransition = NavPopExit,
    ) {
        composable(PokyhDestinations.HOME) {
            dev.plattnericus.pokyh.ui.home.HomeScreen(
                onNavigate = { route -> navController.navigate(route) },
            )
        }
        composable(PokyhDestinations.TIMETABLE) {
            dev.plattnericus.pokyh.ui.timetable.TimetableScreen(
                onNavigate = { route -> navController.navigate(route) },
            )
        }
        composable(PokyhDestinations.SCHOOL_HUB) {
            dev.plattnericus.pokyh.ui.school.SchoolHubScreen(
                onNavigate = { route -> navController.navigate(route) },
            )
        }
        composable(PokyhDestinations.GRADES) {
            dev.plattnericus.pokyh.ui.grades.GradesScreen(
                onSubjectClick = { lessonId, year -> navController.navigate(PokyhDestinations.gradeSubject(lessonId, year)) },
                onNavigate = { route -> navController.navigate(route) },
            )
        }
        composable(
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
        composable(PokyhDestinations.MENSA) {
            dev.plattnericus.pokyh.ui.mensa.MensaScreen(
                onDishClick = { dishId -> navController.navigate(PokyhDestinations.dishDetail(dishId)) },
                onNavigate = { route -> navController.navigate(route) },
            )
        }
        composable(
            route = PokyhDestinations.MENSA_DISH,
            arguments = listOf(navArgument("dishId") { type = NavType.StringType }),
        ) {
            dev.plattnericus.pokyh.ui.mensa.DishDetailScreen(
                onBack = { navController.popBackStack() },
                onNavigate = { route -> navController.navigate(route) },
            )
        }
        composable(PokyhDestinations.MENSA_CHAT) {
            dev.plattnericus.pokyh.ui.mensa.MensaChatScreen(onNavigateBack = { navController.popBackStack() })
        }
        composable(PokyhDestinations.TODOS) {
            dev.plattnericus.pokyh.ui.todos.TodosScreen(
                onNavigateBack = { navController.popBackStack() },
            )
        }
        composable(PokyhDestinations.REMINDERS) {
            dev.plattnericus.pokyh.ui.reminders.RemindersScreen(
                onReminderClick = { id -> navController.navigate(PokyhDestinations.reminderDetail(id)) },
                onNavigateBack = { navController.popBackStack() },
            )
        }
        composable(
            route = PokyhDestinations.REMINDER_DETAIL,
            arguments = listOf(navArgument("reminderId") { type = NavType.StringType }),
        ) {
            dev.plattnericus.pokyh.ui.reminders.ReminderDetailScreen(
                onNavigateBack = { navController.popBackStack() },
            )
        }
        composable(
            route = "${PokyhDestinations.ABSENCES}?report={report}",
            arguments = listOf(androidx.navigation.navArgument("report") { type = androidx.navigation.NavType.BoolType; defaultValue = false }),
        ) { entry ->
            dev.plattnericus.pokyh.ui.absences.AbsencesScreen(
                onNavigateBack = { navController.popBackStack() },
                onNavigate = { route -> navController.navigate(route) },
                openReport = entry.arguments?.getBoolean("report") == true,
            )
        }
        composable(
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
        composable(PokyhDestinations.SEARCH) {
            dev.plattnericus.pokyh.ui.search.SearchScreen(
                onNavigateBack = { navController.popBackStack() },
                onNavigate = { route -> navController.navigate(route) },
            )
        }
        composable(PokyhDestinations.DEVICES) {
            dev.plattnericus.pokyh.ui.settings.DevicesScreen(onNavigateBack = { navController.popBackStack() })
        }
        composable(PokyhDestinations.SETTINGS) {
            dev.plattnericus.pokyh.ui.settings.SettingsScreen(
                onNavigateBack = { navController.popBackStack() },
                onNavigate = { route -> navController.navigate(route) },
            )
        }
        composable(
            route = "${PokyhDestinations.MESSAGES}?compose={compose}",
            arguments = listOf(androidx.navigation.navArgument("compose") { type = androidx.navigation.NavType.BoolType; defaultValue = false }),
        ) { entry ->
            dev.plattnericus.pokyh.ui.messages.MessagesScreen(
                openCompose = entry.arguments?.getBoolean("compose") == true,
                onMessageClick = { id, reply -> navController.navigate(PokyhDestinations.messageDetail(id, reply)) },
                onNavigateBack = { navController.popBackStack() },
            )
        }
        composable(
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
        composable(PokyhDestinations.CLASSREG_EVENTS) {
            dev.plattnericus.pokyh.ui.classreg.ClassregEventsScreen(
                onNavigateBack = { navController.popBackStack() },
            )
        }
        composable(PokyhDestinations.REGISTER_NOTEBOOK) {
            dev.plattnericus.pokyh.ui.register.RegisterNotebookScreen(onNavigateBack = { navController.popBackStack() })
        }
        composable(PokyhDestinations.REGISTER_DOCUMENTS) {
            dev.plattnericus.pokyh.ui.register.RegisterDocumentsScreen(onNavigateBack = { navController.popBackStack() })
        }
        composable(PokyhDestinations.CLASSROOM) {
            dev.plattnericus.pokyh.ui.classroom.ClassScreen(
                onNavigateBack = { navController.popBackStack() },
                onNavigate = { route -> navController.navigate(route) },
            )
        }
        composable(PokyhDestinations.PROFILE) {
            dev.plattnericus.pokyh.ui.profile.ProfileScreen(
                onNavigateUp = { navController.popBackStack() },
                onConnectionStatus = { navController.navigate(PokyhDestinations.CONNECTION_STATUS) },
                onOpenStats = { navController.navigate(PokyhDestinations.PROFILE_STATS) },
                onOpenSettings = { navController.navigate(PokyhDestinations.SETTINGS) },
            )
        }
        composable(PokyhDestinations.PROFILE_STATS) {
            dev.plattnericus.pokyh.ui.profile.StatsScreen(
                onNavigateBack = { navController.popBackStack() },
            )
        }
        composable(PokyhDestinations.CONNECTION_STATUS) {
            dev.plattnericus.pokyh.ui.profile.ConnectionStatusScreen(
                onNavigateUp = { navController.popBackStack() },
            )
        }
        composable(PokyhDestinations.LOGIN) {
            // The primary (non-additional) Login/Lock phases are rendered directly by PokyhApp's
            // `AppState.phase` switch, not pushed here (ContentView.swift's phase switch isn't a
            // NavigationStack push). This route entry is what a pushed "Konto hinzufügen" flow
            // (e.g. from ProfileScreen) lands on, so it's always the `isAdditional = true` sheet.
            dev.plattnericus.pokyh.ui.login.LoginScreen(
                isAdditional = true,
                onCancel = { navController.popBackStack() },
            )
        }
        composable(PokyhDestinations.LOCK) {
            dev.plattnericus.pokyh.ui.lock.LockScreen()
        }
    }
}
