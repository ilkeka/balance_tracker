package me.ilker.transaction.recurring.manager

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import me.ilker.balance_tracker.resources.Res
import me.ilker.balance_tracker.resources.recurring_edited_feedback
import me.ilker.balance_tracker.sdk.BalanceTrackerSDK
import me.ilker.balance_tracker.sdk.RecurringFrequency
import me.ilker.balance_tracker.sdk.TransactionCategory
import me.ilker.balance_tracker.sdk.TransactionType
import me.ilker.balance_tracker.sdk.distinctCustomCategories
import me.ilker.core.Manager
import me.ilker.transaction.recurring.EditRecurringIntent
import me.ilker.transaction.recurring.EditRecurringSideEffect
import me.ilker.transaction.recurring.EditRecurringState
import org.jetbrains.compose.resources.getString
import kotlin.time.Duration.Companion.milliseconds

class EditRecurringManager(
    private val id: Long,
    private val sdk: BalanceTrackerSDK
) : Manager<EditRecurringState, EditRecurringIntent, EditRecurringSideEffect>() {
    private val managerState = MutableStateFlow<EditRecurringState>(EditRecurringState.InitialState)

    override val state: StateFlow<EditRecurringState> = managerState.asStateFlow()

    override val sideEffect: Channel<EditRecurringSideEffect> = Channel(capacity = 1)

    init {
        scope.launch {
            val deviceId = sdk.deviceId()
            combine(
                sdk.recurringTransactions,
                sdk.transactions
            ) { rules, transactions ->
                // Only the authoring device may edit a rule; a peer shows it read-only.
                val rule = rules.firstOrNull { it.id == id && it.originId == deviceId }
                val customCategories = transactions
                    .map { transaction -> transaction.category }
                    .distinctCustomCategories()
                rule to customCategories
            }.collect { (rule, customCategories) ->
                if (rule == null) return@collect
                managerState.update { state ->
                    EditRecurringState.LoadedState(
                        rule = rule,
                        isSubmitting = (state as? EditRecurringState.LoadedState)?.isSubmitting ?: false,
                        customCategories = customCategories
                    )
                }
            }
        }
    }

    override fun sendIntent(intent: EditRecurringIntent) {
        when (intent) {
            is EditRecurringIntent.Edit -> editRecurring(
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

    private fun editRecurring(
        amount: Double,
        type: TransactionType,
        category: TransactionCategory,
        description: String?,
        frequency: RecurringFrequency,
        startDate: LocalDate,
        endDate: LocalDate?
    ) {
        val currentState = managerState.value as? EditRecurringState.LoadedState ?: return
        if (currentState.isSubmitting) return

        managerState.value = currentState.copy(isSubmitting = true)

        scope.launch {
            runCatching {
                sdk.editRecurringTransaction(
                    id = id,
                    amount = amount,
                    type = type,
                    category = category,
                    description = description,
                    frequency = frequency,
                    startDate = startDate,
                    endDate = endDate
                )
            }.onSuccess { changed ->
                if (changed > 0) {
                    sideEffect.trySend(
                        EditRecurringSideEffect.Feedback(
                            text = getString(Res.string.recurring_edited_feedback)
                        )
                    )
                    delay(500.milliseconds)
                    sideEffect.trySend(EditRecurringSideEffect.Back)
                } else {
                    clearSubmitting()
                }
            }.onFailure {
                clearSubmitting()
            }
        }
    }

    private fun clearSubmitting() {
        managerState.update { state ->
            if (state is EditRecurringState.LoadedState) {
                state.copy(isSubmitting = false)
            } else {
                state
            }
        }
    }
}
