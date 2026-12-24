package me.ilker.transaction.recurring.details.manager

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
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
import me.ilker.transaction.recurring.details.RecurringRuleDetailsIntent
import me.ilker.transaction.recurring.details.RecurringRuleDetailsSideEffect
import me.ilker.transaction.recurring.details.RecurringRuleDetailsState
import org.jetbrains.compose.resources.getString
import kotlin.time.Clock

class RecurringRuleDetailsManager(
    private val syncId: String,
    private val sdk: BalanceTrackerSDK
) : Manager<RecurringRuleDetailsState, RecurringRuleDetailsIntent, RecurringRuleDetailsSideEffect>() {
    private val managerState = MutableStateFlow<RecurringRuleDetailsState>(RecurringRuleDetailsState.InitialState)

    override val state: StateFlow<RecurringRuleDetailsState> = managerState.asStateFlow()

    override val sideEffect: Channel<RecurringRuleDetailsSideEffect> = Channel(capacity = 1)

    private var deviceId: String? = null
    private var latestRules: List<RecurringTransactionDomainModel>? = null

    init {
        scope.launch {
            val currentDeviceId = sdk.deviceId()
            deviceId = currentDeviceId
            sdk.recurringTransactions.collect { rules ->
                latestRules = rules
                val rule = rules.firstOrNull { it.syncId == syncId }
                if (rule != null) publish(rule = rule, deviceId = currentDeviceId)
            }
        }
    }

    override fun onLifecycleEvent(event: ManagerLifecycleEvent) {
        if (event != ManagerLifecycleEvent.Resumed) return
        scope.launch {
            runCatching { sdk.materializeRecurringTransactions() }
            val currentDeviceId = deviceId ?: return@launch
            val rule = latestRules?.firstOrNull { it.syncId == syncId } ?: return@launch
            publish(rule = rule, deviceId = currentDeviceId)
        }
    }

    override fun sendIntent(intent: RecurringRuleDetailsIntent) {
        when (intent) {
            is RecurringRuleDetailsIntent.SetPaused -> setPaused(intent)
            is RecurringRuleDetailsIntent.Delete -> deleteRule(intent.id)
            is RecurringRuleDetailsIntent.UndoDelete -> undoDelete(intent.id)
        }
    }

    private fun setPaused(intent: RecurringRuleDetailsIntent.SetPaused) {
        val current = managerState.value as? RecurringRuleDetailsState.Loaded ?: return
        if (
            !current.isOwned ||
            current.rule.id != intent.id ||
            isBusy(current)
        ) return

        managerState.update { state ->
            if (state is RecurringRuleDetailsState.Loaded) state.copy(isPausedChanging = true) else state
        }

        scope.launch {
            runCatching {
                sdk.setRecurringTransactionPaused(
                    id = intent.id,
                    paused = intent.paused,
                    catchUpMissed = intent.catchUpMissed
                )
            }.onSuccess {
                clearPausedChanging()
            }.onFailure {
                clearPausedChanging()
            }
        }
    }

    private fun deleteRule(id: Long) {
        val current = managerState.value as? RecurringRuleDetailsState.Loaded ?: return
        if (!current.isOwned || current.rule.id != id || isBusy(current)) return

        managerState.update { state ->
            if (state is RecurringRuleDetailsState.Loaded) state.copy(isDeleting = true) else state
        }

        scope.launch {
            runCatching {
                sdk.deleteRecurringTransaction(id = id)
            }.onSuccess { changed ->
                if (changed > 0) {
                    managerState.update { state ->
                        if (state is RecurringRuleDetailsState.Loaded) {
                            state.copy(isDeleting = false, isAwaitingUndo = true)
                        } else {
                            state
                        }
                    }
                    sideEffect.trySend(
                        RecurringRuleDetailsSideEffect.Deleted(
                            id = id,
                            text = getString(Res.string.recurring_deleted_feedback)
                        )
                    )
                } else {
                    clearDeleting()
                }
            }.onFailure {
                clearDeleting()
            }
        }
    }

    private fun undoDelete(id: Long) {
        val current = managerState.value as? RecurringRuleDetailsState.Loaded ?: return
        if (!current.isOwned || current.rule.id != id || current.isDeleting) return

        managerState.update { state ->
            if (state is RecurringRuleDetailsState.Loaded) {
                state.copy(isDeleting = true, isAwaitingUndo = false)
            } else {
                state
            }
        }

        scope.launch {
            runCatching {
                sdk.restoreRecurringTransaction(id = id)
            }.onSuccess { changed ->
                clearDeleting()
                if (changed > 0) {
                    sideEffect.trySend(
                        RecurringRuleDetailsSideEffect.Restored(
                            text = getString(Res.string.recurring_restored_feedback)
                        )
                    )
                }
            }.onFailure {
                clearDeleting()
                sideEffect.trySend(RecurringRuleDetailsSideEffect.Back)
            }
        }
    }

    private fun isBusy(state: RecurringRuleDetailsState.Loaded): Boolean =
        state.isPausedChanging || state.isDeleting || state.isAwaitingUndo

    private fun clearPausedChanging() {
        managerState.update { state ->
            if (state is RecurringRuleDetailsState.Loaded) state.copy(isPausedChanging = false) else state
        }
    }

    private fun clearDeleting() {
        managerState.update { state ->
            if (state is RecurringRuleDetailsState.Loaded) state.copy(isDeleting = false) else state
        }
    }

    private fun publish(
        rule: RecurringTransactionDomainModel,
        deviceId: String
    ) {
        val today = Clock.System.now()
            .toLocalDateTime(TimeZone.currentSystemDefault())
            .date
        val previous = managerState.value as? RecurringRuleDetailsState.Loaded
        val nextFrom = rule.lastMaterializedOn?.let { cursor ->
            maxOf(today, cursor.plus(1, DateTimeUnit.DAY))
        } ?: today
        managerState.value = RecurringRuleDetailsState.Loaded(
            rule = rule,
            isOwned = rule.originId == deviceId,
            nextOccurrence = if (rule.isPaused) null else rule.nextOccurrenceOnOrAfter(nextFrom),
            hasMissedOccurrences = rule.isPaused && rule.hasMissedOccurrencesBefore(today),
            isPausedChanging = previous?.isPausedChanging ?: false,
            isDeleting = previous?.isDeleting ?: false,
            isAwaitingUndo = previous?.isAwaitingUndo ?: false
        )
    }
}
