package me.ilker.transaction.recurring.manager

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import me.ilker.balance_tracker.resources.Res
import me.ilker.balance_tracker.resources.recurring_added_feedback
import me.ilker.balance_tracker.sdk.BalanceTrackerSDK
import me.ilker.balance_tracker.sdk.RecurringFrequency
import me.ilker.balance_tracker.sdk.TransactionCategory
import me.ilker.balance_tracker.sdk.TransactionType
import me.ilker.balance_tracker.sdk.distinctCustomCategories
import me.ilker.core.Manager
import me.ilker.transaction.recurring.AddRecurringIntent
import me.ilker.transaction.recurring.AddRecurringSideEffect
import me.ilker.transaction.recurring.AddRecurringState
import org.jetbrains.compose.resources.getString
import kotlin.time.Duration.Companion.milliseconds

class AddRecurringManager(
    private val sdk: BalanceTrackerSDK
) : Manager<AddRecurringState, AddRecurringIntent, AddRecurringSideEffect>() {
    private val managerState = MutableStateFlow<AddRecurringState.InitialState>(AddRecurringState.InitialState())

    override val state: StateFlow<AddRecurringState> = managerState.asStateFlow()

    override val sideEffect: Channel<AddRecurringSideEffect> = Channel(capacity = 1)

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

    override fun sendIntent(intent: AddRecurringIntent) {
        when (intent) {
            is AddRecurringIntent.Add -> addRecurring(
                amount = intent.amount,
                type = intent.type,
                category = intent.category,
                description = intent.description,
                frequency = intent.frequency,
                startDate = intent.startDate,
                endDate = intent.endDate
            )
        }
    }

    private fun addRecurring(
        amount: Double,
        type: TransactionType,
        category: TransactionCategory,
        description: String?,
        frequency: RecurringFrequency,
        startDate: LocalDate,
        endDate: LocalDate?
    ) {
        val currentState = managerState.value
        if (currentState.isSubmitting) return

        managerState.value = currentState.copy(isSubmitting = true)

        scope.launch {
            runCatching {
                sdk.addRecurringTransaction(
                    amount = amount,
                    type = type,
                    category = category,
                    description = description,
                    frequency = frequency,
                    startDate = startDate,
                    endDate = endDate
                )
            }.onSuccess {
                sideEffect.trySend(
                    AddRecurringSideEffect.Feedback(getString(Res.string.recurring_added_feedback))
                )
                delay(500.milliseconds)
                sideEffect.trySend(AddRecurringSideEffect.Back)
            }.onFailure {
                managerState.value = managerState.value.copy(isSubmitting = false)
            }
        }
    }
}
