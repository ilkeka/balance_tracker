package me.ilker.transaction.transactions

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import me.ilker.transaction.transactions.views.TransactionsInitialView
import me.ilker.transaction.transactions.views.TransactionsLoadedView

@ExperimentalMaterial3Api
@Composable
fun TransactionsScreen(
    state: State<TransactionState>,
    onClick: (id: Long) -> Unit,
    onSearch: () -> Unit,
    onBack: () -> Unit,
    onSetBudget: (Double) -> Unit,
    onClearBudget: () -> Unit
) {
    when (val currentState = state.value) {
        TransactionState.InitialState -> TransactionsInitialView(
            onSearch = onSearch,
            onBack = onBack
        )
        is TransactionState.Loaded -> TransactionsLoadedView(
            state = currentState,
            onClick = onClick,
            onSearch = onSearch,
            onBack = onBack,
            onSetBudget = onSetBudget,
            onClearBudget = onClearBudget
        )
    }
}
