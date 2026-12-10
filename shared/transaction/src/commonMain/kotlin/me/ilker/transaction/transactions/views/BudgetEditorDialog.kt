package me.ilker.transaction.transactions.views

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import me.ilker.balance_tracker.resources.Res
import me.ilker.balance_tracker.resources.budget_amount
import me.ilker.balance_tracker.resources.budget_clear
import me.ilker.balance_tracker.resources.budget_edit_title
import me.ilker.balance_tracker.resources.budget_invalid_amount
import me.ilker.balance_tracker.resources.budget_monthly
import me.ilker.balance_tracker.resources.close
import me.ilker.balance_tracker.resources.save
import me.ilker.core.extensions.toHumanReadableValue
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun BudgetEditorDialog(
    initialAmount: Double?,
    onSave: (Double) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    var amountText by remember(initialAmount) {
        mutableStateOf(initialAmount?.toHumanReadableValue().orEmpty())
    }
    val amount = amountText.toDoubleOrNull()?.takeIf { value -> value > 0.0 }
    val isInvalid = amountText.isNotBlank() && amount == null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = stringResource(Res.string.budget_edit_title))
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(Res.string.budget_monthly),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = amountText,
                    onValueChange = { value -> amountText = value },
                    modifier = Modifier.fillMaxWidth(),
                    label = {
                        Text(text = stringResource(Res.string.budget_amount))
                    },
                    singleLine = true,
                    isError = isInvalid,
                    supportingText = if (isInvalid) {
                        {
                            Text(text = stringResource(Res.string.budget_invalid_amount))
                        }
                    } else {
                        null
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = amount != null,
                onClick = { amount?.let(onSave) }
            ) {
                Text(text = stringResource(Res.string.save))
            }
        },
        dismissButton = {
            Row {
                if (initialAmount != null) {
                    TextButton(onClick = onClear) {
                        Text(text = stringResource(Res.string.budget_clear))
                    }
                }

                TextButton(onClick = onDismiss) {
                    Text(text = stringResource(Res.string.close))
                }
            }
        }
    )
}
