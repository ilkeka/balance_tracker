package me.ilker.balance_tracker.preferences

import kotlinx.datetime.LocalDate
import me.ilker.balance_tracker.theme.ThemePreference

interface AppPreferences {
    fun themePreference(): ThemePreference

    fun setThemePreference(preference: ThemePreference)

    fun recurringDueTodayDismissedOn(): LocalDate?

    fun setRecurringDueTodayDismissedOn(date: LocalDate)
}
