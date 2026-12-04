package me.ilker.sync

import me.ilker.balance_tracker.sdk.BalanceTrackerSDK

/**
 * The one [SyncManager] shared by the UI and the platform background sync service.
 *
 * Automatic sync has to keep using the same link and state after the last screen goes away, and the
 * UI has to see the result when it comes back. A process-wide instance gives both sides the same
 * manager instead of one instance scanning while another one owns the advertisement.
 *
 * All entry points are created on their platform's main thread, so the lazy initialisation does not
 * need a lock. The instance lives for the whole process and is intentionally never closed: closing it
 * would cancel the coroutine scope that the background service depends on.
 */
object SyncManagerStore {
    private var instance: SyncManager? = null

    fun get(sdk: BalanceTrackerSDK): SyncManager =
        instance ?: SyncManager(sdk = sdk).also { instance = it }
}
