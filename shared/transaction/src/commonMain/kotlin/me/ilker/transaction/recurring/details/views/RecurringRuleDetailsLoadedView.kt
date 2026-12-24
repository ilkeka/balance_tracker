package me.ilker.transaction.recurring.details.views

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EventRepeat
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import me.ilker.balance_tracker.resources.Res
import me.ilker.balance_tracker.resources.cancel
import me.ilker.balance_tracker.resources.delete
import me.ilker.balance_tracker.resources.edit
import me.ilker.balance_tracker.resources.expense
import me.ilker.balance_tracker.resources.income
import me.ilker.balance_tracker.resources.recurring_catch_up
import me.ilker.balance_tracker.resources.recurring_catch_up_hint
import me.ilker.balance_tracker.resources.recurring_delete_confirm_message
import me.ilker.balance_tracker.resources.recurring_delete_confirm_title
import me.ilker.balance_tracker.resources.recurring_end_date
import me.ilker.balance_tracker.resources.recurring_end_date_none
import me.ilker.balance_tracker.resources.recurring_frequency
import me.ilker.balance_tracker.resources.recurring_next
import me.ilker.balance_tracker.resources.recurring_no_upcoming
import me.ilker.balance_tracker.resources.recurring_pause
import me.ilker.balance_tracker.resources.recurring_paused
import me.ilker.balance_tracker.resources.recurring_read_only_note
import me.ilker.balance_tracker.resources.recurring_resume
import me.ilker.balance_tracker.resources.recurring_rule_details_title
import me.ilker.balance_tracker.resources.recurring_start_date
import me.ilker.balance_tracker.sdk.TransactionType
import me.ilker.balance_tracker.sdk.getValueForComposableUI
import me.ilker.balance_tracker.sdk.getIcon
import me.ilker.balance_tracker.sdk.toDayMonthYearString
import me.ilker.core.extensions.toHumanReadableValue
import me.ilker.transaction.common.CardPadding
import me.ilker.transaction.common.CardShape
import me.ilker.transaction.common.CardSpacing
import me.ilker.transaction.common.ScreenPadding
import me.ilker.transaction.common.TransactionTopBar
import me.ilker.transaction.recurring.details.RecurringRuleDetailsState
import me.ilker.transaction.recurring.views.label
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun RecurringRuleDetailsLoadedView(
    state: RecurringRuleDetailsState.Loaded,
    snackbarHostState: SnackbarHostState,
    onSetPaused: (id: Long, paused: Boolean, catchUpMissed: Boolean) -> Unit,
    onEdit: (id: Long) -> Unit,
    onDelete: (id: Long) -> Unit,
    onBack: () -> Unit
) {
    val rule = state.rule
    val busy = state.isPausedChanging || state.isDeleting || state.isAwaitingUndo
    var showDeleteConfirm by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TransactionTopBar(
                title = stringResource(Res.string.recurring_rule_details_title),
                onBack = onBack
            )
        }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            contentPadding = PaddingValues(
                start = ScreenPadding,
                end = ScreenPadding,
                top = 8.dp,
                bottom = 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(CardSpacing)
        ) {
            item {
                RuleSummaryCard(state = state)
            }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = CardShape,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    )
                ) {
                    Column(modifier = Modifier.padding(CardPadding)) {
                        DetailRow(
                            icon = Icons.Rounded.EventRepeat,
                            label = stringResource(Res.string.recurring_frequency),
                            value = rule.frequency.label()
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 12.dp),
                            color = MaterialTheme.colorScheme.outlineVariant
                        )
                        DetailRow(
                            icon = Icons.Rounded.DateRange,
                            label = stringResource(Res.string.recurring_start_date),
                            value = rule.startDate.toDayMonthYearString()
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 12.dp),
                            color = MaterialTheme.colorScheme.outlineVariant
                        )
                        DetailRow(
                            icon = Icons.Rounded.DateRange,
                            label = stringResource(Res.string.recurring_end_date),
                            value = rule.endDate?.toDayMonthYearString()
                                ?: stringResource(Res.string.recurring_end_date_none)
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 12.dp),
                            color = MaterialTheme.colorScheme.outlineVariant
                        )
                        Text(
                            text = when {
                                rule.isPaused -> stringResource(Res.string.recurring_paused)
                                state.nextOccurrence != null -> stringResource(
                                    Res.string.recurring_next,
                                    state.nextOccurrence.toDayMonthYearString()
                                )
                                else -> stringResource(Res.string.recurring_no_upcoming)
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (rule.isPaused) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.primary
                            }
                        )
                    }
                }
            }

            if (!state.isOwned) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = CardShape,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    ) {
                        Text(
                            text = stringResource(Res.string.recurring_read_only_note),
                            modifier = Modifier.padding(CardPadding),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            } else {
                if (rule.isPaused && state.hasMissedOccurrences) {
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = CardShape,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        ) {
                            Text(
                                text = stringResource(Res.string.recurring_catch_up_hint),
                                modifier = Modifier.padding(CardPadding),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }

                item {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { onEdit(rule.id) },
                            enabled = !busy,
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.primary
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(text = stringResource(Res.string.edit))
                        }

                        OutlinedButton(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { onSetPaused(rule.id, !rule.isPaused, false) },
                            enabled = !busy
                        ) {
                            if (state.isPausedChanging) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = LocalContentColor.current
                                )
                            } else {
                                Icon(
                                    imageVector = if (rule.isPaused) {
                                        Icons.Rounded.PlayArrow
                                    } else {
                                        Icons.Rounded.Pause
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(
                                    if (rule.isPaused) {
                                        Res.string.recurring_resume
                                    } else {
                                        Res.string.recurring_pause
                                    }
                                )
                            )
                        }

                        if (rule.isPaused && state.hasMissedOccurrences) {
                            OutlinedButton(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { onSetPaused(rule.id, false, true) },
                                enabled = !busy
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(text = stringResource(Res.string.recurring_catch_up))
                            }
                        }

                        Button(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { showDeleteConfirm = true },
                            enabled = !busy,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            )
                        ) {
                            if (state.isDeleting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = LocalContentColor.current
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Delete,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(text = stringResource(Res.string.delete))
                        }
                    }
                }
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(text = stringResource(Res.string.recurring_delete_confirm_title)) },
            text = { Text(text = stringResource(Res.string.recurring_delete_confirm_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete(rule.id)
                    }
                ) {
                    Text(
                        text = stringResource(Res.string.delete),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(text = stringResource(Res.string.cancel))
                }
            }
        )
    }
}

@Composable
private fun RuleSummaryCard(
    state: RecurringRuleDetailsState.Loaded
) {
    val rule = state.rule
    val isExpense = rule.type == TransactionType.Expense
    val amountColor: Color = if (isExpense) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.primary
    }
    val accentContainer = if (isExpense) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.primaryContainer
    }
    val accentContent = if (isExpense) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onPrimaryContainer
    }
    val signedAmount = (if (isExpense) "-" else "+") + rule.amount.toHumanReadableValue()

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = CardShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(CardPadding),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    modifier = Modifier.size(44.dp),
                    shape = CircleShape,
                    color = accentContainer,
                    contentColor = accentContent
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = rule.category.getIcon(),
                            contentDescription = null,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    val description = rule.description?.takeUnless { it.isBlank() }
                    Text(
                        text = description ?: rule.category.getValueForComposableUI(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (description != null) {
                        Text(
                            text = rule.category.getValueForComposableUI(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    text = signedAmount,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = amountColor
                )
            }

            Surface(
                shape = RoundedCornerShape(50),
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
                Text(
                    text = if (isExpense) {
                        stringResource(Res.string.expense)
                    } else {
                        stringResource(Res.string.income)
                    },
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun DetailRow(
    icon: ImageVector,
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(12.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
