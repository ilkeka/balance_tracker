package me.ilker.home

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.YearMonth
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.yearMonth
import me.ilker.balance_tracker.preferences.AppPreferences
import me.ilker.balance_tracker.sdk.BalanceTrackerSDK
import me.ilker.balance_tracker.sdk.RecurringTransactionDomainModel
import me.ilker.balance_tracker.sdk.TransactionDomainModel
import me.ilker.balance_tracker.sdk.TransactionType
import me.ilker.balance_tracker.sdk.getLocalDate
import me.ilker.balance_tracker.sdk.recurringDueToday
import me.ilker.core.Manager
import me.ilker.core.ManagerLifecycleEvent
import me.ilker.core.extensions.round
import kotlin.time.Clock

class HomeManager(
    private val sdk: BalanceTrackerSDK,
    private val appPreferences: AppPreferences
) : Manager<HomeState, HomeIntent, HomeSideEffect>() {
    private val today = MutableStateFlow(currentLocalDate())

    override fun onLifecycleEvent(event: ManagerLifecycleEvent) {
        if (event != ManagerLifecycleEvent.Resumed) return
        // Also covers a session left open across midnight: due occurrences are materialized whenever
        // the user comes back to Home, not only when the app process starts.
        today.value = currentLocalDate()
        scope.launch {
            runCatching { sdk.materializeRecurringTransactions() }
        }
    }

    override fun sendIntent(intent: HomeIntent) {
        when (intent) {
            is HomeIntent.SetSelectedYearMonth -> handleSetSelectedYearMonth(intent.yearMonth)
            HomeIntent.DismissDueRecurringToday -> handleDismissDueRecurringToday()
        }
    }

    private fun handleDismissDueRecurringToday() {
        val dismissedDate = today.value
        appPreferences.setRecurringDueTodayDismissedOn(dismissedDate)
        currentState.update {
            when (it) {
                HomeState.InitialState -> it
                is HomeState.Loaded -> it.copy(dueRecurringToday = emptyList())
            }
        }
    }

    private fun handleSetSelectedYearMonth(yearMonth: YearMonth) {
        currentState.update {
            when (it) {
                HomeState.InitialState -> it
                is HomeState.Loaded -> it.copy(
                    selectedDate = LocalDate(
                        year = yearMonth.year,
                        month = yearMonth.month,
                        day = 1
                    )
                )
            }
        }
    }

    private val currentState: MutableStateFlow<HomeState> = MutableStateFlow(HomeState.InitialState)

    init {
        scope.launch {
            combine(
                sdk.transactions,
                sdk.recurringTransactions,
                today
            ) { transactions, rules, currentDate ->
                HomeContent(
                    transactions = transactions,
                    rules = rules,
                    today = currentDate
                )
            }.collect(::publish)
        }
    }

    private fun publish(content: HomeContent) {
        val normalizedTransactions = content.transactions.map { transaction ->
            transaction.copy(amount = transaction.amount.round(2))
        }

        val transactionsByYearMonth = normalizedTransactions
            .groupBy { transaction -> transaction.getLocalDate().yearMonth }
            .asIterable()
            .sortedBy { it.key }
            .associate { it.key to it.value.sortedBy { transaction -> transaction.dateTime } }

        val balances = transactionsByYearMonth.map { transactionByYearMonth ->
            val (expense, income) = with(transactionByYearMonth.value.partition { it.type == TransactionType.Expense }) {
                this.first.sumOf { transaction ->
                    transaction.amount
                }.round(2) to
                        this.second.sumOf { transaction ->
                            transaction.amount
                        }.round(2)
            }
            val balance = (income - expense).round(2)
            val transactionsGropedByDateTime = transactionByYearMonth
                .value
                .sortedWith(
                    compareByDescending<TransactionDomainModel> { transaction ->
                        transaction.getLocalDate()
                    }.thenByDescending { transaction -> transaction.id }
                )
                .groupBy { transaction -> transaction.getLocalDate() }

            HomeState.Loaded.BalanceUiModel(
                yearMonth = transactionByYearMonth.key,
                balance = balance,
                expense = expense,
                income = income,
                transactions = transactionsGropedByDateTime
            )
        }
        val dueRecurringToday = if (
            appPreferences.recurringDueTodayDismissedOn() == content.today
        ) {
            emptyList()
        } else {
            recurringDueToday(
                rules = content.rules,
                transactions = normalizedTransactions,
                today = content.today
            )
        }

        currentState.update {
            when (it) {
                HomeState.InitialState -> HomeState.Loaded(
                    selectedDate = it.selectedDate,
                    balances = balances,
                    dueRecurringToday = dueRecurringToday
                )

                is HomeState.Loaded -> it.copy(
                    balances = balances,
                    dueRecurringToday = dueRecurringToday
                )
            }
        }
    }

    override val state: StateFlow<HomeState> = currentState.asStateFlow()

    override val sideEffect: Channel<HomeSideEffect> = Channel(capacity = 1)

    private fun currentLocalDate(): LocalDate =
        Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date

    private data class HomeContent(
        val transactions: List<TransactionDomainModel>,
        val rules: List<RecurringTransactionDomainModel>,
        val today: LocalDate
    )
}
