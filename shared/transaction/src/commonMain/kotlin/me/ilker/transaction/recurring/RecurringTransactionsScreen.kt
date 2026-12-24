package me.ilker.transaction.recurring

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import me.ilker.balance_tracker.resources.Res
import me.ilker.balance_tracker.resources.undo
import me.ilker.transaction.recurring.views.RecurringTransactionsInitialView
import me.ilker.transaction.recurring.views.RecurringTransactionsLoadedView
import org.jetbrains.compose.resources.getString

@ExperimentalMaterial3Api
@Composable
fun RecurringTransactionsScreen(
    state: State<RecurringTransactionsState>,
    sideEffects: Flow<RecurringTransactionsSideEffect>,
    onAdd: () -> Unit,
    onOpenRule: (syncId: String) -> Unit,
    onEdit: (id: Long) -> Unit,
    onSetPaused: (id: Long, paused: Boolean, catchUpMissed: Boolean) -> Unit,
    onDelete: (id: Long) -> Unit,
    onUndoDelete: (id: Long) -> Unit,
    onBack: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(sideEffects) {
        sideEffects.collectLatest { effect ->
            when (effect) {
                is RecurringTransactionsSideEffect.Deleted -> {
                    val result = snackbarHostState.showSnackbar(
                        message = effect.text,
                        actionLabel = getString(Res.string.undo),
                        duration = SnackbarDuration.Short
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        onUndoDelete(effect.id)
                    }
                }

                is RecurringTransactionsSideEffect.Restored -> {
                    snackbarHostState.showSnackbar(message = effect.text)
                }
            }
        }
    }

    when (val currentState = state.value) {
        RecurringTransactionsState.InitialState -> RecurringTransactionsInitialView(onBack = onBack)
        is RecurringTransactionsState.Loaded -> RecurringTransactionsLoadedView(
            state = currentState,
            snackbarHostState = snackbarHostState,
            onAdd = onAdd,
            onOpenRule = onOpenRule,
            onEdit = onEdit,
            onSetPaused = onSetPaused,
            onDelete = onDelete,
            onBack = onBack
        )
    }
}
