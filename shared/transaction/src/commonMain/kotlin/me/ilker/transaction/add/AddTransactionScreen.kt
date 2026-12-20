package me.ilker.transaction.add

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import me.ilker.balance_tracker.sdk.TransactionCategory
import me.ilker.transaction.add.views.AddTransactionInitialView
import me.ilker.balance_tracker.sdk.TransactionType

@Composable
fun AddTransactionScreen(
    state: State<AddTransactionState>,
    sideEffects: Flow<AddTransactionSideEffect>,
    onAdd: (
        amount: Double,
        dateTime: String,
        type: TransactionType,
        category: TransactionCategory,
        description: String?
    ) -> Unit,
    onBack: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(sideEffects) {
        sideEffects.collectLatest { effect ->
            when (effect) {
                is AddTransactionSideEffect.Feedback -> snackbarHostState.showSnackbar(message = effect.text)
                AddTransactionSideEffect.Back -> onBack()
            }
        }
    }

    when (val currentState = state.value) {
        is AddTransactionState.InitialState -> AddTransactionInitialView(
            snackbarHostState = snackbarHostState,
            isSubmitting = currentState.isSubmitting,
            customCategories = currentState.customCategories,
            onAdd = { amount, dateTime, type, category, description -> onAdd(amount, dateTime, type, category, description) },
            onBack = onBack
        )
    }
}
