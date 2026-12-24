package me.ilker.home

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import kotlinx.datetime.YearMonth
import me.ilker.home.views.HomeInitialView
import me.ilker.home.views.HomeLoadedView

@ExperimentalMaterial3Api
@Composable
fun HomeScreen(
    state: State<HomeState>,
    setSelectedYearMonth: (yearMonth: YearMonth) -> Unit,
    add: () -> Unit,
    onTransactionsClicked: () -> Unit,
    onClick: (id: Long) -> Unit,
    onDueRecurringClick: () -> Unit,
    onDismissDueRecurringToday: () -> Unit,
    onSearch: () -> Unit,
    onSettings: () -> Unit
) {
    when (val currentState = state.value) {
        HomeState.InitialState -> HomeInitialView(
            onSearch = onSearch,
            onSettings = onSettings
        )
        is HomeState.Loaded -> HomeLoadedView(
            state = currentState,
            setSelectedYearMonth = setSelectedYearMonth,
            add = add,
            onTransactionsClicked = onTransactionsClicked,
            onClick = onClick,
            onDueRecurringClick = onDueRecurringClick,
            onDismissDueRecurringToday = onDismissDueRecurringToday,
            onSearch = onSearch,
            onSettings = onSettings
        )
    }
}
