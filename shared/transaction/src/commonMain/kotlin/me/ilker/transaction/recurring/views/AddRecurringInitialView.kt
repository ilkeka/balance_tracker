package me.ilker.transaction.recurring.views

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import me.ilker.balance_tracker.resources.Res
import me.ilker.balance_tracker.resources.add
import me.ilker.balance_tracker.resources.amount
import me.ilker.balance_tracker.resources.amount_format
import me.ilker.balance_tracker.resources.category
import me.ilker.balance_tracker.resources.description
import me.ilker.balance_tracker.resources.expense
import me.ilker.balance_tracker.resources.income
import me.ilker.balance_tracker.resources.recurring_add
import me.ilker.balance_tracker.resources.recurring_edit_future_note
import me.ilker.balance_tracker.resources.recurring_edit_title
import me.ilker.balance_tracker.resources.recurring_end_date
import me.ilker.balance_tracker.resources.recurring_end_date_invalid
import me.ilker.balance_tracker.resources.recurring_end_date_none
import me.ilker.balance_tracker.resources.recurring_frequency
import me.ilker.balance_tracker.resources.recurring_new_title
import me.ilker.balance_tracker.resources.recurring_start_date
import me.ilker.balance_tracker.resources.save
import me.ilker.balance_tracker.resources.transaction_type
import me.ilker.balance_tracker.sdk.RecurringFrequency
import me.ilker.balance_tracker.sdk.RecurringTransactionDomainModel
import me.ilker.balance_tracker.sdk.TransactionCategory
import me.ilker.balance_tracker.sdk.TransactionType
import me.ilker.balance_tracker.sdk.availableCategories
import me.ilker.balance_tracker.sdk.distinctCustomCategories
import me.ilker.balance_tracker.sdk.getValueForComposableUI
import me.ilker.balance_tracker.sdk.toDayMonthYearString
import me.ilker.balance_tracker.sdk.withFallbackFor
import me.ilker.core.extensions.round
import me.ilker.core.extensions.toHumanReadableValue
import me.ilker.transaction.common.CardPadding
import me.ilker.transaction.common.CardShape
import me.ilker.transaction.common.CardSpacing
import me.ilker.transaction.common.CategoryChips
import me.ilker.transaction.common.CustomCategoryDialog
import me.ilker.transaction.common.FormCard
import me.ilker.transaction.common.FormLabel
import me.ilker.transaction.common.ScreenPadding
import me.ilker.transaction.common.SelectRow
import me.ilker.transaction.common.TransactionDatePicker
import me.ilker.transaction.common.TransactionTopBar
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock
import kotlin.time.Instant

