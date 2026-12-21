package me.ilker.transaction.common

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import me.ilker.balance_tracker.resources.Res
import me.ilker.balance_tracker.resources.category_custom_exists
import me.ilker.balance_tracker.resources.category_custom_title
import me.ilker.balance_tracker.resources.category_name
import me.ilker.balance_tracker.resources.close
import me.ilker.balance_tracker.resources.create
import me.ilker.balance_tracker.sdk.TransactionCategory
import me.ilker.balance_tracker.sdk.getValueForComposableUI
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun CustomCategoryDialog(
    existingCategories: List<TransactionCategory>,
    onConfirm: (TransactionCategory.Custom) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    val predefinedLabels = TransactionCategory.Predefined.entries.map { category ->
        category.getValueForComposableUI()
    }
    val customCategory = TransactionCategory.customFromName(
        name = name,
        existingCategories = existingCategories,
        unavailableNames = predefinedLabels
    )
    val isExisting = name.isNotBlank() && customCategory == null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = stringResource(Res.string.category_custom_title))
        },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { value -> name = value },
                modifier = Modifier.fillMaxWidth(),
                label = {
                    Text(text = stringResource(Res.string.category_name))
                },
                singleLine = true,
                isError = isExisting,
                supportingText = if (isExisting) {
                    {
                        Text(text = stringResource(Res.string.category_custom_exists))
                    }
                } else {
                    null
                }
            )
        },
        confirmButton = {
            TextButton(
                enabled = customCategory != null,
                onClick = { customCategory?.let(onConfirm) }
            ) {
                Text(text = stringResource(Res.string.create))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(Res.string.close))
            }
        }
    )
}
