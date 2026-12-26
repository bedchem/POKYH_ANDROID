package dev.plattnericus.pokyh
import android.content.Context
import dev.plattnericus.pokyh.ui.components.AboveHost
import dev.plattnericus.pokyh.core.widgets.WidgetDataBridge
import dev.plattnericus.pokyh.core.art.LocalSeason
import dev.plattnericus.pokyh.ui.theme.PokyhThemeMode
import android.app.UiModeManager
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import androidx.compose.ui.graphics.toArgb
import androidx.compose.runtime.remember
import androidx.compose.runtime.SideEffect
import android.graphics.drawable.ColorDrawable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dev.plattnericus.pokyh.ui.components.TapHost
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.LaunchedEffect
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import dev.plattnericus.pokyh.core.art.LocalArtStyle
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.core.i18n.LocalStrings
import dev.plattnericus.pokyh.core.i18n.stringsFor
import dev.plattnericus.pokyh.core.usage.UsageReporter
import dev.plattnericus.pokyh.state.AppState
import dev.plattnericus.pokyh.ui.PokyhApp
import dev.plattnericus.pokyh.ui.theme.PokyhAppTheme
import dev.plattnericus.pokyh.ui.theme.ThemeReveal
import javax.inject.Inject

/**
 * Single-activity host (POKYHApp.swift's `WindowGroup`) — the whole UI lives in [PokyhApp].
 * [AppState] is a plain Hilt singleton (not a `@HiltViewModel`), so it's field-injected here and
 * threaded down as a parameter, rather than fetched from inside a composable with `hiltViewModel()`.
 */
@AndroidEntryPoint
// A FragmentActivity, not a plain ComponentActivity: androidx.biometric hosts its prompt in a
// fragment, so the Lock screen's `LocalContext as FragmentActivity` lookup — and with it the
// whole fingerprint unlock — silently did nothing while this was a ComponentActivity.
class MainActivity : FragmentActivity() {

