package me.ilker.sync.platform

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import me.ilker.sync.transport.AndroidContextHolder
import me.ilker.sync.transport.LegacyScanPermission

@Composable
actual fun BindSyncPlatformContext() {
    val context = LocalContext.current

    // Only the application context is kept, and it is intentionally not cleared on dispose: the
    // background sync service may outlive the composition, and it needs the context to open BLE.
    // The application itself also records it at process start, so this is just a safety net for a
    // process that somehow reached the UI first.
    DisposableEffect(context) {
        AndroidContextHolder.context = context.applicationContext
        onDispose { }
    }
}

/**
 * Requests the notification permission the foreground sync service posts through.
 *
 * Android 13 made notifications a runtime grant. Without it the service still runs, but its ongoing
 * notification is only listed in the task manager, which makes the background work look invisible.
 * The prompt is tied to an actual pairing rather than app startup, and is asked once per process so
 * recomposition does not repeat it.
 */
@Composable
actual fun RequestBackgroundSyncNotificationPermission(enabled: Boolean) {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    var requested by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(enabled, context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return@LaunchedEffect
        if (!enabled || requested) return@LaunchedEffect
        if (context.hasPermission(Manifest.permission.POST_NOTIFICATIONS)) return@LaunchedEffect

        requested = true
        launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}

/**
 * Opens Android's own "turn on Bluetooth" dialog when the radio is off.
 *
 * The request is an Activity result rather than a silent `enable()` call: enabling the radio changes a
 * system-wide setting, and only the system dialog can ask the user for it. The nearby-device
 * permissions are requested first by the screen, because Android 12+ requires BLUETOOTH_CONNECT to
 * even read the adapter state or launch this intent.
 */
@SuppressLint("MissingPermission")
@Composable
actual fun RequestBluetoothEnabled(onResult: (enabled: Boolean) -> Unit) {
    val context = LocalContext.current
    val currentOnResult = rememberUpdatedState(onResult)

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
        // Some OEMs report a cancellation even after switching the radio on, so the live adapter
        // state is the deciding signal and the result code is only a fallback.
        currentOnResult.value(result.resultCode == Activity.RESULT_OK || adapter?.isEnabled == true)
    }

    LaunchedEffect(context) {
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
        if (adapter == null) {
            currentOnResult.value(false)
            return@LaunchedEffect
        }
        if (adapter.isEnabled) {
            currentOnResult.value(true)
            return@LaunchedEffect
        }

        val launched = runCatching {
            launcher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
        }.isSuccess
        if (!launched) currentOnResult.value(false)
    }
}

/**
 * Requests the runtime Bluetooth permissions, skipping the prompt entirely when they are already held.
 *
 * Advertise is separate from scan and connect and was added in the same API level, but the three are
 * asked for together: the flow needs all of them, and asking separately would mean three prompts in a
 * row for one action.
 */
@Composable
internal actual fun RequestNearbyDevicePermissions(onResult: (granted: Boolean) -> Unit) {
    val context = LocalContext.current
    val currentOnResult = rememberUpdatedState(onResult)

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted -> currentOnResult.value(granted.values.all { it }) }

    LaunchedEffect(context) {
        val missing = context.missingNearbyDevicePermissions()
        if (missing.isEmpty()) {
            currentOnResult.value(true)
        } else {
            launcher.launch(missing.toTypedArray())
        }
    }
}

private fun Context.missingNearbyDevicePermissions(): List<String> = buildList {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        add(Manifest.permission.BLUETOOTH_CONNECT)
        add(Manifest.permission.BLUETOOTH_SCAN)
        add(Manifest.permission.BLUETOOTH_ADVERTISE)
    } else {
        add(LegacyScanPermission)
    }
}.filterNot(::hasPermission)

private fun Context.hasPermission(permission: String): Boolean =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

/**
 * Read from the application context the screen installs, so it answers without a composition.
 *
 * False while the screen is not composed: there is nothing to open then, and the caller treats that
 * the same as a missing permission.
 */
internal actual fun hasNearbyDevicePermissions(): Boolean {
    val context = AndroidContextHolder.context ?: return false
    return context.missingNearbyDevicePermissions().isEmpty()
}