private const val CategorySectionIndex = 5
private const val CategorySectionIndexWithNote = 6

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddRecurringInitialView(
    snackbarHostState: SnackbarHostState,
    isSubmitting: Boolean,
    customCategories: List<TransactionCategory.Custom>,
    onAdd: (
        amount: Double,
        type: TransactionType,
        category: TransactionCategory,
        description: String?,
        frequency: RecurringFrequency,
        startDate: LocalDate,
        endDate: LocalDate?
    ) -> Unit,
    onBack: () -> Unit
) {
    RecurringTransactionFormView(
        title = stringResource(Res.string.recurring_new_title),
        submitLabel = stringResource(Res.string.add),
        submitIcon = Icons.Rounded.Add,
        snackbarHostState = snackbarHostState,
        isSubmitting = isSubmitting,
        customCategories = customCategories,
        initialRule = null,
        showFutureNote = false,
        onSubmit = onAdd,
        onBack = onBack
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EditRecurringInitialView(
    rule: RecurringTransactionDomainModel,
    snackbarHostState: SnackbarHostState,
    isSubmitting: Boolean,
    customCategories: List<TransactionCategory.Custom>,
    onSave: (
        amount: Double,
        type: TransactionType,
        category: TransactionCategory,
        description: String?,
        frequency: RecurringFrequency,
        startDate: LocalDate,
        endDate: LocalDate?
    ) -> Unit,
    onBack: () -> Unit
) {
    RecurringTransactionFormView(
        title = stringResource(Res.string.recurring_edit_title),
        submitLabel = stringResource(Res.string.save),
        submitIcon = Icons.Rounded.Done,
        snackbarHostState = snackbarHostState,
        isSubmitting = isSubmitting,
        customCategories = customCategories,
        initialRule = rule,
        showFutureNote = true,
        onSubmit = onSave,
        onBack = onBack
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecurringTransactionFormView(
    title: String,
    submitLabel: String,
    submitIcon: ImageVector,
    snackbarHostState: SnackbarHostState,
    isSubmitting: Boolean,
    customCategories: List<TransactionCategory.Custom>,
    initialRule: RecurringTransactionDomainModel?,
    showFutureNote: Boolean,
    onSubmit: (
        amount: Double,
        type: TransactionType,
        category: TransactionCategory,
        description: String?,
        frequency: RecurringFrequency,
        startDate: LocalDate,
        endDate: LocalDate?
    ) -> Unit,
    onBack: () -> Unit
) {
    val amountInputState = rememberTextFieldState(
        initialText = initialRule?.amount?.toHumanReadableValue().orEmpty()
    )
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val categoryState: MutableState<TransactionCategory> = remember(initialRule?.id) {
        mutableStateOf(initialRule?.category ?: TransactionCategory.Predefined.Other)
    }
    val typeState: MutableState<TransactionType> = remember(initialRule?.id) {
        mutableStateOf(initialRule?.type ?: TransactionType.Expense)
    }
    val frequencyState: MutableState<RecurringFrequency> = remember(initialRule?.id) {
        mutableStateOf(initialRule?.frequency ?: RecurringFrequency.Monthly)
    }
    val descriptionState = rememberTextFieldState(
        initialText = initialRule?.description.orEmpty()
    )
    var expandStartDate by remember { mutableStateOf(false) }
    var expandEndDate by remember { mutableStateOf(false) }
    var expandCategory by remember { mutableStateOf(false) }
    var showCustomCategoryDialog by remember { mutableStateOf(false) }

    val initialStartMillis = remember(initialRule?.id) {
        val today = Clock.System.now()
            .toLocalDateTime(TimeZone.currentSystemDefault())
            .date
        (initialRule?.startDate ?: today)
            .atStartOfDayIn(TimeZone.UTC)
            .toEpochMilliseconds()
    }
    val initialEndMillis = remember(initialRule?.id) {
        val initialStartDate = initialRule?.startDate
            ?: Clock.System.now()
                .toLocalDateTime(TimeZone.currentSystemDefault())
                .date
        (initialRule?.endDate ?: initialStartDate)
            .atStartOfDayIn(TimeZone.UTC)
            .toEpochMilliseconds()
    }
    var startDateMillis by rememberSaveable(initialRule?.id) { mutableLongStateOf(initialStartMillis) }
    var endDateMillis by rememberSaveable(initialRule?.id) { mutableLongStateOf(initialEndMillis) }
    var hasEndDate by rememberSaveable(initialRule?.id) {
        mutableStateOf(initialRule?.endDate != null)
    }
    val startDatePickerState = rememberDatePickerState(initialSelectedDateMillis = startDateMillis)
    val endDatePickerState = rememberDatePickerState(initialSelectedDateMillis = endDateMillis)

    // The Material date picker reports UTC midnight for the selected day, so decode it in UTC
    // rather than in the device time zone, which would shift it a day west of Greenwich.
    val startDate = startDateMillis.toPickerDate()
    val endDate = endDateMillis.toPickerDate()
    val endDateInvalid = hasEndDate && endDate < startDate

    val selectableCustomCategories = (customCategories + listOfNotNull(categoryState.value as? TransactionCategory.Custom))
        .distinctCustomCategories()
    val availableCategories: List<TransactionCategory> =
        typeState.value.availableCategories() + selectableCustomCategories

    val submitEnabledState by remember(amountInputState) {
        derivedStateOf {
            val amount = amountInputState.text.toString().toDoubleOrNull()
            amount != null && amount > 0.0
        }
    }

    LaunchedEffect(startDateMillis, startDatePickerState.selectedDateMillis) {
        startDatePickerState.selectedDateMillis?.let { selectedDateMillis ->
            if (selectedDateMillis != startDateMillis && expandStartDate) {
                expandStartDate = false
                startDateMillis = selectedDateMillis
            }
        }
    }

    LaunchedEffect(endDateMillis, endDatePickerState.selectedDateMillis) {
        endDatePickerState.selectedDateMillis?.let { selectedDateMillis ->
            if (selectedDateMillis != endDateMillis && expandEndDate) {
                expandEndDate = false
                endDateMillis = selectedDateMillis
            }
        }
    }

    val categorySectionIndex = if (showFutureNote) {
        CategorySectionIndexWithNote
    } else {
        CategorySectionIndex
    }

    Scaffold(
        modifier = Modifier.imePadding(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState)
        },
        topBar = {
            TransactionTopBar(
                title = title,
                onBack = onBack
            )
        },
        bottomBar = {
            Button(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ScreenPadding, vertical = CardPadding),
                onClick = {
                    amountInputState.text.toString().toDoubleOrNull()?.round(2)?.let { amount ->
                        onSubmit(
                            amount,
                            typeState.value,
                            categoryState.value,
                            descriptionState.text.toString(),
                            frequencyState.value,
                            startDate,
                            if (hasEndDate) endDate else null
                        )
                    }
                },
                enabled = submitEnabledState && !isSubmitting && !endDateInvalid,
                shape = RoundedCornerShape(16.dp),
                content = {
                    if (isSubmitting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = LocalContentColor.current
                        )
                    } else {
                        Icon(
                            imageVector = submitIcon,
                            contentDescription = null
                        )
                    }

                    Spacer(Modifier.width(8.dp))

                    Text(submitLabel)
                }
            )
        }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            state = listState,
            contentPadding = PaddingValues(
                start = ScreenPadding,
                end = ScreenPadding,
                top = 8.dp,
                bottom = 8.dp
            ),
            verticalArrangement = Arrangement.spacedBy(CardSpacing)
        ) {
            if (showFutureNote) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = CardShape,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    ) {
                        Text(
                            text = stringResource(Res.string.recurring_edit_future_note),
                            modifier = Modifier.padding(CardPadding),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            item {
                FormCard {
                    FormLabel(text = stringResource(Res.string.transaction_type))

                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = typeState.value == TransactionType.Expense,
                            onClick = {
                                typeState.value = TransactionType.Expense
                                categoryState.value = categoryState.value
                                    .withFallbackFor(TransactionType.Expense)
                            },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                            colors = SegmentedButtonDefaults.colors(
                                activeContainerColor = MaterialTheme.colorScheme.errorContainer,
                                activeContentColor = MaterialTheme.colorScheme.onErrorContainer,
                                activeBorderColor = MaterialTheme.colorScheme.error
                            )
                        ) {
                            Text(stringResource(Res.string.expense))
                        }

                        SegmentedButton(
                            selected = typeState.value == TransactionType.Income,
                            onClick = {
                                typeState.value = TransactionType.Income
                                categoryState.value = categoryState.value
                                    .withFallbackFor(TransactionType.Income)
                            },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                            colors = SegmentedButtonDefaults.colors(
                                activeContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                activeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                activeBorderColor = MaterialTheme.colorScheme.primary
                            )
                        ) {
                            Text(stringResource(Res.string.income))
                        }
                    }
                }
            }

            item {
                FormCard {
                    FormLabel(text = stringResource(Res.string.amount))

                    TextField(
                        modifier = Modifier.fillMaxWidth(),
                        state = amountInputState,
                        placeholder = {
                            Text(
                                modifier = Modifier.fillMaxWidth(),
                                text = stringResource(Res.string.amount),
                                textAlign = TextAlign.Center,
                                fontWeight = FontWeight.Bold,
                                fontSize = TextUnit(value = 32f, type = TextUnitType.Sp)
                            )
                        },
                        textStyle = MaterialTheme.typography.headlineMedium.copy(
                            textAlign = TextAlign.Center,
                            fontWeight = FontWeight.Bold
                        ),
                        lineLimits = TextFieldLineLimits.SingleLine,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Decimal
                        ),
                        supportingText = {
                            Text(
                                modifier = Modifier.fillMaxWidth(),
                                text = stringResource(Res.string.amount_format),
                                textAlign = TextAlign.Center
                            )
                        }
                    )
                }
            }

            item {
                FormCard {
                    FormLabel(text = stringResource(Res.string.recurring_frequency))

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        RecurringFrequency.entries.forEach { frequency ->
                            FilterChip(
                                selected = frequencyState.value == frequency,
                                onClick = { frequencyState.value = frequency },
                                label = { Text(frequency.label()) }
                            )
                        }
                    }
                }
            }

            item {
                FormCard {
                    FormLabel(text = stringResource(Res.string.recurring_start_date))

                    SelectRow(
                        icon = Icons.Rounded.DateRange,
                        value = startDate.toDayMonthYearString(),
                        expanded = expandStartDate,
                        onClick = {
                            expandStartDate = !expandStartDate
                            if (expandStartDate) expandEndDate = false
                        }
                    )

                    if (expandStartDate) {
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 4.dp),
                            color = MaterialTheme.colorScheme.outlineVariant
                        )

                        TransactionDatePicker(
                            modifier = Modifier.fillMaxWidth(),
                            state = startDatePickerState
                        )
                    }
                }
            }

            item {
                FormCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(
                                role = Role.Switch,
                                onClick = {
                                    val nextHasEndDate = !hasEndDate
                                    hasEndDate = nextHasEndDate
                                    if (nextHasEndDate && endDate < startDate) {
                                        endDateMillis = startDateMillis
                                    }
                                    if (!nextHasEndDate) expandEndDate = false
                                }
                            ),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            FormLabel(text = stringResource(Res.string.recurring_end_date))

                            Text(
                                text = if (hasEndDate) {
                                    endDate.toDayMonthYearString()
                                } else {
                                    stringResource(Res.string.recurring_end_date_none)
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Switch(
                            checked = hasEndDate,
                            onCheckedChange = { checked ->
                                hasEndDate = checked
                                if (checked && endDate < startDate) {
                                    endDateMillis = startDateMillis
                                }
                                if (!checked) expandEndDate = false
                            }
                        )
                    }

                    if (hasEndDate) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                expandEndDate = !expandEndDate
                                if (expandEndDate) expandStartDate = false
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DateRange,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )

                                Spacer(Modifier.width(12.dp))

                                Text(
                                    text = endDate.toDayMonthYearString(),
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        if (expandEndDate) {
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 4.dp),
                                color = MaterialTheme.colorScheme.outlineVariant
                            )

                            TransactionDatePicker(
                                modifier = Modifier.fillMaxWidth(),
                                state = endDatePickerState
                            )
                        }

                        if (endDateInvalid) {
                            Text(
                                text = stringResource(Res.string.recurring_end_date_invalid),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }

            item {
                FormCard {
                    FormLabel(text = stringResource(Res.string.category))

                    SelectRow(
                        icon = Icons.AutoMirrored.Rounded.List,
                        value = categoryState.value.getValueForComposableUI(),
                        expanded = expandCategory,
                        onClick = {
                            expandCategory = !expandCategory
                            if (expandCategory) {
                                coroutineScope.launch {
                                    listState.animateScrollToItem(categorySectionIndex)
                                }
                            }
                        }
                    )

                    if (expandCategory) {
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 4.dp),
                            color = MaterialTheme.colorScheme.outlineVariant
                        )

                        CategoryChips(
                            categories = availableCategories,
                            selectedCategory = categoryState.value,
                            onCategorySelected = { category ->
                                categoryState.value = category
                                expandCategory = false
                            },
                            onCustomCategoryClick = { showCustomCategoryDialog = true }
                        )
                    }
                }
            }

            item {
                FormCard {
                    FormLabel(text = stringResource(Res.string.description))

                    TextField(
                        modifier = Modifier.fillMaxWidth(),
                        state = descriptionState,
                        placeholder = {
                            Text(
                                modifier = Modifier.fillMaxWidth(),
                                text = stringResource(Res.string.description)
                            )
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Text
                        )
                    )
                }
            }
        }
    }

    if (showCustomCategoryDialog) {
        CustomCategoryDialog(
            existingCategories = TransactionCategory.Predefined.entries + selectableCustomCategories,
            onConfirm = { customCategory ->
                categoryState.value = customCategory
                showCustomCategoryDialog = false
                expandCategory = false
            },
            onDismiss = { showCustomCategoryDialog = false }
        )
    }
}

private fun Long.toPickerDate(): LocalDate = Instant
    .fromEpochMilliseconds(this)
    .toLocalDateTime(TimeZone.UTC)
    .date
