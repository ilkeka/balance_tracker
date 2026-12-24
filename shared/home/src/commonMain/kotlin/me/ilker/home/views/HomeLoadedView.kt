package me.ilker.home.views

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EventRepeat
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.format
import kotlinx.datetime.format.MonthNames
import kotlinx.datetime.format.char
import me.ilker.balance_tracker.common.RecurringBadge
import me.ilker.balance_tracker.resources.Res
import me.ilker.balance_tracker.resources.add
import me.ilker.balance_tracker.resources.balance
import me.ilker.balance_tracker.resources.expense_total
import me.ilker.balance_tracker.resources.income_total
import me.ilker.balance_tracker.resources.month_names
import me.ilker.balance_tracker.resources.month_names_short
import me.ilker.balance_tracker.resources.next_month
import me.ilker.balance_tracker.resources.next_year
import me.ilker.balance_tracker.resources.previous_month
import me.ilker.balance_tracker.resources.previous_year
import me.ilker.balance_tracker.resources.recurring_due_today
import me.ilker.balance_tracker.resources.recurring_due_today_dismiss
import me.ilker.balance_tracker.resources.recurring_due_today_hint
import me.ilker.balance_tracker.resources.recurring_title
import me.ilker.balance_tracker.resources.see_all
import me.ilker.balance_tracker.resources.select_month
import me.ilker.balance_tracker.resources.transactions
import me.ilker.balance_tracker.sdk.TransactionCategory
import me.ilker.balance_tracker.sdk.TransactionDomainModel
import me.ilker.balance_tracker.sdk.TransactionType
import me.ilker.balance_tracker.sdk.getIcon
import me.ilker.balance_tracker.sdk.getValueForComposableUI
import me.ilker.core.extensions.toHumanReadableValue
import me.ilker.home.HomeState
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeLoadedView(
    state: HomeState.Loaded,
    setSelectedYearMonth: (yearMonth: YearMonth) -> Unit,
    add: () -> Unit,
    onTransactionsClicked: () -> Unit,
    onClick: (id: Long) -> Unit,
    onDueRecurringClick: () -> Unit,
    onDismissDueRecurringToday: () -> Unit,
    onSearch: () -> Unit,
    onSettings: () -> Unit = {}
) {
    val balancePagerState = rememberPagerState(
        initialPage = state.balances.lastIndex.takeUnless { it < 0 } ?: 0,
        pageCount = { state.balances.size }
    )
    val scope = rememberCoroutineScope()

    LaunchedEffect(balancePagerState) {
        snapshotFlow { balancePagerState.currentPage }.collect { page ->
            state.balances.getOrNull(page)?.yearMonth?.let {
                setSelectedYearMonth(it)
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            HomeTopBar(
                onSearch = onSearch,
                onSettings = onSettings
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = add,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = stringResource(Res.string.add)
                )
            }
        }
    ) { paddingValues ->
        val balances = state.balances

        balances.takeUnless { it.isEmpty() }?.let {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentPadding = PaddingValues(
                    top = 8.dp,
                    bottom = 96.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (state.dueRecurringToday.isNotEmpty()) {
                    item(key = "due_recurring_today") {
                        RecurringDueTodayBanner(
                            count = state.dueRecurringToday.size,
                            onClick = onDueRecurringClick,
                            onDismiss = onDismissDueRecurringToday,
                            modifier = Modifier.padding(horizontal = HomeScreenPadding)
                        )
                    }
                }

                item {
                    val currentBalance = balances.getOrNull(balancePagerState.currentPage)
                        ?: balances.last()
                    val availableYearMonths = remember(balances) {
                        balances.asReversed().map { balance -> balance.yearMonth }
                    }

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        MonthNavigator(
                            yearMonth = currentBalance.yearMonth,
                            availableYearMonths = availableYearMonths,
                            canGoPrevious = balancePagerState.currentPage > 0,
                            canGoNext = balancePagerState.currentPage < balances.lastIndex,
                            onPrevious = {
                                scope.launch {
                                    balancePagerState.animateScrollToPage(
                                        balancePagerState.currentPage - 1
                                    )
                                }
                            },
                            onNext = {
                                scope.launch {
                                    balancePagerState.animateScrollToPage(
                                        balancePagerState.currentPage + 1
                                    )
                                }
                            },
                            onYearMonthSelected = { selectedYearMonth ->
                                val page = balances.indexOfFirst { balance ->
                                    balance.yearMonth == selectedYearMonth
                                }

                                if (page >= 0) {
                                    // Jump instead of animating so the month list below does
                                    // not flash through every month in between.
                                    scope.launch {
                                        balancePagerState.scrollToPage(page)
                                    }
                                }
                            },
                            modifier = Modifier
                                .padding(horizontal = HomeScreenPadding)
                                .widthIn(max = MonthNavigatorMaxWidth)
                                .fillMaxWidth()
                        )

                        HorizontalPager(
                            modifier = Modifier.fillMaxWidth(),
                            state = balancePagerState,
                            key = { page -> balances.getOrNull(page)?.yearMonth ?: page },
                            verticalAlignment = Alignment.Top,
                            pageSize = PageSize.Fill,
                            // Insetting the pages leaves a sliver of the neighbouring
                            // month card visible, so swiping stays discoverable.
                            contentPadding = PaddingValues(horizontal = HomeScreenPadding),
                            pageSpacing = CardPageSpacing
                        ) { page ->
                            balances.getOrNull(page)?.let { balance ->
                                BalanceCard(
                                    balance = balance,
                                    onClick = onTransactionsClicked
                                )
                            }
                        }
                    }
                }

                item {
                    SectionHeader(
                        onClick = onTransactionsClicked,
                        modifier = Modifier.padding(horizontal = HomeScreenPadding)
                    )
                }

                balances.getOrNull(balancePagerState.currentPage)?.transactions?.forEach { (date, transactions) ->
                    item(key = date) {
                        DateHeader(
                            date = date,
                            modifier = Modifier.padding(horizontal = HomeScreenPadding)
                        )
                    }

                    items(
                        items = transactions,
                        key = { it.id }
                    ) { transaction ->
                        Transaction(
                            transaction = transaction,
                            onClick = onClick,
                            modifier = Modifier.padding(horizontal = HomeScreenPadding)
                        )
                    }
                }
            }
        }
            ?: NoTransactionsContent(
                modifier = Modifier
                    .padding(paddingValues)
                    .fillMaxWidth()
                    .padding(horizontal = HomeScreenPadding)
                    .padding(vertical = 8.dp),
                onClick = add
            )
    }
}

