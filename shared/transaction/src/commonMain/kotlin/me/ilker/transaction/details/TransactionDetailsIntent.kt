package me.ilker.transaction.details

import me.ilker.core.Intent

sealed interface TransactionDetailsIntent: Intent {
    data object DeleteTransaction : TransactionDetailsIntent

    /** Soft-deletes just this occurrence while keeping the recurring rule running. */
    data object SkipOccurrence : TransactionDetailsIntent

    /** Soft-deletes this occurrence together with the recurring rule that generated it. */
    data object DeleteRecurringSeries : TransactionDetailsIntent

    /** Undoes the last delete/skip while the snackbar is still visible. */
    data object UndoDelete : TransactionDetailsIntent

    data class EditTransaction(val id: Long) : TransactionDetailsIntent
}
