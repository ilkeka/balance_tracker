package me.ilker.balance_tracker.preferences

import kotlinx.datetime.LocalDate
import me.ilker.balance_tracker.theme.ThemePreference
import platform.Foundation.NSUserDefaults

internal class IosAppPreferences : AppPreferences {
    private val defaults = NSUserDefaults.standardUserDefaults

    override fun themePreference(): ThemePreference = defaults
        .stringForKey(ThemePreferenceKey)
        ?.let { stored -> ThemePreference.entries.firstOrNull { it.name == stored } }
        ?: ThemePreference.System

    override fun setThemePreference(preference: ThemePreference) {
        defaults.setObject(preference.name, forKey = ThemePreferenceKey)
    }

    override fun recurringDueTodayDismissedOn(): LocalDate? = defaults
        .stringForKey(RecurringDueTodayDismissedOnKey)
        ?.let { stored -> runCatching { LocalDate.parse(stored) }.getOrNull() }

    override fun setRecurringDueTodayDismissedOn(date: LocalDate) {
        defaults.setObject(date.toString(), forKey = RecurringDueTodayDismissedOnKey)
    }

    private companion object {
        const val ThemePreferenceKey = "theme_preference"
        const val RecurringDueTodayDismissedOnKey = "recurring_due_today_dismissed_on"
    }
}
