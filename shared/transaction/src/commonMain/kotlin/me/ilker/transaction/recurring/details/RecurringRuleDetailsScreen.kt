package me.ilker.transaction.recurring.details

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
import me.ilker.transaction.recurring.details.views.RecurringRuleDetailsInitialView
import me.ilker.transaction.recurring.details.views.RecurringRuleDetailsLoadedView
import org.jetbrains.compose.resources.getString

@Composable
fun RecurringRuleDetailsScreen(
    state: State<RecurringRuleDetailsState>,
    sideEffects: Flow<RecurringRuleDetailsSideEffect>,
    onSetPaused: (id: Long, paused: Boolean, catchUpMissed: Boolean) -> Unit,
    onEdit: (id: Long) -> Unit,
    onDelete: (id: Long) -> Unit,
    onUndoDelete: (id: Long) -> Unit,
    onBack: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(sideEffects) {
        sideEffects.collectLatest { effect ->
            when (effect) {
                is RecurringRuleDetailsSideEffect.Deleted -> {
                    val result = snackbarHostState.showSnackbar(
                        message = effect.text,
                        actionLabel = getString(Res.string.undo),
                        duration = SnackbarDuration.Short
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        onUndoDelete(effect.id)
                    } else {
                        onBack()
                    }
                }

                is RecurringRuleDetailsSideEffect.Restored -> {
                    snackbarHostState.showSnackbar(message = effect.text)
                }

                RecurringRuleDetailsSideEffect.Back -> onBack()
            }
        }
    }

    when (val currentState = state.value) {
        RecurringRuleDetailsState.InitialState -> RecurringRuleDetailsInitialView(onBack = onBack)
        is RecurringRuleDetailsState.Loaded -> RecurringRuleDetailsLoadedView(
            state = currentState,
            snackbarHostState = snackbarHostState,
            onSetPaused = onSetPaused,
            onEdit = onEdit,
            onDelete = onDelete,
            onBack = onBack
        )
    }
}
