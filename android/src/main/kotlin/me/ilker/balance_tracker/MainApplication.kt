package me.ilker.balance_tracker

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import me.ilker.balance_tracker.sdk.BalanceTrackerSDK
import me.ilker.balance_tracker.sync.BackgroundSyncService
import me.ilker.sync.SyncIntent
import me.ilker.sync.SyncManagerStore
import me.ilker.sync.transport.AndroidContextHolder
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.GlobalContext.startKoin

class MainApplication : Application() {
    /** Lives as long as the process; used only to watch the pairing for the background service. */
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()

        // Bound here rather than from a screen: the background service can outlive every composition
        // and still needs the application context to open Bluetooth.
        AndroidContextHolder.context = applicationContext

        startKoin {
            androidContext(this@MainApplication)
            modules(appModule)
        }

        val sdk = GlobalContext.get().get<BalanceTrackerSDK>()
        val manager = SyncManagerStore.get(sdk = sdk)

        // Learn whether this install is already paired before any screen exists. A process that was
        // restarted while away then starts its service without the user opening the app.
        manager.sendIntent(SyncIntent.Refresh)

        appScope.launch {
            manager.state
                .map { state -> state.isLoading to state.paired }
                .distinctUntilChanged()
                .collect { (loading, paired) ->
                    if (loading) return@collect
                    if (paired) {
                        BackgroundSyncService.start(this@MainApplication)
                    } else {
                        BackgroundSyncService.stop(this@MainApplication)
                    }
                }
        }
    }
}
