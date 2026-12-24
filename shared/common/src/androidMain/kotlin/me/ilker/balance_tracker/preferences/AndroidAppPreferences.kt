package me.ilker.balance_tracker.preferences

import android.content.Context
import kotlinx.datetime.LocalDate
import me.ilker.balance_tracker.theme.ThemePreference

internal class AndroidAppPreferences(context: Context) : AppPreferences {
    private val preferences = context.applicationContext
        .getSharedPreferences(PreferencesName, Context.MODE_PRIVATE)

    override fun themePreference(): ThemePreference = preferences
        .getString(ThemePreferenceKey, null)
        ?.let { stored -> ThemePreference.entries.firstOrNull { it.name == stored } }
        ?: ThemePreference.System

    override fun setThemePreference(preference: ThemePreference) {
        preferences
            .edit()
            .putString(ThemePreferenceKey, preference.name)
            .apply()
    }

    override fun recurringDueTodayDismissedOn(): LocalDate? = preferences
        .getString(RecurringDueTodayDismissedOnKey, null)
        ?.let { stored -> runCatching { LocalDate.parse(stored) }.getOrNull() }

    override fun setRecurringDueTodayDismissedOn(date: LocalDate) {
        preferences
            .edit()
            .putString(RecurringDueTodayDismissedOnKey, date.toString())
            .apply()
    }

    private companion object {
        const val PreferencesName = "app_settings"
        const val ThemePreferenceKey = "theme_preference"
        const val RecurringDueTodayDismissedOnKey = "recurring_due_today_dismissed_on"
    }
}
