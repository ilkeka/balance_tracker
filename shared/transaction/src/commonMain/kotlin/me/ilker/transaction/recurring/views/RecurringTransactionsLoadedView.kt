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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EventRepeat
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import me.ilker.balance_tracker.resources.Res
import me.ilker.balance_tracker.resources.cancel
import me.ilker.balance_tracker.resources.delete
import me.ilker.balance_tracker.resources.edit
import me.ilker.balance_tracker.resources.recurring_add
import me.ilker.balance_tracker.resources.recurring_catch_up
import me.ilker.balance_tracker.resources.recurring_delete_confirm_message
import me.ilker.balance_tracker.resources.recurring_delete_confirm_title
import me.ilker.balance_tracker.resources.recurring_empty_description
import me.ilker.balance_tracker.resources.recurring_empty_title
import me.ilker.balance_tracker.resources.recurring_next
import me.ilker.balance_tracker.resources.recurring_no_upcoming
import me.ilker.balance_tracker.resources.recurring_pause
import me.ilker.balance_tracker.resources.recurring_paused
import me.ilker.balance_tracker.resources.recurring_read_only_note
import me.ilker.balance_tracker.resources.recurring_resume
import me.ilker.balance_tracker.resources.recurring_title
import me.ilker.balance_tracker.sdk.TransactionType
import me.ilker.balance_tracker.sdk.getIcon
import me.ilker.balance_tracker.sdk.getValueForComposableUI
import me.ilker.balance_tracker.sdk.toDayMonthYearString
import me.ilker.core.extensions.toHumanReadableValue
import me.ilker.transaction.common.CardPadding
import me.ilker.transaction.common.CardShape
import me.ilker.transaction.common.CardSpacing
import me.ilker.transaction.common.ScreenPadding
import me.ilker.transaction.common.TransactionTopBar
import me.ilker.transaction.recurring.RecurringTransactionsState
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RecurringTransactionsLoadedView(
    state: RecurringTransactionsState.Loaded,
    snackbarHostState: SnackbarHostState,
    onAdd: () -> Unit,
    onOpenRule: (syncId: String) -> Unit,
    onEdit: (id: Long) -> Unit,
    onSetPaused: (id: Long, paused: Boolean, catchUpMissed: Boolean) -> Unit,
    onDelete: (id: Long) -> Unit,
    onBack: () -> Unit
) {
    var pendingDelete by remember { mutableStateOf<RecurringTransactionsState.Loaded.RuleUiModel?>(null) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TransactionTopBar(
                title = stringResource(Res.string.recurring_title),
                onBack = onBack
            )
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onAdd,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = stringResource(Res.string.recurring_add)
                )
            }
        }
    ) { paddingValues ->
        if (state.rules.isEmpty()) {
            EmptyRecurringContent(
                modifier = Modifier
                    .padding(paddingValues)
                    .fillMaxWidth()
                    .padding(horizontal = ScreenPadding)
                    .padding(top = 8.dp)
            )
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            contentPadding = PaddingValues(
                start = ScreenPadding,
                end = ScreenPadding,
                top = 8.dp,
                bottom = 96.dp
            ),
            verticalArrangement = Arrangement.spacedBy(CardSpacing)
        ) {
            items(
                items = state.rules,
                key = { item -> item.rule.id }
            ) { item ->
                RecurringRuleCard(
                    item = item,
                    onOpenRule = onOpenRule,
                    onEdit = onEdit,
                    onSetPaused = onSetPaused,
                    onDeleteRequested = { pendingDelete = item }
                )
            }
        }
    }

    pendingDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = {
                Text(text = stringResource(Res.string.recurring_delete_confirm_title))
            },
            text = {
                Text(text = stringResource(Res.string.recurring_delete_confirm_message))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDelete = null
                        onDelete(item.rule.id)
                    }
                ) {
                    Text(
                        text = stringResource(Res.string.delete),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(text = stringResource(Res.string.cancel))
                }
            }
        )
    }
}

@Composable
private fun RecurringRuleCard(
    item: RecurringTransactionsState.Loaded.RuleUiModel,
    onOpenRule: (syncId: String) -> Unit,
    onEdit: (id: Long) -> Unit,
    onSetPaused: (id: Long, paused: Boolean, catchUpMissed: Boolean) -> Unit,
    onDeleteRequested: () -> Unit
) {
    val rule = item.rule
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
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpenRule(rule.syncId) },
        shape = CardShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(CardPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = accentContainer,
                    contentColor = accentContent
                ) {
                    Icon(
                        imageVector = rule.category.getIcon(),
                        contentDescription = null,
                        modifier = Modifier
                            .padding(10.dp)
                            .size(22.dp)
                    )
                }

                Spacer(Modifier.width(12.dp))

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    val description = rule.description?.takeIf { it.isNotBlank() }
                    Text(
                        text = description ?: rule.category.getValueForComposableUI(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2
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

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = rule.frequency.label(),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(Modifier.width(8.dp))

                Text(
                    text = scheduleSummary(item),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (!item.isOwned) {
                Text(
                    text = stringResource(Res.string.recurring_read_only_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    TextButton(onClick = { onEdit(rule.id) }) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(text = stringResource(Res.string.edit))
                    }

                    TextButton(
                        onClick = { onSetPaused(rule.id, !rule.isPaused, false) }
                    ) {
                        Icon(
                            imageVector = if (rule.isPaused) {
                                Icons.Rounded.PlayArrow
                            } else {
                                Icons.Rounded.Pause
                            },
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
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

                    if (rule.isPaused && item.hasMissedOccurrences) {
                        TextButton(
                            onClick = { onSetPaused(rule.id, false, true) }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(text = stringResource(Res.string.recurring_catch_up))
                        }
                    }

                    TextButton(onClick = onDeleteRequested) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.error
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(Res.string.delete),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun scheduleSummary(item: RecurringTransactionsState.Loaded.RuleUiModel): String {
    if (item.rule.isPaused) return stringResource(Res.string.recurring_paused)
    val next = item.nextOccurrence ?: return stringResource(Res.string.recurring_no_upcoming)
    return stringResource(Res.string.recurring_next, next.toDayMonthYearString())
}

@Composable
private fun EmptyRecurringContent(
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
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
                shape = RoundedCornerShape(32.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            ) {
                Column(
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Rounded.EventRepeat,
                        contentDescription = null,
                        modifier = Modifier.size(30.dp)
                    )
                }
            }

            Spacer(Modifier.size(4.dp))

            Text(
                text = stringResource(Res.string.recurring_empty_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )

            Text(
                text = stringResource(Res.string.recurring_empty_description),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}
