package me.ilker.sync.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect

@Composable
actual fun BindSyncPlatformContext() = Unit

/** iOS has no background sync service in this build, so there is no notification permission. */
@Composable
actual fun RequestBackgroundSyncNotificationPermission(enabled: Boolean) = Unit

/** iOS has no Bluetooth link in this build, so there is nothing to enable. */
@Composable
actual fun RequestBluetoothEnabled(onResult: (enabled: Boolean) -> Unit) {
    LaunchedEffect(Unit) { onResult(true) }
}

/** iOS has no nearby-device link in this build, so there is nothing to ask for. */
@Composable
internal actual fun RequestNearbyDevicePermissions(onResult: (granted: Boolean) -> Unit) {
    onResult(true)
}

/** No radio in this build, so nothing can be missing. */
internal actual fun hasNearbyDevicePermissions(): Boolean = true