package me.ilker.transaction.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.datetime.LocalDate
import kotlinx.datetime.format
import kotlinx.datetime.format.MonthNames
import kotlinx.datetime.format.char
import me.ilker.balance_tracker.common.RecurringBadge
import me.ilker.balance_tracker.resources.Res
import me.ilker.balance_tracker.resources.expense
import me.ilker.balance_tracker.resources.income
import me.ilker.balance_tracker.resources.month_names
import me.ilker.balance_tracker.resources.search_clear
import me.ilker.balance_tracker.resources.search_clear_filters
import me.ilker.balance_tracker.resources.search_filter_all
import me.ilker.balance_tracker.resources.search_filter_category_all
import me.ilker.balance_tracker.resources.search_filter_period_any
import me.ilker.balance_tracker.resources.search_filter_period_last_month
import me.ilker.balance_tracker.resources.search_filter_period_this_month
import me.ilker.balance_tracker.resources.search_filter_period_this_year
import me.ilker.balance_tracker.resources.search_hint
import me.ilker.balance_tracker.resources.search_no_results
import me.ilker.balance_tracker.resources.search_no_results_hint
import me.ilker.balance_tracker.resources.search_no_transactions
import me.ilker.balance_tracker.resources.search_no_transactions_hint
import me.ilker.balance_tracker.resources.search_results
import me.ilker.balance_tracker.resources.search_title
import me.ilker.balance_tracker.sdk.TransactionCategory
import me.ilker.balance_tracker.sdk.TransactionDomainModel
import me.ilker.balance_tracker.sdk.TransactionType
import me.ilker.balance_tracker.sdk.getIcon
import me.ilker.balance_tracker.sdk.getValueForComposableUI
import me.ilker.core.extensions.toHumanReadableValue
import me.ilker.transaction.common.CardPadding
import me.ilker.transaction.common.CardShape
import me.ilker.transaction.common.ScreenPadding
import me.ilker.transaction.common.TransactionTopBar
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource

@Composable
fun SearchScreen(
    state: State<SearchState>,
    onQueryChange: (String) -> Unit,
    onTypeFilterChange: (TransactionType?) -> Unit,
    onCategoryFilterChange: (TransactionCategory?) -> Unit,
    onPeriodFilterChange: (SearchPeriod) -> Unit,
    onClearFilters: () -> Unit,
    onClick: (Long) -> Unit,
    onBack: () -> Unit
) {
    val currentState = state.value
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TransactionTopBar(
                title = stringResource(Res.string.search_title),
                onBack = onBack
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .imePadding()
        ) {
            OutlinedTextField(
                value = currentState.query,
                onValueChange = onQueryChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ScreenPadding)
                    .padding(top = 4.dp)
                    .focusRequester(focusRequester),
                placeholder = {
                    Text(stringResource(Res.string.search_hint))
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null
                    )
                },
                trailingIcon = {
                    if (currentState.query.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(
                                imageVector = Icons.Rounded.Clear,
                                contentDescription = stringResource(Res.string.search_clear)
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(20.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = { keyboardController?.hide() }
                )
            )

            SearchFilters(
                state = currentState,
                onTypeFilterChange = onTypeFilterChange,
                onCategoryFilterChange = onCategoryFilterChange,
                onPeriodFilterChange = onPeriodFilterChange,
                onClearFilters = onClearFilters
            )

            if (!currentState.isLoading) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = ScreenPadding)
                        .padding(top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = pluralStringResource(
                            Res.plurals.search_results,
                            currentState.resultCount,
                            currentState.resultCount
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }

            when {
                currentState.isLoading -> {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                    )
                }

                !currentState.hasTransactions -> {
                    SearchEmptyState(
                        title = stringResource(Res.string.search_no_transactions),
                        hint = stringResource(Res.string.search_no_transactions_hint),
                        modifier = Modifier.weight(1f)
                    )
                }

                currentState.resultCount == 0 -> {
                    SearchEmptyState(
                        title = stringResource(Res.string.search_no_results),
                        hint = stringResource(Res.string.search_no_results_hint),
                        modifier = Modifier.weight(1f),
                        action = if (currentState.hasActiveFilters) {
                            onClearFilters
                        } else {
                            null
                        },
                        actionLabel = stringResource(Res.string.search_clear_filters)
                    )
                }

                else -> {
                    SearchResults(
                        sections = currentState.sections,
                        onClick = onClick,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchFilters(
    state: SearchState,
    onTypeFilterChange: (TransactionType?) -> Unit,
    onCategoryFilterChange: (TransactionCategory?) -> Unit,
    onPeriodFilterChange: (SearchPeriod) -> Unit,
    onClearFilters: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ScreenPadding)
            .padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            FilterChip(
                selected = state.typeFilter == null,
                onClick = { onTypeFilterChange(null) },
                label = { Text(stringResource(Res.string.search_filter_all)) }
            )

            FilterChip(
                selected = state.typeFilter == TransactionType.Expense,
                onClick = { onTypeFilterChange(TransactionType.Expense) },
                label = { Text(stringResource(Res.string.expense)) }
            )

            FilterChip(
                selected = state.typeFilter == TransactionType.Income,
                onClick = { onTypeFilterChange(TransactionType.Income) },
                label = { Text(stringResource(Res.string.income)) }
            )
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            CategoryFilterChip(
                selected = state.categoryFilter,
                categories = state.categories,
                onSelect = onCategoryFilterChange
            )

            PeriodFilterChip(
                selected = state.periodFilter,
                onSelect = onPeriodFilterChange
            )

            if (state.hasActiveFilters) {
                TextButton(onClick = onClearFilters) {
                    Text(stringResource(Res.string.search_clear_filters))
                }
            }
        }
    }
}

@Composable
private fun CategoryFilterChip(
    selected: TransactionCategory?,
    categories: List<TransactionCategory>,
    onSelect: (TransactionCategory?) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    Box {
        FilterChip(
            selected = selected != null,
            onClick = { expanded = true },
            label = {
                Text(
                    text = selected?.getValueForComposableUI()
                        ?: stringResource(Res.string.search_filter_category_all)
                )
            },
            trailingIcon = {
                Icon(
                    imageVector = Icons.Rounded.ArrowDropDown,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
        )

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.search_filter_category_all)) },
                onClick = {
                    expanded = false
                    onSelect(null)
                }
            )

            categories.forEach { category ->
                DropdownMenuItem(
                    text = { Text(category.getValueForComposableUI()) },
                    leadingIcon = {
                        Icon(
                            imageVector = category.getIcon(),
                            contentDescription = null
                        )
                    },
                    onClick = {
                        expanded = false
                        onSelect(category)
                    }
                )
            }
        }
    }
}

