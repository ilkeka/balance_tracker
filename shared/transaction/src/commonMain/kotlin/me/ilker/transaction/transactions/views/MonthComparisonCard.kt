package me.ilker.transaction.transactions.views

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.datetime.YearMonth
import kotlinx.datetime.format
import kotlinx.datetime.format.MonthNames
import kotlinx.datetime.format.char
import me.ilker.balance_tracker.resources.Res
import me.ilker.balance_tracker.resources.comparison_content_description
import me.ilker.balance_tracker.resources.comparison_new
import me.ilker.balance_tracker.resources.comparison_no_change
import me.ilker.balance_tracker.resources.comparison_no_previous_data
import me.ilker.balance_tracker.resources.comparison_title
import me.ilker.balance_tracker.resources.expense_total
import me.ilker.balance_tracker.resources.income_total
import me.ilker.balance_tracker.resources.month_names
import me.ilker.balance_tracker.resources.month_names_short
import me.ilker.balance_tracker.sdk.TransactionType
import me.ilker.core.extensions.round
import me.ilker.core.extensions.toHumanReadableValue
import me.ilker.transaction.common.CardPadding
import me.ilker.transaction.common.CardShape
import me.ilker.transaction.transactions.TransactionState
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

private val ComparisonBarShape = RoundedCornerShape(50)

/**
 * Graphical month-over-month section for a single transaction type: the selected month's
 * expense or income next to the previous month's, with a signed percentage badge.
 */
@Composable
internal fun MonthComparisonCard(
    yearMonth: YearMonth,
    type: TransactionType,
    currentAmount: Double,
    previousMonth: TransactionState.Loaded.PreviousMonthUiModel,
    modifier: Modifier = Modifier
) {
    val previousAmount = if (type == TransactionType.Expense) {
        previousMonth.expense
    } else {
        previousMonth.income
    }
    val typeLabel = stringResource(
        if (type == TransactionType.Expense) Res.string.expense_total else Res.string.income_total
    )
    val fullMonthNames = stringArrayResource(Res.array.month_names)
    val previousMonthName = previousMonth.yearMonth.format(
        YearMonth.Format {
            monthName(names = MonthNames(fullMonthNames))
            char(' ')
            year()
        }
    )
    val title = stringResource(Res.string.comparison_title, previousMonthName)
    val description = stringResource(
        Res.string.comparison_content_description,
        typeLabel,
        previousMonthName,
        previousAmount.toHumanReadableValue(),
        currentAmount.toHumanReadableValue()
    )

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clearAndSetSemantics { contentDescription = description },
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
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )

            if (!previousMonth.hasTransactions) {
                Text(
                    text = stringResource(Res.string.comparison_no_previous_data),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                return@Column
            }

            val scale = maxOf(currentAmount, previousAmount)
                .takeIf { it > 0.0 } ?: 1.0
            val shortMonthNames = stringArrayResource(Res.array.month_names_short)
            val previousLabel = shortMonthNames[previousMonth.yearMonth.month.ordinal]
            val currentLabel = shortMonthNames[yearMonth.month.ordinal]

            ComparisonMetric(
                type = type,
                current = currentAmount,
                previous = previousAmount,
                currentLabel = currentLabel,
                previousLabel = previousLabel,
                scale = scale
            )
        }
    }
}

@Composable
private fun ComparisonMetric(
    type: TransactionType,
    current: Double,
    previous: Double,
    currentLabel: String,
    previousLabel: String,
    scale: Double
) {
    val isExpense = type == TransactionType.Expense
    val accentColor = if (isExpense) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.primary
    }
    val trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(
                    if (isExpense) Res.string.expense_total else Res.string.income_total
                ),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            DeltaBadge(
                current = current,
                previous = previous,
                isExpense = isExpense
            )
        }

        ComparisonBar(
            monthLabel = previousLabel,
            amount = previous,
            fraction = (previous / scale).toFloat(),
            barColor = accentColor.copy(alpha = 0.38f),
            trackColor = trackColor
        )

        ComparisonBar(
            monthLabel = currentLabel,
            amount = current,
            fraction = (current / scale).toFloat(),
            barColor = accentColor,
            trackColor = trackColor
        )
    }
}

@Composable
private fun ComparisonBar(
    monthLabel: String,
    amount: Double,
    fraction: Float,
    barColor: Color,
    trackColor: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = monthLabel,
            modifier = Modifier.width(34.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(Modifier.width(8.dp))

        Box(
            modifier = Modifier
                .weight(1f)
                .height(12.dp)
                .clip(ComparisonBarShape)
                .background(trackColor)
        ) {
            if (amount > 0.0 && fraction > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(fraction.coerceIn(0.03f, 1f))
                        .clip(ComparisonBarShape)
                        .background(barColor)
                )
            }
        }

        Spacer(Modifier.width(8.dp))

        Text(
            text = amount.toHumanReadableValue(),
            modifier = Modifier.widthIn(min = 56.dp),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun DeltaBadge(
    current: Double,
    previous: Double,
    isExpense: Boolean
) {
    val delta = (current - previous).round(2)
    val percent = if (previous > 0.0) {
        ((delta / previous) * 100).roundToInt()
    } else {
        null
    }
    val text = when {
        previous == 0.0 && current == 0.0 -> stringResource(Res.string.comparison_no_change)
        previous == 0.0 -> stringResource(Res.string.comparison_new)
        percent == null || percent == 0 -> stringResource(Res.string.comparison_no_change)
        percent > 0 -> "+$percent%"
        else -> "$percent%"
    }
    val isFavorable = if (isExpense) delta <= 0.0 else delta >= 0.0
    val containerColor = when {
        delta == 0.0 -> MaterialTheme.colorScheme.surfaceContainerHigh
        isFavorable -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.errorContainer
    }
    val contentColor = when {
        delta == 0.0 -> MaterialTheme.colorScheme.onSurfaceVariant
        isFavorable -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onErrorContainer
    }

    Surface(
        shape = ComparisonBarShape,
        color = containerColor,
        contentColor = contentColor
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}
