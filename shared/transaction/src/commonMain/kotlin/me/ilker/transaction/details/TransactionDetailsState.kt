package me.ilker.transaction.details

import me.ilker.balance_tracker.sdk.TransactionDomainModel
import me.ilker.core.State

sealed interface TransactionDetailsState: State {
    data object InitialState : TransactionDetailsState

    data class DetailsLoadedState(
        val transaction: TransactionDomainModel,
        /** False when the transaction was created on the paired device. */
        val isOwned: Boolean,
        /** True while a delete request is in flight; keeps the CTA from submitting twice. */
        val isDeleting: Boolean = false,
        /** True while the transaction is being loaded before navigating to the edit screen. */
        val isOpeningEdit: Boolean = false,
        /** True while the deletion snackbar is waiting for a possible undo. */
        val isAwaitingUndo: Boolean = false
    ): TransactionDetailsState
}
