package me.ilker.balance_tracker.preferences

import java.util.prefs.Preferences
import kotlinx.datetime.LocalDate
import me.ilker.balance_tracker.theme.ThemePreference

internal class JvmAppPreferences : AppPreferences {
    private val preferences = Preferences.userRoot()
        .node("me")
        .node("ilker")
        .node("balance_tracker")

    override fun themePreference(): ThemePreference = preferences
        .get(ThemePreferenceKey, null)
        ?.let { stored -> ThemePreference.entries.firstOrNull { it.name == stored } }
        ?: ThemePreference.System

    override fun setThemePreference(preference: ThemePreference) {
        preferences.put(ThemePreferenceKey, preference.name)

        flush()
    }

    override fun recurringDueTodayDismissedOn(): LocalDate? = preferences
        .get(RecurringDueTodayDismissedOnKey, null)
        ?.let { stored -> runCatching { LocalDate.parse(stored) }.getOrNull() }

    override fun setRecurringDueTodayDismissedOn(date: LocalDate) {
        preferences.put(RecurringDueTodayDismissedOnKey, date.toString())

        flush()
    }

    private fun flush() {
        try {
            preferences.flush()
        } catch (_: Exception) {
            // The preference is still kept in memory and will be written when possible.
        }
    }

    private companion object {
        const val ThemePreferenceKey = "theme_preference"
        const val RecurringDueTodayDismissedOnKey = "recurring_due_today_dismissed_on"
    }
}
