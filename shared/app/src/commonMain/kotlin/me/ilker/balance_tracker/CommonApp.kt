package me.ilker.balance_tracker

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.datetime.yearMonth
import me.ilker.balance_tracker.preferences.AppPreferences
import me.ilker.balance_tracker.sdk.BalanceTrackerSDK
import me.ilker.balance_tracker.theme.AppTheme
import me.ilker.data.DataManager
import me.ilker.data.DataRoute
import me.ilker.data.navigation.DataTransfer
import me.ilker.home.Home
import me.ilker.home.HomeIntent
import me.ilker.home.HomeManager
import me.ilker.home.HomeScreen
import me.ilker.settings.SettingsScreen
import me.ilker.settings.navigation.Settings
import me.ilker.sync.SyncIntent
import me.ilker.sync.SyncManager
import me.ilker.sync.SyncManagerStore
import me.ilker.sync.SyncScreen
import me.ilker.sync.SyncSideEffect
import me.ilker.sync.navigation.Sync
import me.ilker.sync.clipboard.rememberCopyToClipboard
import me.ilker.sync.platform.BindSyncPlatformContext
import me.ilker.transaction.add.AddTransactionIntent
import me.ilker.transaction.add.AddTransactionScreen
import me.ilker.transaction.add.AddTransactionSideEffect
import me.ilker.transaction.add.AddTransactionState
import me.ilker.transaction.add.manager.AddTransactionManager
import me.ilker.transaction.add.navigation.AddTransaction
import me.ilker.transaction.details.navigation.TransactionDetails
import me.ilker.transaction.details.TransactionDetailsIntent
import me.ilker.transaction.details.TransactionDetailsScreen
import me.ilker.transaction.details.TransactionDetailsSideEffect
import me.ilker.transaction.details.TransactionDetailsState
import me.ilker.transaction.details.manager.TransactionDetailsManager
import me.ilker.transaction.edit.EditTransaction
import me.ilker.transaction.edit.EditTransactionIntent
import me.ilker.transaction.edit.EditTransactionScreen
import me.ilker.transaction.edit.EditTransactionSideEffect
import me.ilker.transaction.edit.EditTransactionState
import me.ilker.transaction.edit.manager.EditTransactionManager
import me.ilker.transaction.recurring.AddRecurringIntent
import me.ilker.transaction.recurring.AddRecurringScreen
import me.ilker.transaction.recurring.AddRecurringSideEffect
import me.ilker.transaction.recurring.AddRecurringState
import me.ilker.transaction.recurring.EditRecurringIntent
import me.ilker.transaction.recurring.EditRecurringScreen
import me.ilker.transaction.recurring.EditRecurringSideEffect
import me.ilker.transaction.recurring.EditRecurringState
import me.ilker.transaction.recurring.RecurringTransactionsIntent
import me.ilker.transaction.recurring.RecurringTransactionsScreen
import me.ilker.transaction.recurring.RecurringTransactionsSideEffect
import me.ilker.transaction.recurring.RecurringTransactionsState
import me.ilker.transaction.recurring.details.RecurringRuleDetailsIntent
import me.ilker.transaction.recurring.details.RecurringRuleDetailsScreen
import me.ilker.transaction.recurring.details.RecurringRuleDetailsSideEffect
import me.ilker.transaction.recurring.details.RecurringRuleDetailsState
import me.ilker.transaction.recurring.details.manager.RecurringRuleDetailsManager
import me.ilker.transaction.recurring.manager.AddRecurringManager
import me.ilker.transaction.recurring.manager.EditRecurringManager
import me.ilker.transaction.recurring.manager.RecurringTransactionsManager
import me.ilker.transaction.recurring.navigation.AddRecurringTransaction
import me.ilker.transaction.recurring.navigation.EditRecurringTransaction
import me.ilker.transaction.recurring.navigation.RecurringRuleDetails
import me.ilker.transaction.recurring.navigation.RecurringTransactions
import me.ilker.transaction.search.SearchIntent
import me.ilker.transaction.search.SearchManager
import me.ilker.transaction.search.SearchScreen
import me.ilker.transaction.search.navigation.SearchTransactions
import me.ilker.transaction.transactions.TransactionIntent
import me.ilker.transaction.transactions.TransactionState
import me.ilker.transaction.transactions.TransactionsScreen
import me.ilker.transaction.transactions.manager.TransactionManager
import me.ilker.transaction.transactions.navigation.Transactions
import org.koin.compose.koinInject

