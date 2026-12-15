package me.ilker.balance_tracker

import android.app.Application
import me.ilker.sync.transport.AndroidContextHolder
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext.startKoin

class MainApplication : Application() {
    override fun onCreate() {
        super.onCreate()

        // Bound here rather than only from a screen: the Bluetooth transport reads it through the
        // sync platform context, and having it from process start keeps that lookup simple.
        AndroidContextHolder.context = applicationContext

        startKoin {
            androidContext(this@MainApplication)
            modules(appModule)
        }
    }
}
