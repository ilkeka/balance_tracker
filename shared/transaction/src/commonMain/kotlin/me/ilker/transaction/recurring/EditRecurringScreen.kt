package me.ilker.transaction.recurring

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.datetime.LocalDate
import me.ilker.balance_tracker.resources.Res
import me.ilker.balance_tracker.resources.recurring_edit_title
import me.ilker.balance_tracker.sdk.RecurringFrequency
import me.ilker.balance_tracker.sdk.TransactionCategory
import me.ilker.balance_tracker.sdk.TransactionType
import me.ilker.transaction.common.TransactionTopBar
import me.ilker.transaction.recurring.views.EditRecurringInitialView
import org.jetbrains.compose.resources.stringResource

@Composable
fun EditRecurringScreen(
    state: State<EditRecurringState>,
    sideEffects: Flow<EditRecurringSideEffect>,
    onEdit: (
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
                is EditRecurringSideEffect.Feedback -> snackbarHostState.showSnackbar(message = effect.text)
                EditRecurringSideEffect.Back -> onBack()
            }
        }
    }

    when (val currentState = state.value) {
        EditRecurringState.InitialState -> Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TransactionTopBar(
                    title = stringResource(Res.string.recurring_edit_title),
                    onBack = onBack
                )
            }
        ) { paddingValues ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        }

        is EditRecurringState.LoadedState -> EditRecurringInitialView(
            rule = currentState.rule,
            snackbarHostState = snackbarHostState,
            isSubmitting = currentState.isSubmitting,
            customCategories = currentState.customCategories,
            onSave = onEdit,
            onBack = onBack
        )
    }
}
