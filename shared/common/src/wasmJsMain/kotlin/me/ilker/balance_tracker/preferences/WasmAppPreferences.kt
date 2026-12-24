package me.ilker.balance_tracker.preferences

import kotlin.js.ExperimentalWasmJsInterop
import kotlinx.datetime.LocalDate
import me.ilker.balance_tracker.theme.ThemePreference

internal class WasmAppPreferences : AppPreferences {
    override fun themePreference(): ThemePreference {
        val stored = readThemePreference()

        return ThemePreference.entries.firstOrNull { it.name == stored } ?: ThemePreference.System
    }

    override fun setThemePreference(preference: ThemePreference) {
        writeThemePreference(value = preference.name)
    }

    override fun recurringDueTodayDismissedOn(): LocalDate? = readRecurringDueTodayDismissedOn()
        ?.let { stored -> runCatching { LocalDate.parse(stored) }.getOrNull() }

    override fun setRecurringDueTodayDismissedOn(date: LocalDate) {
        writeRecurringDueTodayDismissedOn(value = date.toString())
    }
}

@OptIn(ExperimentalWasmJsInterop::class)
private fun readThemePreference(): String? =
    js("window.localStorage.getItem('theme_preference')")

@OptIn(ExperimentalWasmJsInterop::class)
private fun writeThemePreference(value: String) {
    js("window.localStorage.setItem('theme_preference', value)")
}

@OptIn(ExperimentalWasmJsInterop::class)
private fun readRecurringDueTodayDismissedOn(): String? =
    js("window.localStorage.getItem('recurring_due_today_dismissed_on')")

@OptIn(ExperimentalWasmJsInterop::class)
private fun writeRecurringDueTodayDismissedOn(value: String) {
    js("window.localStorage.setItem('recurring_due_today_dismissed_on', value)")
}
