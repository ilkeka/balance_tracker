package me.ilker.transaction.search

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import me.ilker.balance_tracker.sdk.BalanceTrackerSDK
import me.ilker.balance_tracker.sdk.TransactionCategory
import me.ilker.balance_tracker.sdk.TransactionDomainModel
import me.ilker.balance_tracker.sdk.getValueForUI
import me.ilker.core.Manager
import kotlin.time.Clock

class SearchManager(
    sdk: BalanceTrackerSDK
) : Manager<SearchState, SearchIntent, SearchSideEffect>() {
    private val currentState = MutableStateFlow(SearchState())
    private var transactions: List<TransactionDomainModel> = emptyList()
    private var categoryLabels: Map<TransactionCategory, String> = emptyMap()
    private var loaded = false

    init {
        scope.launch {
            sdk.transactions.collect { allTransactions ->
                transactions = allTransactions
                categoryLabels = allTransactions
                    .map { transaction -> transaction.category }
                    .distinct()
                    .associateWith { category -> category.getValueForUI() }
                loaded = true
                currentState.update { state -> recalculate(state = state) }
            }
        }
    }

    override fun sendIntent(intent: SearchIntent) {
        when (intent) {
            is SearchIntent.SetQuery -> updateState { state -> state.copy(query = intent.query) }
            is SearchIntent.SetTypeFilter -> updateState { state -> state.copy(typeFilter = intent.type) }
            is SearchIntent.SetCategoryFilter -> updateState { state -> state.copy(categoryFilter = intent.category) }
            is SearchIntent.SetPeriodFilter -> updateState { state -> state.copy(periodFilter = intent.period) }
            SearchIntent.ClearFilters -> updateState { state ->
                state.copy(
                    query = "",
                    typeFilter = null,
                    categoryFilter = null,
                    periodFilter = SearchPeriod.AnyTime
                )
            }
        }
    }

    private fun updateState(transform: (SearchState) -> SearchState) {
        currentState.update { state -> recalculate(state = transform(state)) }
    }

    private fun recalculate(state: SearchState): SearchState {
        val categories = transactions
            .map { transaction -> transaction.category }
            .distinct()
            .sortedBy { category -> categoryLabels[category] ?: category.value }
        val selectedCategory = state.categoryFilter?.takeIf { category -> category in categories }
        val results = filterTransactions(
            transactions = transactions,
            criteria = SearchCriteria(
                query = state.query,
                type = state.typeFilter,
                category = selectedCategory,
                period = state.periodFilter
            ),
            today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date,
            categoryLabel = { category -> categoryLabels[category] ?: category.value }
        )

        return state.copy(
            categoryFilter = selectedCategory,
            categories = categories,
            sections = results.toSearchSections(),
            resultCount = results.size,
            isLoading = !loaded,
            hasTransactions = transactions.isNotEmpty()
        )
    }

    override val state: StateFlow<SearchState> = currentState.asStateFlow()

    override val sideEffect: Channel<SearchSideEffect> = Channel(capacity = 1)
}
