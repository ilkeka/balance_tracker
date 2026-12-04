package me.ilker.sync.transport

import android.content.Context

/**
 * The BLE transport needs a [Context] to open a GATT connection, but the transport interface is
 * deliberately context-free so the common sync layer stays platform agnostic. The app root records
 * the application context so both the sync screen and home automatic sync can use it.
 */
object AndroidContextHolder {
    var context: Context? = null
}
