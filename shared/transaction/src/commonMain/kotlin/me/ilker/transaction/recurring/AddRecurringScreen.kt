package me.ilker.transaction.recurring

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.datetime.LocalDate
import me.ilker.balance_tracker.sdk.RecurringFrequency
import me.ilker.balance_tracker.sdk.TransactionCategory
import me.ilker.balance_tracker.sdk.TransactionType
import me.ilker.transaction.recurring.views.AddRecurringInitialView

@Composable
fun AddRecurringScreen(
    state: State<AddRecurringState>,
    sideEffects: Flow<AddRecurringSideEffect>,
    onAdd: (
        amount: Double,
        type: TransactionType,
        category: TransactionCategory,
        description: String?,
        frequency: RecurringFrequency,
        startDate: LocalDate,
        endDate: LocalDate?
    ) -> Unit,
    onBack: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(sideEffects) {
        sideEffects.collectLatest { effect ->
            when (effect) {
                is AddRecurringSideEffect.Feedback -> snackbarHostState.showSnackbar(message = effect.text)
                AddRecurringSideEffect.Back -> onBack()
            }
        }
    }

    when (val currentState = state.value) {
        is AddRecurringState.InitialState -> AddRecurringInitialView(
            snackbarHostState = snackbarHostState,
            isSubmitting = currentState.isSubmitting,
            customCategories = currentState.customCategories,
            onAdd = onAdd,
            onBack = onBack
        )
    }
}
