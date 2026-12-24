package me.ilker.balance_tracker.sync

/**
 * Decides whether an incoming record replaces a local one.
 *
 * Ordering is by [SyncedTransaction.version], a Lamport counter rather than a wall-clock timestamp.
 * Wall clocks on two phones drift, and NTP corrections move them backwards, so a timestamp-ordered
 * merge lets a device with a fast clock win every conflict permanently and can reorder genuinely
 * ordered edits. A Lamport counter is monotonic per device and combined with the merge below it
 * gives a total order, so both devices converge to the same result regardless of sync order.
 *
 * Ties are broken by `originId`, which is stable for a record: the device that created a
 * transaction, or the device that last wrote a shared budget. Either way both devices evaluate the
 * identical comparison, so the outcome does not depend on who syncs first.
 */
internal object SyncedTransactionComparator {
    fun supersedes(candidate: SyncedTransaction, current: SyncedTransaction): Boolean =
        supersedes(
            candidateVersion = candidate.version,
            candidateOriginId = candidate.originId,
            currentVersion = current.version,
            currentOriginId = current.originId
        )

    fun supersedes(candidate: SyncedBudget, current: SyncedBudget): Boolean =
        supersedes(
            candidateVersion = candidate.version,
            candidateOriginId = candidate.originId,
            currentVersion = current.version,
            currentOriginId = current.originId
        )

    fun supersedes(candidate: SyncedRecurringTransaction, current: SyncedRecurringTransaction): Boolean =
        supersedes(
            candidateVersion = candidate.version,
            candidateOriginId = candidate.originId,
            currentVersion = current.version,
            currentOriginId = current.originId
        )

    private fun supersedes(
        candidateVersion: Long,
        candidateOriginId: String,
        currentVersion: Long,
        currentOriginId: String
    ): Boolean =
        candidateVersion > currentVersion ||
            (candidateVersion == currentVersion && candidateOriginId > currentOriginId)
}