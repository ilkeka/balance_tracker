package me.ilker.sync.platform

import androidx.compose.runtime.Composable

/**
 * Gives platform code the ambient it needs while the app is running.
 *
 * The Bluetooth transport needs a `Context` to open a GATT connection, but the common sync layer must
 * not reference one, and the transport interface is deliberately context-free. This is installed once
 * near the app root so automatic sync also works from home, where there is no sync screen to bind it.
 * Targets that need nothing implement this as a no-op.
 */
@Composable
expect fun BindSyncPlatformContext()

/**
 * Asks for the notification permission that the background sync service needs, when the platform has
 * one.
 *
 * [enabled] is true while a pairing exists and background sync is meant to run. The request is made
 * only when the permission is still missing, and only once per app process, so recomposition and
 * rotation do not repeat it. Platforms without runtime notification permissions do nothing.
 */
@Composable
expect fun RequestBackgroundSyncNotificationPermission(enabled: Boolean)

/**
 * Opens the system prompt to turn Bluetooth on, reporting true when it ends up enabled.
 *
 * Used when the user starts a search: the system dialog is the supported way to ask, and the caller
 * only begins scanning once the radio is actually on. Platforms without Bluetooth report true so the
 * normal discovery path can report that the feature is unsupported.
 */
@Composable
expect fun RequestBluetoothEnabled(onResult: (enabled: Boolean) -> Unit)

/**
 * Asks for whatever the platform needs before it can talk to a nearby device, then reports whether it
 * got it.
 *
 * Requested at the moment the user asks to look for devices rather than at startup, so the prompt
 * arrives next to the action it enables instead of in front of a screen the user did not come here
 * for. Targets that need nothing report success immediately.
 */
@Composable
internal expect fun RequestNearbyDevicePermissions(onResult: (granted: Boolean) -> Unit)

/**
 * Whether the nearby-device permissions are already held.
 *
 * Checked when home resumes or the sync screen opens, so a paired phone can start watching for its
 * peer without putting a permission prompt in front of a screen the user has not asked anything of
 * yet. Targets that need nothing report true.
 */
internal expect fun hasNearbyDevicePermissions(): Boolean