@Composable
private fun PeriodFilterChip(
    selected: SearchPeriod,
    onSelect: (SearchPeriod) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    Box {
        FilterChip(
            selected = selected != SearchPeriod.AnyTime,
            onClick = { expanded = true },
            label = { Text(selected.label()) },
            trailingIcon = {
                Icon(
                    imageVector = Icons.Rounded.ArrowDropDown,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
        )

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            SearchPeriod.entries.forEach { period ->
                DropdownMenuItem(
                    text = { Text(period.label()) },
                    onClick = {
                        expanded = false
                        onSelect(period)
                    }
                )
            }
        }
    }
}

@Composable
private fun SearchResults(
    sections: List<SearchSection>,
    onClick: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(
            start = ScreenPadding,
            end = ScreenPadding,
            top = 8.dp,
            bottom = 24.dp
        ),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        sections.forEach { section ->
            item(key = "date-${section.date}") {
                SearchDateHeader(date = section.date)
            }

            items(
                items = section.transactions,
                key = { transaction -> transaction.id }
            ) { transaction ->
                SearchTransactionRow(
                    transaction = transaction,
                    onClick = onClick
                )
            }
        }
    }
}

@Composable
private fun SearchDateHeader(date: LocalDate) {
    val monthNames = stringArrayResource(Res.array.month_names)

    Text(
        text = date.format(
            LocalDate.Format {
                day()
                char(' ')
                monthName(MonthNames(monthNames))
                char(' ')
                year()
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, top = 4.dp),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun SearchTransactionRow(
    transaction: TransactionDomainModel,
    onClick: (Long) -> Unit
) {
    val isExpense = transaction.type == TransactionType.Expense
    val category = transaction.category.getValueForComposableUI()
    val description = transaction.description?.takeUnless { it.isBlank() }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick(transaction.id) },
        shape = CardShape,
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

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = description ?: category,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = if (description != null) {
                        category
                    } else {
                        stringResource(
                            if (isExpense) Res.string.expense else Res.string.income
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (transaction.isRecurring) {
                    Spacer(Modifier.height(4.dp))
                    RecurringBadge()
                }
            }

            Spacer(Modifier.width(12.dp))

            Text(
                text = (if (isExpense) "-" else "+") +
                    transaction.amount.toHumanReadableValue(),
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
private fun SearchEmptyState(
    title: String,
    hint: String,
    modifier: Modifier = Modifier,
    action: (() -> Unit)? = null,
    actionLabel: String? = null
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(ScreenPadding),
        contentAlignment = Alignment.TopCenter
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = CardShape,
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = CardPadding, vertical = 48.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    modifier = Modifier.size(64.dp),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.SearchOff,
                            contentDescription = null,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }

                Spacer(Modifier.height(4.dp))

                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = hint,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                if (action != null && actionLabel != null) {
                    Spacer(Modifier.height(4.dp))

                    TextButton(onClick = action) {
                        Text(actionLabel)
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchPeriod.label(): String = when (this) {
    SearchPeriod.AnyTime -> stringResource(Res.string.search_filter_period_any)
    SearchPeriod.ThisMonth -> stringResource(Res.string.search_filter_period_this_month)
    SearchPeriod.LastMonth -> stringResource(Res.string.search_filter_period_last_month)
    SearchPeriod.ThisYear -> stringResource(Res.string.search_filter_period_this_year)
}
