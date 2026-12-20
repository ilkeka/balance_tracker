package me.ilker.transaction.add.manager

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.ilker.balance_tracker.resources.Res
import me.ilker.balance_tracker.resources.add_transaction_success_feedback
import me.ilker.balance_tracker.sdk.BalanceTrackerSDK
import me.ilker.balance_tracker.sdk.TransactionCategory
import me.ilker.balance_tracker.sdk.TransactionType
import me.ilker.balance_tracker.sdk.distinctCustomCategories
import me.ilker.core.Manager
import me.ilker.transaction.add.AddTransactionIntent
import me.ilker.transaction.add.AddTransactionSideEffect
import me.ilker.transaction.add.AddTransactionState
import org.jetbrains.compose.resources.getString
import kotlin.time.Duration.Companion.milliseconds

class AddTransactionManager(
    private val sdk: BalanceTrackerSDK
) : Manager<AddTransactionState, AddTransactionIntent, AddTransactionSideEffect>() {
    override fun sendIntent(intent: AddTransactionIntent) {
        when (intent) {
            is AddTransactionIntent.Add -> addTransaction(
                amount = intent.amount,
                dateTime = intent.dateTime,
                type = intent.type,
                category = intent.category,
                description = intent.description
            )
        }
    }

    private val managerState = MutableStateFlow(AddTransactionState.InitialState())
    override val state: StateFlow<AddTransactionState> = managerState.asStateFlow()

    override val sideEffect: Channel<AddTransactionSideEffect> = Channel(capacity = 1)

    init {
        scope.launch {
            sdk.transactions.collect { transactions ->
                val customCategories = transactions
                    .map { transaction -> transaction.category }
                    .distinctCustomCategories()
                managerState.update { state -> state.copy(customCategories = customCategories) }
            }
        }
    }

    private fun addTransaction(
        amount: Double,
        dateTime: String,
        type: TransactionType,
        category: TransactionCategory,
        description: String?
    ) {
        val currentState = managerState.value
        if (currentState.isSubmitting) return

        managerState.value = currentState.copy(isSubmitting = true)

        scope.launch {
            runCatching {
                sdk.addTransaction(
                    amount = amount,
                    dateTime = dateTime,
                    type = type,
                    category = category,
                    description = description
                )
            }.onSuccess {
                sideEffect.trySend(AddTransactionSideEffect.Feedback(getString(Res.string.add_transaction_success_feedback)))
                delay(500.milliseconds)
                sideEffect.trySend(AddTransactionSideEffect.Back)
            }.onFailure {
                managerState.value = managerState.value.copy(isSubmitting = false)
            }
        }
    }
}