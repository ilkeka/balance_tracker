package me.ilker.transaction.details.views

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Create
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EventRepeat
import androidx.compose.material.icons.rounded.Link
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import me.ilker.balance_tracker.common.RecurringBadge
import me.ilker.balance_tracker.resources.Res
import me.ilker.balance_tracker.resources.cancel
import me.ilker.balance_tracker.resources.category
import me.ilker.balance_tracker.resources.date
import me.ilker.balance_tracker.resources.delete
import me.ilker.balance_tracker.resources.description
import me.ilker.balance_tracker.resources.description_not_found
import me.ilker.balance_tracker.resources.edit
import me.ilker.balance_tracker.resources.expense
import me.ilker.balance_tracker.resources.income
import me.ilker.balance_tracker.resources.recurring_delete_series_action
import me.ilker.balance_tracker.resources.recurring_delete_series_confirm_message
import me.ilker.balance_tracker.resources.recurring_delete_series_confirm_title
import me.ilker.balance_tracker.resources.recurring_generated_from
import me.ilker.balance_tracker.resources.recurring_skip_occurrence
import me.ilker.balance_tracker.resources.transaction_details
import me.ilker.balance_tracker.resources.transaction_read_only_note
import me.ilker.balance_tracker.sdk.TransactionType
import me.ilker.balance_tracker.sdk.getValueForComposableUI
import me.ilker.core.extensions.toHumanReadableValue
import me.ilker.transaction.common.CardPadding
import me.ilker.transaction.common.CardShape
import me.ilker.transaction.common.ScreenPadding
import me.ilker.transaction.common.TransactionTopBar
import me.ilker.transaction.details.TransactionDetailsState
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun TransactionDetailsLoadedView(
    state: TransactionDetailsState.DetailsLoadedState,
    snackbarHostState: SnackbarHostState,
    onEditClicked: (id: Long) -> Unit,
    onSkipOccurrence: () -> Unit,
    onDeleteRecurringSeries: () -> Unit,
    onViewRule: (syncId: String) -> Unit,
    onDelete: () -> Unit,
    onBack: () -> Unit
) {
    val transaction = state.transaction
    val isExpense = transaction.type == TransactionType.Expense
    val canAct = !state.isDeleting && !state.isOpeningEdit && !state.isAwaitingUndo
    var showDeleteSeriesConfirm by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TransactionTopBar(
                title = stringResource(Res.string.transaction_details),
                onBack = onBack
            )
        },
        bottomBar = {
            if (state.isOwned) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = ScreenPadding, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (transaction.isRecurring) {
                        OutlinedButton(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = onSkipOccurrence,
                            enabled = canAct,
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.primary
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.EventRepeat,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(text = stringResource(Res.string.recurring_skip_occurrence))
                        }

                        Button(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { showDeleteSeriesConfirm = true },
                            enabled = canAct,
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

                            Text(text = stringResource(Res.string.recurring_delete_series_action))
                        }
                    } else {
                        Button(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = onDelete,
                            enabled = canAct,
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
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(paddingValues),
            contentPadding = PaddingValues(
                start = ScreenPadding,
                end = ScreenPadding,
                top = 8.dp,
                bottom = 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                AmountCard(
                    amount = transaction.amount.toHumanReadableValue(),
                    isExpense = isExpense,
                    isRecurring = transaction.isRecurring
                )
            }

            val ruleSyncId = transaction.recurringRuleSyncId
            if (transaction.isRecurring && ruleSyncId != null) {
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onViewRule(ruleSyncId) },
                        shape = CardShape,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(CardPadding),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Link,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.onSecondaryContainer
                            )

                            Spacer(Modifier.width(12.dp))

                            Text(
                                text = stringResource(Res.string.recurring_generated_from),
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )

                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }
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
                            icon = Icons.Rounded.DateRange,
                            label = stringResource(Res.string.date),
                            value = transaction.dateTime
                        )

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 12.dp),
                            color = MaterialTheme.colorScheme.outlineVariant
                        )

                        DetailRow(
                            icon = Icons.AutoMirrored.Rounded.List,
                            label = stringResource(Res.string.category),
                            value = transaction.category.getValueForComposableUI()
                        )

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 12.dp),
                            color = MaterialTheme.colorScheme.outlineVariant
                        )

                        DetailRow(
                            icon = Icons.Rounded.Create,
                            label = stringResource(Res.string.description),
                            value = transaction.description?.takeUnless { it.isBlank() }
                                ?: stringResource(Res.string.description_not_found),
                            muted = transaction.description.isNullOrBlank()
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
                            text = stringResource(Res.string.transaction_read_only_note),
                            modifier = Modifier.padding(CardPadding),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            if (state.isOwned) {
                item {
                    OutlinedButton(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { onEditClicked(transaction.id) },
                        enabled = canAct,
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.primary
                        )
                    ) {
                        if (state.isOpeningEdit) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = LocalContentColor.current
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        Spacer(Modifier.width(8.dp))

                        Text(text = stringResource(Res.string.edit))
                    }
                }
            }
        }
    }

    if (showDeleteSeriesConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteSeriesConfirm = false },
            title = {
                Text(text = stringResource(Res.string.recurring_delete_series_confirm_title))
            },
            text = {
                Text(text = stringResource(Res.string.recurring_delete_series_confirm_message))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteSeriesConfirm = false
                        onDeleteRecurringSeries()
                    }
                ) {
                    Text(
                        text = stringResource(Res.string.delete),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteSeriesConfirm = false }) {
                    Text(text = stringResource(Res.string.cancel))
                }
            }
        )
    }
}

@Composable
private fun AmountCard(
    amount: String,
    isExpense: Boolean,
    isRecurring: Boolean
) {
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
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = if (isExpense) "-$amount" else "+$amount",
                style = MaterialTheme.typography.displayMedium,
                fontWeight = FontWeight.Bold,
                color = if (isExpense) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.primary
                },
                textAlign = TextAlign.Center
            )

            TypeBadge(isExpense = isExpense)

            if (isRecurring) {
                RecurringBadge()
            }
        }
    }
}

@Composable
private fun TypeBadge(isExpense: Boolean) {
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

@Composable
private fun DetailRow(
    icon: ImageVector,
    label: String,
    value: String,
    muted: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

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
                color = if (muted) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
            )
        }
    }
}
