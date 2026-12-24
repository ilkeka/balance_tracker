package me.ilker.transaction.common

import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

/**
 * Material's date picker lays each day out in a fixed 40dp square, so a large system font scale
 * clips the numbers out of their cells. Cap the font scale inside the picker only; the rest of the
 * app keeps following the user's setting.
 */
private const val MaxDatePickerFontScale = 1.3f

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TransactionDatePicker(
    state: DatePickerState,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(
            density = density.density,
            fontScale = density.fontScale.coerceAtMost(MaxDatePickerFontScale)
        )
    ) {
        DatePicker(
            modifier = modifier,
            state = state,
            showModeToggle = false,
            title = null,
            colors = DatePickerDefaults.colors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            )
        )
    }
}