    @Inject lateinit var appState: AppState
    @Inject lateinit var usageReporter: UsageReporter
    @Inject lateinit var widgets: WidgetDataBridge

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // A notification tapped while the app was open: go to its screen.
        dev.plattnericus.pokyh.core.notifications.NotificationRoute.offer(intent)
        // The website's sign-in code, read with the phone's own camera.
        dev.plattnericus.pokyh.ui.settings.WebSignInLink.offer(intent)
        // A shared comment's link.
        dev.plattnericus.pokyh.core.notifications.SharedLink.offer(intent)
    }

    override fun onStart() {
        WidgetDataBridge.appShown()
        super.onStart()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) widgets.appHidden()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Before Hilt builds the app's state, which has the widgets drawn as soon as it is there.
        WidgetDataBridge.appShown()
        super.onCreate(savedInstanceState)
        dev.plattnericus.pokyh.core.diagnostics.CrashLog.stage(this, "window")
        // A changed phone language recreates the activity: follow it (unless one was chosen).
        I18n.refresh()
        // Started by tapping a notification: its screen opens once the app is unlocked.
        if (savedInstanceState == null) {
            dev.plattnericus.pokyh.core.notifications.NotificationRoute.offer(intent)
            // Opened by the website's sign-in code: confirmed once the app is unlocked.
            dev.plattnericus.pokyh.ui.settings.WebSignInLink.offer(intent)
            // Opened by a shared comment's link: its screen opens once the app is unlocked.
            dev.plattnericus.pokyh.core.notifications.SharedLink.offer(intent)
        }

        // Now actually wired up (AndroidManifest.xml launches into Theme.Pokyh.Splash, which
        // installSplashScreen() below reads): keeps the themed system splash on screen until
        // AppState.isReady, covering the pre-Compose gap the in-Compose Box below never could.
        // Theme-invariant splash background (see Theme.Pokyh.Splash's doc) means this can't
        // flash a mismatched color against the in-app dark-mode override either. Called after
        // super.onCreate() (not before, despite most installSplashScreen() samples) because
        // Hilt's field injection into `appState` happens inside that super call.
        val splashScreen = installSplashScreen()
        // Until the app's own first picture is there, and then gone at once: that picture has the
        // mascot where the logo was (Seat.Logo), so there is no cut between the two.
        var begun = false
        splashScreen.setKeepOnScreenCondition { !begun }
        splashScreen.setOnExitAnimationListener { it.remove() }

        enableEdgeToEdge()

        // App-wide (not per-Activity) background/foreground signal for auto-lock — the Android
        // analog of POKYHApp.swift's `.onChange(of: scenePhase)` on `.background`/`.active`.
        // The same signal drives the usage statistics (foreground time, see UsageReporter).
        usageReporter.start()
        followProcess(applicationContext, appState, usageReporter)

        setContent {
            val themeMode by appState.themeMode.collectAsStateWithLifecycle()
            // Back to the phone's own theme: it has to be heard again before it can be followed.
            LaunchedEffect(themeMode) { if (themeMode == PokyhThemeMode.System) tellSystemTheme(applicationContext, themeMode) }
            val isReady by appState.isReady.collectAsStateWithLifecycle()

            // One system prompt, on the home screen after the app's own question (AppState.askForNotifPermission).
            val requestNotifPermission by appState.requestNotifPermission.collectAsStateWithLifecycle()
            val notifPermissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission(),
            ) { granted -> if (granted) appState.notificationsAllowed() }
            LaunchedEffect(requestNotifPermission) {
                if (requestNotifPermission) {
                    if (Build.VERSION.SDK_INT >= 33) {
                        notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    appState.notifPermissionRequested()
                }
            }

            // Every screen reads its texts from here, so choosing a language redraws them all.
            val lang by I18n.lang.collectAsStateWithLifecycle()
            val art by appState.art.collectAsStateWithLifecycle()
            CompositionLocalProvider(LocalStrings provides stringsFor(lang), LocalArtStyle provides art.shown, LocalSeason provides art.season) {
                PokyhAppTheme(themeMode) {
                    // The ground of everything, painted once: by the window itself.
                    val ground = remember { ColorDrawable().also(window::setBackgroundDrawable) }
                    val color = PokyhTheme.colors.bg.toArgb()
                    SideEffect { ground.color = color }
                    if (isReady) {
                        ThemeReveal { TapHost { AboveHost { PokyhApp(appState) } } }
                        SideEffect { begun = true }
                    }
                }
            }
        }
    }

    private companion object {
        private var followed = false

        /**
         * Once per process, and without the activity: one observer more with each new activity
         * told the app several times that it came back, and kept every former activity in memory.
         */
        fun followProcess(context: Context, appState: AppState, usageReporter: UsageReporter) {
            if (followed) return
            followed = true
            ProcessLifecycleOwner.get().lifecycle.addObserver(
                LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_STOP -> {
                            tellSystemTheme(context, appState.themeMode.value)
                            usageReporter.onBackground()
                            appState.onAppBackgrounded()
                        }
                        Lifecycle.Event.ON_START -> {
                            appState.onAppForegrounded()
                            usageReporter.onForeground()
                        }
                        else -> Unit
                    }
                },
            )
        }

        /**
         * The theme chosen in the app, for what the system draws of it by itself: the picture while it
         * starts. Told on the way out, since every change goes through the whole app once more.
         */
        fun tellSystemTheme(context: Context, mode: PokyhThemeMode) {
            if (Build.VERSION.SDK_INT < 31) return
            context.getSystemService(UiModeManager::class.java)?.setApplicationNightMode(
                when (mode) {
                    PokyhThemeMode.System -> UiModeManager.MODE_NIGHT_AUTO
                    PokyhThemeMode.Light -> UiModeManager.MODE_NIGHT_NO
                    PokyhThemeMode.Dark -> UiModeManager.MODE_NIGHT_YES
                },
            )
        }
    }
}
