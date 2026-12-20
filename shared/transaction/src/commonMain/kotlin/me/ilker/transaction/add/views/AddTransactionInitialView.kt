package me.ilker.transaction.add.views

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.format.char
import kotlinx.datetime.toLocalDateTime
import me.ilker.balance_tracker.resources.Res
import me.ilker.balance_tracker.resources.add
import me.ilker.balance_tracker.resources.amount
import me.ilker.balance_tracker.resources.amount_format
import me.ilker.balance_tracker.resources.category
import me.ilker.balance_tracker.resources.date
import me.ilker.balance_tracker.resources.description
import me.ilker.balance_tracker.resources.expense
import me.ilker.balance_tracker.resources.income
import me.ilker.balance_tracker.resources.new_transaction
import me.ilker.balance_tracker.resources.transaction_type
import me.ilker.balance_tracker.sdk.TransactionCategory
import me.ilker.balance_tracker.sdk.TransactionType
import me.ilker.balance_tracker.sdk.availableCategories
import me.ilker.balance_tracker.sdk.distinctCustomCategories
import me.ilker.balance_tracker.sdk.getValueForComposableUI
import me.ilker.balance_tracker.sdk.withFallbackFor
import me.ilker.core.extensions.round
import me.ilker.transaction.common.CardPadding
import me.ilker.transaction.common.CardShape
import me.ilker.transaction.common.CardSpacing
import me.ilker.transaction.common.CategoryChips
import me.ilker.transaction.common.CustomCategoryDialog
import me.ilker.transaction.common.FormCard
import me.ilker.transaction.common.FormLabel
import me.ilker.transaction.common.ScreenPadding
import me.ilker.transaction.common.SelectRow
import me.ilker.transaction.common.TransactionTopBar
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock
import kotlin.time.Instant

private const val CategorySectionIndex = 3

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddTransactionInitialView(
    snackbarHostState: SnackbarHostState,
    isSubmitting: Boolean,
    customCategories: List<TransactionCategory.Custom>,
    onAdd: (
        amount: Double,
        dateTime: String,
        type: TransactionType,
        category: TransactionCategory,
        description: String?
    ) -> Unit,
    onBack: () -> Unit
) {
    val amountInputState = rememberTextFieldState()
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val categoryState: MutableState<TransactionCategory> = remember { mutableStateOf(TransactionCategory.Predefined.Other) }
    val typeState: MutableState<TransactionType> = remember { mutableStateOf(TransactionType.Expense) }
    val descriptionState = rememberTextFieldState()
    var expandDate by remember { mutableStateOf(false) }
    var expandCategory by remember { mutableStateOf(false) }
    var showCustomCategoryDialog by remember { mutableStateOf(false) }
    var currentSelectedDateMillis by rememberSaveable { mutableStateOf(Clock.System.now().toEpochMilliseconds()) }
    val datePickerState = rememberDatePickerState(initialSelectedDateMillis = currentSelectedDateMillis)

    val selectableCustomCategories = (customCategories + listOfNotNull(categoryState.value as? TransactionCategory.Custom))
        .distinctCustomCategories()
    val availableCategories: List<TransactionCategory> =
        typeState.value.availableCategories() + selectableCustomCategories

    val selectedDateText = remember(currentSelectedDateMillis) {
        with(
            LocalDateTime.Format {
                day()
                char('/')
                monthNumber()
                char('/')
                year()
            }
        ) {
            format(
                Instant
                    .fromEpochMilliseconds(currentSelectedDateMillis)
                    .toLocalDateTime(TimeZone.currentSystemDefault())
            )
        }
    }

    val submitEnabledState by remember(amountInputState) {
        derivedStateOf {
            amountInputState.text.isNotBlank() && amountInputState.text.toString()
                .toDoubleOrNull() != null
        }
    }

    LaunchedEffect(currentSelectedDateMillis, datePickerState.selectedDateMillis) {
        datePickerState.selectedDateMillis?.let { selectedDateMillis ->
            if (selectedDateMillis != currentSelectedDateMillis && expandDate) {
                expandDate = false
                currentSelectedDateMillis = selectedDateMillis
            }
        }
    }

    Scaffold(
        modifier = Modifier.imePadding(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState)
        },
        topBar = {
            TransactionTopBar(
                title = stringResource(Res.string.new_transaction),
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
                        onAdd(
                            amount,
                            selectedDateText,
                            typeState.value,
                            categoryState.value,
                            descriptionState.text.toString()
                        )
                    }
                },
                enabled = submitEnabledState && !isSubmitting,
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
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null
                        )
                    }

                    Spacer(Modifier.width(8.dp))

                    Text(stringResource(Res.string.add))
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
                    FormLabel(text = stringResource(Res.string.date))

                    SelectRow(
                        icon = Icons.Rounded.DateRange,
                        value = selectedDateText,
                        expanded = expandDate,
                        onClick = { expandDate = !expandDate }
                    )

                    if (expandDate) {
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 4.dp),
                            color = MaterialTheme.colorScheme.outlineVariant
                        )

                        DatePicker(
                            modifier = Modifier.fillMaxWidth(),
                            state = datePickerState,
                            showModeToggle = false,
                            title = null,
                            colors = DatePickerDefaults.colors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                            )
                        )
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
                                    listState.animateScrollToItem(CategorySectionIndex)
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
