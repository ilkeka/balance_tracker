package me.ilker.transaction.recurring.views

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import me.ilker.balance_tracker.resources.Res
import me.ilker.balance_tracker.resources.recurring_title
import me.ilker.transaction.common.CardSpacing
import me.ilker.transaction.common.ScreenPadding
import me.ilker.transaction.common.SkeletonCard
import me.ilker.transaction.common.SkeletonPlaceholder
import me.ilker.transaction.common.TransactionTopBar
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun RecurringTransactionsInitialView(
    onBack: () -> Unit
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TransactionTopBar(
                title = stringResource(Res.string.recurring_title),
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
            items(count = 3) {
                SkeletonCard {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        SkeletonPlaceholder(width = 44.dp, height = 44.dp)

                        Spacer(Modifier.width(12.dp))

                        androidx.compose.foundation.layout.Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SkeletonPlaceholder(width = 140.dp, height = 16.dp)
                            SkeletonPlaceholder(width = 90.dp, height = 12.dp)
                        }

                        SkeletonPlaceholder(width = 60.dp, height = 18.dp)
                    }

                    SkeletonPlaceholder(width = 160.dp, height = 12.dp)
                }
            }
        }
    }
}