@Composable
private fun RecurringDueTodayBanner(
    count: Int,
    onClick: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(
                onClickLabel = stringResource(Res.string.recurring_title),
                role = Role.Button,
                onClick = onClick
            ),
        shape = HomeCardShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                modifier = Modifier.size(44.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondary,
                contentColor = MaterialTheme.colorScheme.onSecondary
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.EventRepeat,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Spacer(Modifier.width(14.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = pluralStringResource(
                        Res.plurals.recurring_due_today,
                        count,
                        count
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )

                Text(
                    text = stringResource(Res.string.recurring_due_today_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.75f)
                )
            }

            Spacer(Modifier.width(4.dp))

            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(Res.string.recurring_due_today_dismiss),
                    tint = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
        }
    }
}

@Composable
private fun MonthNavigator(
    yearMonth: YearMonth,
    availableYearMonths: List<YearMonth>,
    canGoPrevious: Boolean,
    canGoNext: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onYearMonthSelected: (YearMonth) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    var pickerYear by remember(yearMonth) { mutableStateOf(yearMonth.year) }

    val availableMonths = remember(availableYearMonths) { availableYearMonths.toSet() }
    val availableYears = remember(availableYearMonths) {
        availableYearMonths.map { available -> available.year }.distinct().sorted()
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onPrevious,
            enabled = canGoPrevious
        ) {
            Icon(
                imageVector = Icons.Rounded.ChevronLeft,
                contentDescription = stringResource(Res.string.previous_month)
            )
        }

        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.Center
        ) {
            Box {
                Row(
                    modifier = Modifier
                        .heightIn(min = MonthSelectorMinHeight)
                        .clip(CircleShape)
                        .clickable(
                            onClickLabel = stringResource(Res.string.select_month),
                            role = Role.Button,
                            onClick = {
                                pickerYear = yearMonth.year
                                expanded = true
                            }
                        )
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = yearMonth.toMonthName(),
                        modifier = Modifier.widthIn(min = HomeMonthLabelMinWidth),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Icon(
                        imageVector = Icons.Rounded.ArrowDropDown,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }

                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false }
                ) {
                    MonthPickerPanel(
                        selectedYearMonth = yearMonth,
                        pickerYear = pickerYear,
                        availableMonths = availableMonths,
                        availableYears = availableYears,
                        onPickerYearChanged = { year -> pickerYear = year },
                        onYearMonthSelected = { selectedYearMonth ->
                            expanded = false
                            onYearMonthSelected(selectedYearMonth)
                        }
                    )
                }
            }
        }

        IconButton(
            onClick = onNext,
            enabled = canGoNext
        ) {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = stringResource(Res.string.next_month)
            )
        }
    }
}

/**
 * Year stepper plus a single year of month chips. Unlike a flat list of every month with data, this
 * stays a fixed size no matter how many years the user has been tracking, and it shows months
 * without transactions as disabled instead of hiding them.
 */
