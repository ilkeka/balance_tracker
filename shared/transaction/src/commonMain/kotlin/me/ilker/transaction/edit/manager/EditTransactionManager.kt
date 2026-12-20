package me.ilker.transaction.edit.manager

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.ilker.balance_tracker.resources.Res
import me.ilker.balance_tracker.resources.delete_transaction_success_feedback
import me.ilker.balance_tracker.resources.edit_transaction_success_feedback
import me.ilker.balance_tracker.sdk.BalanceTrackerSDK
import me.ilker.balance_tracker.sdk.TransactionCategory
import me.ilker.balance_tracker.sdk.TransactionType
import me.ilker.balance_tracker.sdk.distinctCustomCategories
import me.ilker.core.Manager
import me.ilker.transaction.edit.EditTransactionIntent
import me.ilker.transaction.edit.EditTransactionSideEffect
import me.ilker.transaction.edit.EditTransactionState
import org.jetbrains.compose.resources.getString
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class EditTransactionManager(
    private val id: Long,
    private val sdk: BalanceTrackerSDK
): Manager<EditTransactionState, EditTransactionIntent, EditTransactionSideEffect>() {
    init {
        scope.launch {
            val transaction = sdk.getTransactionById(id = id) ?: return@launch
            sdk.transactions.collect { transactions ->
                val customCategories = transactions
                    .map { transactionItem -> transactionItem.category }
                    .distinctCustomCategories()
                managerState.update { state ->
                    if (state is EditTransactionState.TransactionLoadedState) {
                        state.copy(customCategories = customCategories)
                    } else {
                        EditTransactionState.TransactionLoadedState(
                            transaction = transaction,
                            customCategories = customCategories
                        )
                    }
                }
            }
        }
    }

    override fun sendIntent(intent: EditTransactionIntent) {
        when (intent) {
            EditTransactionIntent.DeleteTransaction -> deleteTransaction()
            is EditTransactionIntent.Edit -> editTransaction(
                amount = intent.amount,
                dateTime = intent.dateTime,
                type = intent.type,
                category = intent.category,
                description = intent.description
            )
        }
    }

    private val managerState: MutableStateFlow<EditTransactionState> = MutableStateFlow(EditTransactionState.InitialState)
    override val state: StateFlow<EditTransactionState> = managerState.asStateFlow()

    override val sideEffect: Channel<EditTransactionSideEffect> = Channel(capacity = 1)

    private fun deleteTransaction() {
        val currentState = managerState.value as? EditTransactionState.TransactionLoadedState ?: return
        if (currentState.isSubmitting) return

        managerState.value = currentState.copy(isSubmitting = true)

        scope.launch {
            runCatching {
                sdk.deleteTransaction(id = id)
            }.onSuccess {
                sideEffect.trySend(
                    EditTransactionSideEffect.TransactionDeleted(
                        text = getString(Res.string.delete_transaction_success_feedback)
                    )
                )
                delay(1.seconds)
                sideEffect.trySend(EditTransactionSideEffect.Back)
            }.onFailure {
                clearSubmitting()
            }
        }
    }

    private fun editTransaction(
        amount: Double,
        dateTime: String,
        type: TransactionType,
        category: TransactionCategory,
        description: String?
    ) {
        val currentState = managerState.value as? EditTransactionState.TransactionLoadedState ?: return
        if (currentState.isSubmitting) return

        managerState.value = currentState.copy(isSubmitting = true)

        scope.launch {
            runCatching {
                sdk.editTransaction(
                    id = id,
                    amount = amount,
                    dateTime = dateTime,
                    type = type,
                    category = category,
                    description = description
                )
            }.onSuccess {
                sideEffect.trySend(EditTransactionSideEffect.Feedback(getString(Res.string.edit_transaction_success_feedback)))
                delay(500.milliseconds)
                sideEffect.trySend(EditTransactionSideEffect.Back)
            }.onFailure {
                clearSubmitting()
            }
        }
    }

    private fun clearSubmitting() {
        managerState.update { state ->
            if (state is EditTransactionState.TransactionLoadedState) {
                state.copy(isSubmitting = false)
            } else {
                state
            }
        }
    }
}
