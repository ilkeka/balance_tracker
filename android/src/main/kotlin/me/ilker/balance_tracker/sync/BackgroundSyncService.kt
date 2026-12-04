package me.ilker.balance_tracker.sync

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import me.ilker.balance_tracker.MainActivity
import me.ilker.balance_tracker.R
import me.ilker.balance_tracker.sdk.BalanceTrackerSDK
import me.ilker.sync.SyncIntent
import me.ilker.sync.SyncManager
import me.ilker.sync.SyncManagerStore
import me.ilker.sync.transport.AndroidContextHolder
import org.koin.core.context.GlobalContext

/**
 * Keeps paired-device sync running while the app is not in front.
 *
 * Android does not let an ordinary background process keep scanning, advertising and holding GATT
 * connections: an app that leaves the foreground has its Bluetooth work throttled and its process
 * is a prime candidate for eviction. A `connectedDevice` foreground service is the supported way to
 * stay alive for exactly this kind of work, at the cost of the ongoing notification posted below.
 *
 * The service deliberately does not own a second sync manager. It drives the same process-wide
 * [SyncManager] the UI uses, so the link, the tie-break and the merge state are never duplicated.
 * It stops itself as soon as the pairing is gone.
 */
class BackgroundSyncService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var manager: SyncManager
    private var foregroundStarted = false

    override fun onCreate() {
        super.onCreate()

        // The service can be created by a sticky restart after the process was killed. The application
        // binds this context before Koin, but this is a cheap safety net for that path.
        AndroidContextHolder.context = applicationContext

        val sdk = GlobalContext.get().get<BalanceTrackerSDK>()
        manager = SyncManagerStore.get(sdk = sdk)

        createNotificationChannel()
        foregroundStarted = runCatching {
            val notification = buildNotification()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NotificationId,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                )
            } else {
                startForeground(NotificationId, notification)
            }
        }.onFailure { error ->
            // Starting a foreground service can be refused when the app has no Bluetooth grant, or
            // when the platform does not allow a background start. There is no safe way to keep the
            // link alive in that state, so let the service end instead of running without its
            // required notification.
            Log.e(LogTag, "Could not enter the foreground; background sync will stay off", error)
        }.isSuccess

        if (!foregroundStarted) {
            stopSelf()
            return
        }
        manager.sendIntent(SyncIntent.BackgroundStarted)

        // A service can outlive the pairing: the user may unpair here or on the other device. The
        // manager is the single source of truth, so the service watches it rather than keeping a
        // second copy of the paired flag that could drift.
        scope.launch {
            manager.state.collect { state ->
                if (!state.isLoading && !state.paired) stopSelf()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!foregroundStarted) return START_NOT_STICKY

        // A sticky restart arrives with a null intent and a freshly created manager. Re-asserting the
        // background intent is idempotent and is what reopens the link and the auto-sync loop.
        manager.sendIntent(SyncIntent.BackgroundStarted)
        return START_STICKY
    }

    override fun onDestroy() {
        if (foregroundStarted) manager.sendIntent(SyncIntent.BackgroundStopped)
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return

        val channel = NotificationChannel(
            ChannelId,
            getString(R.string.background_sync_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.background_sync_channel_description)
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, ChannelId)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        return builder
            .setSmallIcon(R.drawable.ic_app_monochrome)
            .setContentTitle(getString(R.string.background_sync_notification_title))
            .setContentText(getString(R.string.background_sync_notification_text))
            .setContentIntent(openApp)
            .setOngoing(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_SERVICE)
            .build()
    }

    companion object {
        private const val LogTag = "BalanceTrackerSync"
        private const val NotificationId = 4101
        private const val ChannelId = "paired_device_sync"

        /** Starts the service if it is not already running. Safe to call repeatedly. */
        fun start(context: Context) {
            val intent = Intent(context, BackgroundSyncService::class.java)
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }.onFailure { error ->
                // Foreground-service starts are restricted in the background on recent releases. A
                // refused start must not crash an app that is otherwise paired and idle.
                Log.w(LogTag, "Could not start background sync", error)
            }
        }

        /** Stops the service and releases whatever it was keeping alive. */
        fun stop(context: Context) {
            context.stopService(Intent(context, BackgroundSyncService::class.java))
        }
    }
}