@Composable
private fun MonthPickerPanel(
    selectedYearMonth: YearMonth,
    pickerYear: Int,
    availableMonths: Set<YearMonth>,
    availableYears: List<Int>,
    onPickerYearChanged: (Int) -> Unit,
    onYearMonthSelected: (YearMonth) -> Unit
) {
    val shortMonthNames = stringArrayResource(Res.array.month_names_short)
    val yearIndex = availableYears.indexOf(pickerYear)

    Column(
        modifier = Modifier
            .width(MonthPickerWidth)
            .padding(horizontal = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { availableYears.getOrNull(yearIndex - 1)?.let(onPickerYearChanged) },
                enabled = yearIndex > 0
            ) {
                Icon(
                    imageVector = Icons.Rounded.ChevronLeft,
                    contentDescription = stringResource(Res.string.previous_year)
                )
            }

            Text(
                text = pickerYear.toString(),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurface
            )

            IconButton(
                onClick = { availableYears.getOrNull(yearIndex + 1)?.let(onPickerYearChanged) },
                enabled = yearIndex in 0 until availableYears.lastIndex
            ) {
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = stringResource(Res.string.next_year)
                )
            }
        }

        repeat(MonthPickerRowCount) { rowIndex ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                repeat(MonthPickerColumnCount) { columnIndex ->
                    val monthNumber = rowIndex * MonthPickerColumnCount + columnIndex + 1
                    val month = YearMonth(year = pickerYear, month = monthNumber)
                    val isAvailable = month in availableMonths
                    val isSelected = month == selectedYearMonth

                    FilterChip(
                        selected = isSelected,
                        enabled = isAvailable,
                        onClick = { onYearMonthSelected(month) },
                        label = {
                            Text(
                                text = shortMonthNames[monthNumber - 1],
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = TextAlign.Center,
                                maxLines = 1
                            )
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun BalanceCard(
    balance: HomeState.Loaded.BalanceUiModel,
    onClick: () -> Unit
) {
    val containerColor = when {
        balance.expense > balance.income -> MaterialTheme.colorScheme.errorContainer
        balance.income > balance.expense -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val contentColor = when {
        balance.expense > balance.income -> MaterialTheme.colorScheme.onErrorContainer
        balance.income > balance.expense -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = HomeCardShape,
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = contentColor
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(HomeCardPadding)
        ) {
            Text(
                text = balance.balance.toHumanReadableValue(),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = contentColor
            )

            Text(
                text = stringResource(Res.string.balance),
                style = MaterialTheme.typography.bodySmall,
                color = contentColor.copy(alpha = 0.7f)
            )

            Spacer(Modifier.height(HomeCardPadding))

            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                SummaryItem(
                    label = stringResource(Res.string.income_total),
                    value = balance.income,
                    indicatorColor = MaterialTheme.colorScheme.primary,
                    contentColor = contentColor
                )

                SummaryItem(
                    label = stringResource(Res.string.expense_total),
                    value = balance.expense,
                    indicatorColor = MaterialTheme.colorScheme.error,
                    contentColor = contentColor
                )
            }
        }
    }
}

@Composable
private fun SummaryItem(
    label: String,
    value: Double,
    indicatorColor: Color,
    contentColor: Color
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(indicatorColor)
            )

            Spacer(Modifier.width(6.dp))

            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = contentColor.copy(alpha = 0.7f)
            )
        }

        Text(
            text = value.toHumanReadableValue(),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = contentColor
        )
    }
}

@Composable
private fun SectionHeader(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = stringResource(Res.string.transactions),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )

        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        ) {
            Text(
                text = stringResource(Res.string.see_all),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}

@Composable
private fun DateHeader(
    date: LocalDate,
    modifier: Modifier = Modifier
) {
    Text(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 4.dp, top = 4.dp),
        text = date.format(
            format = LocalDate.Format {
                day()
                char('/')
                monthNumber()
                char('/')
                year()
            }
        ),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun Transaction(
    transaction: TransactionDomainModel,
    onClick: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val isExpense = transaction.type == TransactionType.Expense
    val amount = transaction.amount.toHumanReadableValue()

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onClick(transaction.id) },
        shape = HomeCardShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                modifier = Modifier.size(44.dp),
                shape = CircleShape,
                color = if (isExpense) {
                    MaterialTheme.colorScheme.errorContainer
                } else {
                    MaterialTheme.colorScheme.primaryContainer
                },
                contentColor = if (isExpense) {
                    MaterialTheme.colorScheme.onErrorContainer
                } else {
                    MaterialTheme.colorScheme.onPrimaryContainer
                }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = transaction.category.getIcon(),
                        contentDescription = null,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Spacer(Modifier.width(16.dp))

            val category = transaction.category.getValueForComposableUI()
            val description = transaction.description?.takeUnless { it.isBlank() }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = description ?: category,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (description != null) {
                    Text(
                        text = category,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (transaction.isRecurring) {
                    Spacer(Modifier.height(4.dp))
                    RecurringBadge()
                }
            }

            Spacer(Modifier.width(12.dp))

            Text(
                text = if (isExpense) "-$amount" else "+$amount",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (isExpense) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.primary
                }
            )
        }
    }
}

@Composable
private fun YearMonth.toMonthName(): String {
    val monthNames = stringArrayResource(Res.array.month_names)

    return format(
        YearMonth.Format {
            monthName(names = MonthNames(monthNames))
            char(' ')
            year()
        }
    )
}
