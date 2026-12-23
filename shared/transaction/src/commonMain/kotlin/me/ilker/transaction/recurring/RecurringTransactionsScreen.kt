package me.ilker.transaction.recurring

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import me.ilker.transaction.recurring.views.RecurringTransactionsInitialView
import me.ilker.transaction.recurring.views.RecurringTransactionsLoadedView

@ExperimentalMaterial3Api
@Composable
fun RecurringTransactionsScreen(
    state: State<RecurringTransactionsState>,
    onAdd: () -> Unit,
    onSetPaused: (id: Long, paused: Boolean) -> Unit,
    onDelete: (id: Long) -> Unit,
    onBack: () -> Unit
) {
    when (val currentState = state.value) {
        RecurringTransactionsState.InitialState -> RecurringTransactionsInitialView(onBack = onBack)
        is RecurringTransactionsState.Loaded -> RecurringTransactionsLoadedView(
            state = currentState,
            onAdd = onAdd,
            onSetPaused = onSetPaused,
            onDelete = onDelete,
            onBack = onBack
        )
    }
}
