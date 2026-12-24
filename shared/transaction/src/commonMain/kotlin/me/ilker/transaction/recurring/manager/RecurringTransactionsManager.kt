package me.ilker.transaction.recurring.manager

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import me.ilker.balance_tracker.resources.Res
import me.ilker.balance_tracker.resources.recurring_deleted_feedback
import me.ilker.balance_tracker.resources.recurring_restored_feedback
import me.ilker.balance_tracker.sdk.BalanceTrackerSDK
import me.ilker.balance_tracker.sdk.RecurringTransactionDomainModel
import me.ilker.balance_tracker.sdk.hasMissedOccurrencesBefore
import me.ilker.balance_tracker.sdk.nextOccurrenceOnOrAfter
import me.ilker.core.Manager
import me.ilker.core.ManagerLifecycleEvent
import me.ilker.transaction.recurring.RecurringTransactionsIntent
import me.ilker.transaction.recurring.RecurringTransactionsSideEffect
import me.ilker.transaction.recurring.RecurringTransactionsState
import org.jetbrains.compose.resources.getString
import kotlin.time.Clock

class RecurringTransactionsManager(
    private val sdk: BalanceTrackerSDK
) : Manager<RecurringTransactionsState, RecurringTransactionsIntent, RecurringTransactionsSideEffect>() {
    private val managerState = MutableStateFlow<RecurringTransactionsState>(RecurringTransactionsState.InitialState)

    override val state: StateFlow<RecurringTransactionsState> = managerState.asStateFlow()

    override val sideEffect: Channel<RecurringTransactionsSideEffect> = Channel(capacity = 1)

    private var deviceId: String? = null
    private var latestRules: List<RecurringTransactionDomainModel>? = null

    init {
        scope.launch {
            val currentDeviceId = sdk.deviceId()
            deviceId = currentDeviceId
            sdk.recurringTransactions.collect { rules ->
                latestRules = rules
                publish(rules = rules, deviceId = currentDeviceId)
            }
        }
    }

    override fun onLifecycleEvent(event: ManagerLifecycleEvent) {
        if (event != ManagerLifecycleEvent.Resumed) return
        scope.launch {
            runCatching { sdk.materializeRecurringTransactions() }
            val currentDeviceId = deviceId ?: return@launch
            val rules = latestRules ?: return@launch
            // Refresh the "next" date after midnight or after returning from the background.
            publish(rules = rules, deviceId = currentDeviceId)
        }
    }

    override fun sendIntent(intent: RecurringTransactionsIntent) {
        when (intent) {
            is RecurringTransactionsIntent.SetPaused -> scope.launch {
                runCatching {
                    sdk.setRecurringTransactionPaused(
                        id = intent.id,
                        paused = intent.paused,
                        catchUpMissed = intent.catchUpMissed
                    )
                }
            }

            is RecurringTransactionsIntent.Delete -> scope.launch {
                runCatching {
                    sdk.deleteRecurringTransaction(id = intent.id)
                }.onSuccess { changed ->
                    if (changed > 0) {
                        sideEffect.trySend(
                            RecurringTransactionsSideEffect.Deleted(
                                id = intent.id,
                                text = getString(Res.string.recurring_deleted_feedback)
                            )
                        )
                    }
                }
            }

            is RecurringTransactionsIntent.UndoDelete -> scope.launch {
                runCatching {
                    sdk.restoreRecurringTransaction(id = intent.id)
                }.onSuccess { changed ->
                    if (changed > 0) {
                        sideEffect.trySend(
                            RecurringTransactionsSideEffect.Restored(
                                text = getString(Res.string.recurring_restored_feedback)
                            )
                        )
                    }
                }
            }
        }
    }

    private fun publish(
        rules: List<RecurringTransactionDomainModel>,
        deviceId: String
    ) {
        val today = Clock.System.now()
            .toLocalDateTime(TimeZone.currentSystemDefault())
            .date
        managerState.value = RecurringTransactionsState.Loaded(
            rules = rules
                .map { rule ->
                    val nextFrom = rule.lastMaterializedOn?.let { cursor ->
                        maxOf(today, cursor.plus(1, DateTimeUnit.DAY))
                    } ?: today
                    RecurringTransactionsState.Loaded.RuleUiModel(
                        rule = rule,
                        isOwned = rule.originId == deviceId,
                        nextOccurrence = if (rule.isPaused) {
                            null
                        } else {
                            rule.nextOccurrenceOnOrAfter(nextFrom)
                        },
                        hasMissedOccurrences = rule.isPaused && rule.hasMissedOccurrencesBefore(today)
                    )
                }
                .sortedWith(
                    compareBy<RecurringTransactionsState.Loaded.RuleUiModel> { it.rule.isPaused }
                        .thenByDescending { it.rule.id }
                )
        )
    }
}
