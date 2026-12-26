package dev.plattnericus.pokyh

import dev.plattnericus.pokyh.core.images.CalmPictures
import dev.plattnericus.pokyh.core.calm.Work
import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.request.crossfade
import dagger.hilt.android.HiltAndroidApp
import dev.plattnericus.pokyh.core.diagnostics.CrashLog
import dev.plattnericus.pokyh.core.notifications.NotificationSyncWorker
import dev.plattnericus.pokyh.core.notifications.PokyhNotifications
import dev.plattnericus.pokyh.core.update.LegacyFlutterCleanup
import dev.plattnericus.pokyh.data.sync.Outbox
import java.util.concurrent.TimeUnit
import javax.inject.Inject

/**
 * Hilt entry point (POKYHApp.swift). Also owns the two pieces of app-wide (not per-Activity)
 * background setup iOS does in `init()`/`AppDelegate`: creating the notification channel up
 * front — so [dev.plattnericus.pokyh.core.notifications.ReminderAlarmReceiver] can post into it
 * even from a cold process an alarm just woke — and registering [NotificationSyncWorker]'s
 * periodic run (`BackgroundRefresh.register()` + an initial `.schedule()`, folded into one
 * `enqueueUniquePeriodicWork` since WorkManager — unlike `BGTaskScheduler` — reschedules itself).
 * See [dev.plattnericus.pokyh.MainActivity] for the UI-process wiring (splash, edge-to-edge,
 * app-lifecycle → [dev.plattnericus.pokyh.state.AppState] auto-lock).
 */
@HiltAndroidApp
class PokyhApplication : Application(), Configuration.Provider, SingletonImageLoader.Factory {

    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var pokyhNotifications: PokyhNotifications
    @Inject lateinit var outbox: Outbox

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    /**
     * Pictures fade in when they arrive; one that is in memory already is simply there. They are
     * fetched and unpacked behind the drawing ([Work]) and never during a motion ([CalmPictures]).
     */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .fetcherCoroutineContext(Work.waiting)
            .decoderCoroutineContext(Work.reading)
            .components { add(CalmPictures) }
            .crossfade(180)
            .build()

    override fun attachBaseContext(base: android.content.Context) {
        super.attachBaseContext(base)
        // Before the content providers and Hilt: a crash in either is written down as well.
        CrashLog.install(base)
    }

    override fun onCreate() {
        // Before Hilt builds anything: how the last run ended, if it died where the crash handler
        // can't see (native code, or before the handler was there).
        CrashLog.start(this)
        super.onCreate()
        // Everything below is a convenience the app can start without. Some phones' system
        // services throw where others don't; one of them failing must not keep it from opening.
        // The language first: notification channels and the first texts already speak it.
        CrashLog.optional("language") { dev.plattnericus.pokyh.core.i18n.I18n.init(this) }
        CrashLog.optional("grade order") { dev.plattnericus.pokyh.core.util.GradeEntryOrder.init(this) }
        // Leftovers of the Flutter app this version replaced (off the main thread: file I/O).
        Thread { CrashLog.optional("cleanup") { LegacyFlutterCleanup.runIfNeeded(this) } }.start()
        CrashLog.optional("notification channel") { pokyhNotifications.ensureChannels() }
        CrashLog.optional("shortcuts") { dev.plattnericus.pokyh.core.shortcuts.AppShortcuts.follow(this) }
        // Queued Todos/Erinnerungen go out as soon as there is a connection — app-wide, not per screen.
        CrashLog.optional("outbox") { outbox.start() }

        // The manifest's WorkManagerInitializer removal (see AndroidManifest.xml) means nothing
        // else initializes WorkManager: whoever asks for it first does, with the Hilt-aware config
        // above (Configuration.Provider), so NotificationSyncWorker's @AssistedInject constructor
        // actually gets resolved. Not on the main thread: it opens its database, and the first
        // picture of the app would wait for that.
        Thread {
            CrashLog.optional("work manager") {
                val request = PeriodicWorkRequestBuilder<NotificationSyncWorker>(15, TimeUnit.MINUTES)
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .build()
                WorkManager.getInstance(this).enqueueUniquePeriodicWork(
                    NotificationSyncWorker.UNIQUE_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request,
                )
            }
        }.start()
    }
}
