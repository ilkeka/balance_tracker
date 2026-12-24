package me.ilker.transaction.recurring.views

import androidx.compose.runtime.Composable
import me.ilker.balance_tracker.resources.Res
import me.ilker.balance_tracker.resources.frequency_daily
import me.ilker.balance_tracker.resources.frequency_monthly
import me.ilker.balance_tracker.resources.frequency_weekly
import me.ilker.balance_tracker.resources.frequency_yearly
import me.ilker.balance_tracker.sdk.RecurringFrequency
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun RecurringFrequency.label(): String = stringResource(
    when (this) {
        RecurringFrequency.Daily -> Res.string.frequency_daily
        RecurringFrequency.Weekly -> Res.string.frequency_weekly
        RecurringFrequency.Monthly -> Res.string.frequency_monthly
        RecurringFrequency.Yearly -> Res.string.frequency_yearly
    }
)
