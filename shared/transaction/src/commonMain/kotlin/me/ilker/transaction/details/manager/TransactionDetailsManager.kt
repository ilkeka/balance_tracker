package me.ilker.transaction.details.manager

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.ilker.balance_tracker.resources.Res
import me.ilker.balance_tracker.resources.delete_transaction_success_feedback
import me.ilker.balance_tracker.resources.recurring_occurrence_skipped_feedback
import me.ilker.balance_tracker.resources.recurring_series_deleted_feedback
import me.ilker.balance_tracker.sdk.BalanceTrackerSDK
import me.ilker.core.Manager
import me.ilker.transaction.details.TransactionDetailsIntent
import me.ilker.transaction.details.TransactionDetailsSideEffect
import me.ilker.transaction.details.TransactionDetailsState
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString

class TransactionDetailsManager(
    private val id: Long,
    private val sdk: BalanceTrackerSDK
): Manager<TransactionDetailsState, TransactionDetailsIntent, TransactionDetailsSideEffect>() {
    private enum class PendingUndo {
        Single,
        SkipOccurrence,
        RecurringSeries
    }

    private var pendingUndo: PendingUndo? = null

    init {
        scope.launch {
            val localDeviceId = sdk.deviceId()
            sdk
                .transactions
                .map { sdkTransactions -> sdkTransactions.firstOrNull { it.id == id } }
                .distinctUntilChanged()
                .collect { transaction ->
                    transaction
                        ?.let { transactionDomainModel ->
                            managerState.update { previousState ->
                                val previousLoadedState = previousState as? TransactionDetailsState.DetailsLoadedState
                                TransactionDetailsState.DetailsLoadedState(
                                    transaction = transactionDomainModel,
                                    isOwned = transactionDomainModel.originId == localDeviceId,
                                    isDeleting = previousLoadedState?.isDeleting ?: false,
                                    isOpeningEdit = previousLoadedState?.isOpeningEdit ?: false,
                                    isAwaitingUndo = previousLoadedState?.isAwaitingUndo ?: false
                                )
                            }
                        }
                }
        }
    }

    override fun sendIntent(intent: TransactionDetailsIntent) {
        when (intent) {
            TransactionDetailsIntent.DeleteTransaction -> deleteTransaction()
            TransactionDetailsIntent.SkipOccurrence -> skipOccurrence()
            TransactionDetailsIntent.DeleteRecurringSeries -> deleteRecurringSeries()
            TransactionDetailsIntent.UndoDelete -> undoDelete()
            is TransactionDetailsIntent.EditTransaction -> editTransaction(intent.id)
        }
    }

    private val managerState: MutableStateFlow<TransactionDetailsState> = MutableStateFlow(TransactionDetailsState.InitialState)
    override val state: StateFlow<TransactionDetailsState> = managerState.asStateFlow()

    override val sideEffect: Channel<TransactionDetailsSideEffect> = Channel(capacity = 1)

    private fun deleteTransaction() {
        val currentState = managerState.value as? TransactionDetailsState.DetailsLoadedState ?: return
        if (currentState.transaction.isRecurring) return
        deleteSingle(
            feedback = Res.string.delete_transaction_success_feedback,
            pending = PendingUndo.Single
        )
    }

    private fun skipOccurrence() {
        val currentState = managerState.value as? TransactionDetailsState.DetailsLoadedState ?: return
        if (!currentState.transaction.isRecurring) return
        deleteSingle(
            feedback = Res.string.recurring_occurrence_skipped_feedback,
            pending = PendingUndo.SkipOccurrence
        )
    }

    private fun deleteSingle(
        feedback: StringResource,
        pending: PendingUndo
    ) {
        val currentState = managerState.value as? TransactionDetailsState.DetailsLoadedState ?: return
        if (!currentState.isOwned || isBusy(currentState)) return

        managerState.value = currentState.copy(isDeleting = true)

        scope.launch {
            runCatching {
                sdk.deleteTransaction(id = id)
            }.onSuccess { changed ->
                if (changed > 0) {
                    onDeleted(feedback = feedback, pending = pending)
                } else {
                    clearDeleting()
                }
            }.onFailure {
                clearDeleting()
            }
        }
    }

    private fun deleteRecurringSeries() {
        val currentState = managerState.value as? TransactionDetailsState.DetailsLoadedState ?: return
        if (
            !currentState.transaction.isRecurring ||
            !currentState.isOwned ||
            isBusy(currentState)
        ) return

        managerState.value = currentState.copy(isDeleting = true)

        scope.launch {
            runCatching {
                sdk.deleteRecurringTransactionAndFuture(transactionId = id)
            }.onSuccess { changed ->
                if (changed > 0) {
                    onDeleted(
                        feedback = Res.string.recurring_series_deleted_feedback,
                        pending = PendingUndo.RecurringSeries
                    )
                } else {
                    clearDeleting()
                }
            }.onFailure {
                clearDeleting()
            }
        }
    }

    private suspend fun onDeleted(
        feedback: StringResource,
        pending: PendingUndo
    ) {
        pendingUndo = pending
        managerState.update { state ->
            if (state is TransactionDetailsState.DetailsLoadedState) {
                state.copy(isDeleting = false, isAwaitingUndo = true)
            } else {
                state
            }
        }
        sideEffect.trySend(
            TransactionDetailsSideEffect.TransactionDeleted(
                text = getString(feedback)
            )
        )
    }

    private fun undoDelete() {
        val currentState = managerState.value as? TransactionDetailsState.DetailsLoadedState ?: return
        if (!currentState.isOwned || currentState.isDeleting) return
        val pending = pendingUndo ?: return

        managerState.value = currentState.copy(isDeleting = true, isAwaitingUndo = false)

        scope.launch {
            runCatching {
                when (pending) {
                    PendingUndo.Single,
                    PendingUndo.SkipOccurrence -> sdk.restoreTransaction(id = id)

                    PendingUndo.RecurringSeries ->
                        sdk.restoreRecurringTransactionAndFuture(transactionId = id)
                }
            }.onSuccess {
                pendingUndo = null
                clearDeleting()
            }.onFailure {
                pendingUndo = null
                clearDeleting()
                sideEffect.trySend(TransactionDetailsSideEffect.Back)
            }
        }
    }

    private fun editTransaction(id: Long) {
        val currentState = managerState.value as? TransactionDetailsState.DetailsLoadedState ?: return
        if (!currentState.isOwned || isBusy(currentState) || currentState.isOpeningEdit) return

        managerState.value = currentState.copy(isOpeningEdit = true)

        scope.launch {
            val transaction = runCatching {
                sdk.getTransactionById(id = id)
            }.getOrNull()

            managerState.update { state ->
                if (state is TransactionDetailsState.DetailsLoadedState) {
                    state.copy(isOpeningEdit = false)
                } else {
                    state
                }
            }

            if (transaction != null) {
                sideEffect.trySend(TransactionDetailsSideEffect.Edit(id = id))
            } else {
                sideEffect.trySend(
                    TransactionDetailsSideEffect.ShowError(
                        code = TransactionDetailsSideEffect.ShowError.ErrorCode.NOT_FOUND
                    )
                )
            }
        }
    }

    private fun isBusy(state: TransactionDetailsState.DetailsLoadedState): Boolean =
        state.isDeleting || state.isAwaitingUndo

    private fun clearDeleting() {
        managerState.update { state ->
            if (state is TransactionDetailsState.DetailsLoadedState) {
                state.copy(isDeleting = false, isAwaitingUndo = false)
            } else {
                state
            }
        }
    }
}
