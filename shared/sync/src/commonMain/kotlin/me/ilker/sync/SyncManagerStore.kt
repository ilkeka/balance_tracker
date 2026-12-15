package me.ilker.sync

import me.ilker.balance_tracker.sdk.BalanceTrackerSDK

/**
 * The one [SyncManager] shared by the UI.
 *
 * Sync is manual, but the manager outlives the sync screen: navigating away disposes the
 * destination while an in-flight transfer is still allowed to finish. A process-wide instance also
 * means returning to the screen shows the same link and state instead of rebuilding them.
 *
 * All entry points are created on their platform's main thread, so the lazy initialisation does not
 * need a lock. The instance lives for the whole process and is intentionally never closed: closing it
 * would cancel the coroutine scope a running transfer depends on.
 */
object SyncManagerStore {
    private var instance: SyncManager? = null

    fun get(sdk: BalanceTrackerSDK): SyncManager =
        instance ?: SyncManager(sdk = sdk).also { instance = it }
}