@ExperimentalMaterial3Api
@Composable
fun CommonApp() {
    val appPreferences: AppPreferences = koinInject()
    var themePreference by remember { mutableStateOf(appPreferences.themePreference()) }

    AppTheme(themePreference = themePreference) {
        // Installed once for the whole app so the sync screen can hand the Bluetooth transport the
        // platform context it needs.
        BindSyncPlatformContext()

        val navController: NavHostController = rememberNavController()
        val sdk: BalanceTrackerSDK = koinInject()
        val managerStore: ManagerStore = remember { mutableMapOf() }

        // Kept above the NavHost rather than inside the Sync destination: navigating away disposes
        // the destination, but an in-flight transfer has to keep running until it finishes. The same
        // instance serves every visit to the sync screen, so state is not rebuilt on each trip.
        val syncManager: SyncManager = remember { SyncManagerStore.get(sdk = sdk) }

        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .navigationBarsPadding()
        ) { padding ->
            NavHost(
                modifier = Modifier
                    .consumeWindowInsets(padding),
                navController = navController,
                startDestination = Home,
                enterTransition = {
                    slideIntoContainer(
                        towards = AnimatedContentTransitionScope.SlideDirection.Start,
                        animationSpec = navTransitionSpec
                    )
                },
                exitTransition = {
                    slideOutOfContainer(
                        towards = AnimatedContentTransitionScope.SlideDirection.Start,
                        animationSpec = navTransitionSpec
                    )
                },
                popEnterTransition = {
                    slideIntoContainer(
                        towards = AnimatedContentTransitionScope.SlideDirection.End,
                        animationSpec = navTransitionSpec
                    )
                },
                popExitTransition = {
                    slideOutOfContainer(
                        towards = AnimatedContentTransitionScope.SlideDirection.End,
                        animationSpec = navTransitionSpec
                    )
                }
            ) {
                composable<Home> { navBackStackEntry ->
                    val manager = rememberManager(entry = navBackStackEntry, store = managerStore) {
                        HomeManager(sdk = sdk, appPreferences = appPreferences)
                    }
                    val state = manager.state.collectAsStateWithLifecycle()

                    HomeScreen(
                        state = state,
                        setSelectedYearMonth = { value -> manager.sendIntent(HomeIntent.SetSelectedYearMonth(yearMonth = value)) },
                        add = { navController.navigate(AddTransaction) },
                        onTransactionsClicked = { navController.navigate(Transactions(yearMonth = state.value.selectedDate.yearMonth.toString())) },
                        onClick = { id -> navController.navigate(TransactionDetails(id = id)) },
                        onDueRecurringClick = { navController.navigate(RecurringTransactions) },
                        onDismissDueRecurringToday = { manager.sendIntent(HomeIntent.DismissDueRecurringToday) },
                        onSearch = { navController.navigate(SearchTransactions) },
                        onSettings = { navController.navigate(Settings) },
                    )
                }

                composable<Settings> {
                    SettingsScreen(
                        themePreference = themePreference,
                        onThemePreferenceChange = { preference ->
                            themePreference = preference
                            appPreferences.setThemePreference(preference)
                        },
                        onSync = { navController.navigate(Sync) },
                        onData = { navController.navigate(DataTransfer) },
                        onRecurring = { navController.navigate(RecurringTransactions) },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable<RecurringTransactions> { navBackStackEntry ->
                    val manager = rememberManager(
                        entry = navBackStackEntry,
                        store = managerStore
                    ) {
                        RecurringTransactionsManager(sdk = sdk)
                    }
                    val state: State<RecurringTransactionsState> =
                        manager.state.collectAsStateWithLifecycle()
                    val sideEffects: Flow<RecurringTransactionsSideEffect> =
                        manager.sideEffect.receiveAsFlow()

                    RecurringTransactionsScreen(
                        state = state,
                        sideEffects = sideEffects,
                        onAdd = { navController.navigate(AddRecurringTransaction) },
                        onOpenRule = { syncId ->
                            navController.navigate(RecurringRuleDetails(syncId = syncId))
                        },
                        onEdit = { id ->
                            navController.navigate(EditRecurringTransaction(id = id))
                        },
                        onSetPaused = { id, paused, catchUpMissed ->
                            manager.sendIntent(
                                RecurringTransactionsIntent.SetPaused(
                                    id = id,
                                    paused = paused,
                                    catchUpMissed = catchUpMissed
                                )
                            )
                        },
                        onDelete = { id ->
                            manager.sendIntent(RecurringTransactionsIntent.Delete(id = id))
                        },
                        onUndoDelete = { id ->
                            manager.sendIntent(RecurringTransactionsIntent.UndoDelete(id = id))
                        },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable<RecurringRuleDetails> { navBackStackEntry ->
                    val route = navBackStackEntry.toRoute<RecurringRuleDetails>()
                    val manager = rememberManager(
                        entry = navBackStackEntry,
                        store = managerStore
                    ) {
                        RecurringRuleDetailsManager(
                            syncId = route.syncId,
                            sdk = sdk
                        )
                    }
                    val state: State<RecurringRuleDetailsState> =
                        manager.state.collectAsStateWithLifecycle()
                    val sideEffects: Flow<RecurringRuleDetailsSideEffect> =
                        manager.sideEffect.receiveAsFlow()

                    RecurringRuleDetailsScreen(
                        state = state,
                        sideEffects = sideEffects,
                        onSetPaused = { id, paused, catchUpMissed ->
                            manager.sendIntent(
                                RecurringRuleDetailsIntent.SetPaused(
                                    id = id,
                                    paused = paused,
                                    catchUpMissed = catchUpMissed
                                )
                            )
                        },
                        onEdit = { id ->
                            navController.navigate(EditRecurringTransaction(id = id))
                        },
                        onDelete = { id ->
                            manager.sendIntent(RecurringRuleDetailsIntent.Delete(id = id))
                        },
                        onUndoDelete = { id ->
                            manager.sendIntent(RecurringRuleDetailsIntent.UndoDelete(id = id))
                        },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable<EditRecurringTransaction> { navBackStackEntry ->
                    val route = navBackStackEntry.toRoute<EditRecurringTransaction>()
                    val manager = rememberManager(
                        entry = navBackStackEntry,
                        store = managerStore
                    ) {
                        EditRecurringManager(
                            id = route.id,
                            sdk = sdk
                        )
                    }
                    val state: State<EditRecurringState> =
                        manager.state.collectAsStateWithLifecycle()
                    val sideEffects: Flow<EditRecurringSideEffect> =
                        manager.sideEffect.receiveAsFlow()

                    EditRecurringScreen(
                        state = state,
                        sideEffects = sideEffects,
                        onEdit = { amount, type, category, description, frequency, startDate, endDate ->
                            manager.sendIntent(
                                EditRecurringIntent.Edit(
                                    amount = amount,
                                    type = type,
                                    category = category,
                                    description = description,
                                    frequency = frequency,
                                    startDate = startDate,
                                    endDate = endDate
                                )
                            )
                        },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable<AddRecurringTransaction> { navBackStackEntry ->
                    val manager = rememberManager(
                        entry = navBackStackEntry,
                        store = managerStore
                    ) {
                        AddRecurringManager(sdk = sdk)
                    }
                    val state: State<AddRecurringState> = manager.state.collectAsStateWithLifecycle()
                    val sideEffects: Flow<AddRecurringSideEffect> = manager.sideEffect.receiveAsFlow()

                    AddRecurringScreen(
                        state = state,
                        sideEffects = sideEffects,
                        onAdd = { amount, type, category, description, frequency, startDate, endDate ->
                            manager.sendIntent(
                                AddRecurringIntent.Add(
                                    amount = amount,
                                    type = type,
                                    category = category,
                                    description = description,
                                    frequency = frequency,
                                    startDate = startDate,
                                    endDate = endDate
                                )
                            )
                        },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable<DataTransfer> { navBackStackEntry ->
                    val manager = rememberManager(
                        entry = navBackStackEntry,
                        store = managerStore
                    ) {
                        DataManager(sdk = sdk)
                    }

                    DataRoute(
                        manager = manager,
                        onBack = { navController.popBackStack() }
                    )
                }

                composable<Transactions> { navBackStackEntry ->
                    val route = navBackStackEntry.toRoute<Transactions>()
                    val manager = rememberManager(
                        entry = navBackStackEntry,
                        store = managerStore
                    ) {
                        TransactionManager(
                            sdk = sdk,
                            yearMonth = route.yearMonth
                        )
                    }
                    val state: State<TransactionState> = manager.state.collectAsStateWithLifecycle()

                    TransactionsScreen(
                        state = state,
                        onClick = { id -> navController.navigate(TransactionDetails(id = id)) },
                        onSearch = { navController.navigate(SearchTransactions) },
                        onBack = { navController.popBackStack() },
                        onSetBudget = { amount ->
                            manager.sendIntent(TransactionIntent.SetBudget(amount = amount))
                        },
                        onClearBudget = {
                            manager.sendIntent(TransactionIntent.ClearBudget)
                        }
                    )
                }

                composable<SearchTransactions> { navBackStackEntry ->
                    val manager = rememberManager(
                        entry = navBackStackEntry,
                        store = managerStore
                    ) {
                        SearchManager(sdk = sdk)
                    }
                    val state = manager.state.collectAsStateWithLifecycle()

                    SearchScreen(
                        state = state,
                        onQueryChange = { query ->
                            manager.sendIntent(SearchIntent.SetQuery(query = query))
                        },
                        onTypeFilterChange = { type ->
                            manager.sendIntent(SearchIntent.SetTypeFilter(type = type))
                        },
                        onCategoryFilterChange = { category ->
                            manager.sendIntent(SearchIntent.SetCategoryFilter(category = category))
                        },
                        onPeriodFilterChange = { period ->
                            manager.sendIntent(SearchIntent.SetPeriodFilter(period = period))
                        },
                        onClearFilters = {
                            manager.sendIntent(SearchIntent.ClearFilters)
                        },
                        onClick = { id -> navController.navigate(TransactionDetails(id = id)) },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable<AddTransaction> { navBackStackEntry ->
                    val manager = rememberManager(
                        entry = navBackStackEntry,
                        store = managerStore
                    ) {
                        AddTransactionManager(sdk = sdk)
                    }
                    val state: State<AddTransactionState> = manager.state.collectAsStateWithLifecycle()
                    val sideEffects: Flow<AddTransactionSideEffect> = manager.sideEffect.receiveAsFlow()

                    AddTransactionScreen(
                        state = state,
                        sideEffects = sideEffects,
                        onAdd = { amount, dateTime, type, category, description ->
                            manager.sendIntent(
                                AddTransactionIntent.Add(
                                    amount = amount,
                                    dateTime = dateTime,
                                    type = type,
                                    category = category,
                                    description = description
                                )
                            )
                        },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable<TransactionDetails> { navBackStackEntry ->
                    val route = navBackStackEntry.toRoute<TransactionDetails>()
                    val manager = rememberManager(
                        entry = navBackStackEntry,
                        store = managerStore
                    ) {
                        TransactionDetailsManager(
                            id = route.id,
                            sdk = sdk
                        )
                    }
                    val state: State<TransactionDetailsState> = manager.state.collectAsStateWithLifecycle()
                    val sideEffects: Flow<TransactionDetailsSideEffect> = manager.sideEffect.receiveAsFlow()

                    TransactionDetailsScreen(
                        state = state,
                        sideEffects = sideEffects,
                        onEdit = { id -> navController.navigate(EditTransaction(id = id)) },
                        onEditClicked = { id -> manager.sendIntent(TransactionDetailsIntent.EditTransaction(id = id)) },
                        onSkipOccurrence = { manager.sendIntent(TransactionDetailsIntent.SkipOccurrence) },
                        onDeleteRecurringSeries = {
                            manager.sendIntent(TransactionDetailsIntent.DeleteRecurringSeries)
                        },
                        onUndoDelete = { manager.sendIntent(TransactionDetailsIntent.UndoDelete) },
                        onViewRule = { syncId ->
                            navController.navigate(RecurringRuleDetails(syncId = syncId))
                        },
                        onDelete = { manager.sendIntent(TransactionDetailsIntent.DeleteTransaction) },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable<EditTransaction> { navBackStackEntry ->
                    val route = navBackStackEntry.toRoute<EditTransaction>()
                    val manager = rememberManager(
                        entry = navBackStackEntry,
                        store = managerStore
                    ) {
                        EditTransactionManager(
                            id = route.id,
                            sdk = sdk
                        )
                    }
                    val state: State<EditTransactionState> = manager.state.collectAsStateWithLifecycle()
                    val sideEffects: Flow<EditTransactionSideEffect> = manager.sideEffect.receiveAsFlow()

                    EditTransactionScreen(
                        state = state,
                        sideEffects = sideEffects,
                        onEdit = { amount, dateTime, type, category, description ->
                            manager.sendIntent(
                                EditTransactionIntent.Edit(
                                    amount = amount,
                                    dateTime = dateTime,
                                    type = type,
                                    category = category,
                                    description = description
                                )
                            )
                        },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable<Sync> {
                    val state = syncManager.state.collectAsStateWithLifecycle()
                    val copyToClipboard = rememberCopyToClipboard()

                    // The manager itself lives above the NavHost. This only tells it whether the
                    // screen is still there, so an active transfer can keep going in the background.
                    DisposableEffect(Unit) {
                        onDispose { syncManager.sendIntent(SyncIntent.ScreenLeft) }
                    }

                    // Without this the screen would render its loading state forever: nothing else
                    // sends the first intent, and every field it shows is read here.
                    LaunchedEffect(Unit) {
                        syncManager.sendIntent(SyncIntent.Load)
                    }

                    LaunchedEffect(Unit) {
                        syncManager.sideEffect.receiveAsFlow().collect { effect ->
                            when (effect) {
                                is SyncSideEffect.CopyToClipboard -> copyToClipboard(effect.value)
                            }
                        }
                    }

                    SyncScreen(
                        state = state,
                        onSync = { syncManager.sendIntent(SyncIntent.SyncNow) },
                        onDiscover = { syncManager.sendIntent(SyncIntent.Discover) },
                        onStopDiscovering = { syncManager.sendIntent(SyncIntent.StopDiscovering) },
                        onSelectDevice = { deviceId -> syncManager.sendIntent(SyncIntent.SelectDevice(deviceId)) },
                        onPairDevice = { deviceId -> syncManager.sendIntent(SyncIntent.PairDevice(deviceId)) },
                        onAcceptPairing = { syncManager.sendIntent(SyncIntent.AcceptPairing) },
                        onRejectPairing = { syncManager.sendIntent(SyncIntent.RejectPairing) },
                        onPair = { syncManager.sendIntent(SyncIntent.Pair) },
                        onPairWith = { code -> syncManager.sendIntent(SyncIntent.PairWith(code)) },
                        onExport = { syncManager.sendIntent(SyncIntent.Export) },
                        onImport = { code -> syncManager.sendIntent(SyncIntent.Import(code)) },
                        onUnpair = { syncManager.sendIntent(SyncIntent.Unpair) },
                        onDismissPairingCode = { syncManager.sendIntent(SyncIntent.DismissPairingCode) },
                        onClose = { navController.popBackStack() }
                    )
                }
            }
        }
    }
}

private const val NAV_TRANSITION_DURATION_MILLIS = 300

private val navTransitionSpec = tween<IntOffset>(
    durationMillis = NAV_TRANSITION_DURATION_MILLIS,
    easing = FastOutSlowInEasing
)
