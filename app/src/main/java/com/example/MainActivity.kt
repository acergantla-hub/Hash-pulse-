package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.firebase.CloudSyncRepository
import com.example.data.firebase.GoogleAuthHelper
import com.example.data.model.UiState
import com.example.data.network.PoolTelemetryRepository
import com.example.ui.components.AddWalletDialog
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.CalculatorScreen
import com.example.ui.screens.MinerConsoleScreen
import com.example.ui.screens.PoolsAndWalletsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.HashPulseTheme
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.TelemetryCyan
import com.example.ui.theme.TelemetryCyanDim
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.viewmodel.HashPulseViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

private enum class AppTab(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    MINER("miner", R.string.nav_miner, Icons.Filled.Memory, Icons.Outlined.Memory),
    POOLS("pools", R.string.nav_pools, Icons.Filled.Hub, Icons.Outlined.Hub),
    CALC("calculator", R.string.nav_calc, Icons.Filled.Calculate, Icons.Outlined.Calculate),
    SETTINGS("settings", R.string.nav_settings, Icons.Filled.Settings, Icons.Outlined.Settings)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            HashPulseTheme {
                HashPulseRoot()
            }
        }
    }
}

@Composable
fun HashPulseRoot() {
    val context = LocalContext.current
    val firebaseReady = remember(context) { GoogleAuthHelper.isFirebaseInitialized(context) }

    if (!firebaseReady) {
        key("local_standalone") {
            AuthenticatedShell(
                currentUserId = "local_standalone",
                userEmail = "Standalone APK (Local Mode)",
                userDisplayName = "HashPulse Local Lab",
                isCloudSyncEnabled = false
            )
        }
        return
    }

    var currentUser by remember {
        mutableStateOf(
            try {
                Firebase.auth.currentUser
            } catch (_: Exception) {
                null
            }
        )
    }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        val authInstance = try {
            Firebase.auth
        } catch (_: Exception) {
            null
        }
        authInstance?.addAuthStateListener(listener)
        onDispose { authInstance?.removeAuthStateListener(listener) }
    }

    if (currentUser == null) {
        AuthScreen(
            onAuthSuccess = {
                currentUser = try {
                    Firebase.auth.currentUser
                } catch (_: Exception) {
                    null
                }
            }
        )
    } else {
        val uid = currentUser!!.uid
        val email = currentUser!!.email.orEmpty()
        val displayName = currentUser!!.displayName.orEmpty()
        key(uid) {
            AuthenticatedShell(
                currentUserId = uid,
                userEmail = email,
                userDisplayName = displayName,
                isCloudSyncEnabled = true
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthenticatedShell(
    currentUserId: String,
    userEmail: String,
    userDisplayName: String,
    isCloudSyncEnabled: Boolean
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: HashPulseViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                HashPulseViewModel(
                    appContext = appContext,
                    cloudRepo = CloudSyncRepository(appContext),
                    telemetryRepo = PoolTelemetryRepository()
                )
            }
        }
    )

    val engineState by viewModel.engineState.collectAsStateWithLifecycle()
    val preferences by viewModel.preferencesState.collectAsStateWithLifecycle()
    val walletsState by viewModel.walletsState.collectAsStateWithLifecycle()
    val market by viewModel.marketState.collectAsStateWithLifecycle()
    val globalPools by viewModel.globalPoolsState.collectAsStateWithLifecycle()
    val walletStatsMap by viewModel.walletStatsMap.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshingTelemetry.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var activeTab by remember { mutableStateOf(AppTab.MINER) }
    var showAddWalletDialog by remember { mutableStateOf(false) }
    var localToast by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(snackbarMessage) {
        snackbarMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.consumeSnackbar()
        }
    }

    LaunchedEffect(localToast) {
        localToast?.let {
            snackbarHostState.showSnackbar(it)
            localToast = null
        }
    }

    // Return to primary Miner tab on system back press from secondary tabs
    BackHandler(enabled = activeTab != AppTab.MINER) {
        activeTab = AppTab.MINER
    }

    val savedWallets = (walletsState as? UiState.Success)?.data.orEmpty()

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
    ) {
        val useNavRail = maxWidth >= 640.dp

        Row(modifier = Modifier.fillMaxSize()) {
            if (useNavRail) {
                NavigationRail(
                    containerColor = CarbonSurface,
                    modifier = Modifier
                        .fillMaxHeight()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                ) {
                    AppTab.entries.forEach { tab ->
                        val selected = activeTab == tab
                        NavigationRailItem(
                            selected = selected,
                            onClick = { activeTab = tab },
                            icon = {
                                Icon(
                                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                    contentDescription = stringResource(tab.labelRes)
                                )
                            },
                            label = { Text(stringResource(tab.labelRes)) },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = TelemetryCyan,
                                selectedTextColor = TelemetryCyan,
                                indicatorColor = TelemetryCyanDim,
                                unselectedIconColor = TextMuted,
                                unselectedTextColor = TextMuted
                            ),
                            modifier = Modifier.testTag("nav_${tab.route}")
                        )
                    }
                }
            }

            Scaffold(
                containerColor = ObsidianBg,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                topBar = {
                    TopAppBar(
                        title = {
                            Text(
                                text = when (activeTab) {
                                    AppTab.MINER -> "HashPulse Miner"
                                    AppTab.POOLS -> "Pools & Wallets"
                                    AppTab.CALC -> "Profit Calculator"
                                    AppTab.SETTINGS -> "Guardrails & Sync"
                                },
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = ObsidianBg,
                            titleContentColor = TextPrimary
                        )
                    )
                },
                bottomBar = {
                    if (!useNavRail) {
                        NavigationBar(
                            containerColor = CarbonSurface,
                            tonalElevation = 0.dp
                        ) {
                            AppTab.entries.forEach { tab ->
                                val selected = activeTab == tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { activeTab = tab },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = stringResource(tab.labelRes)
                                        )
                                    },
                                    label = { Text(stringResource(tab.labelRes)) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = TelemetryCyan,
                                        selectedTextColor = TelemetryCyan,
                                        indicatorColor = TelemetryCyanDim,
                                        unselectedIconColor = TextMuted,
                                        unselectedTextColor = TextMuted
                                    ),
                                    modifier = Modifier.testTag("nav_${tab.route}")
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    when (activeTab) {
                        AppTab.MINER -> MinerConsoleScreen(
                            engineState = engineState,
                            preferences = preferences,
                            savedWallets = savedWallets,
                            onSelectCoin = viewModel::selectCoin,
                            onSelectPool = viewModel::selectPool,
                            onCustomStratumChange = viewModel::updateCustomStratum,
                            onWalletInputChange = viewModel::updateWalletInput,
                            onWorkerNameChange = viewModel::updateWorkerName,
                            onThreadCountChange = viewModel::updateThreadCount,
                            onToggleMoneroSandbox = viewModel::toggleMoneroSandbox,
                            onStartMining = viewModel::startMining,
                            onStopMining = viewModel::stopMining,
                            onClearLogs = viewModel::clearLogs,
                            onOpenAddWallet = { showAddWalletDialog = true },
                            onSelectSavedWallet = viewModel::applyWalletToMiner,
                            onCopyToast = { localToast = it }
                        )
                        AppTab.POOLS -> PoolsAndWalletsScreen(
                            engineState = engineState,
                            market = market,
                            globalPools = globalPools,
                            walletsState = walletsState,
                            walletStatsMap = walletStatsMap,
                            isRefreshing = isRefreshing,
                            onRefreshAll = viewModel::refreshTelemetry,
                            onRefreshWallet = viewModel::refreshWalletStats,
                            onAddWalletClick = { showAddWalletDialog = true },
                            onDeleteWallet = viewModel::deleteWallet,
                            onMineWithWallet = { wallet ->
                                viewModel.applyWalletToMiner(wallet)
                                activeTab = AppTab.MINER
                            },
                            onUsePoolInMiner = { pool ->
                                viewModel.applyPoolPresetToMiner(pool)
                                activeTab = AppTab.MINER
                            },
                            onToast = { localToast = it }
                        )
                        AppTab.CALC -> CalculatorScreen(
                            market = market,
                            preferences = preferences,
                            measuredPhoneHashrateHs = engineState.peakHashrateHs
                        )
                        AppTab.SETTINGS -> SettingsScreen(
                            userEmail = userEmail,
                            userDisplayName = userDisplayName,
                            preferences = preferences,
                            maxAvailableThreads = engineState.maxAvailableThreads,
                            onSavePreferences = viewModel::savePreferences,
                            onSignOut = {
                                GoogleAuthHelper.signOut(
                                    credentialManager = credentialManager,
                                    scope = scope,
                                    beforeSignOut = { viewModel.shutdownBeforeSignOut() }
                                )
                            },
                            isCloudSyncEnabled = isCloudSyncEnabled
                        )
                    }
                }
            }
        }
    }

    if (showAddWalletDialog) {
        AddWalletDialog(
            onDismiss = { showAddWalletDialog = false },
            onSave = { label, coin, pool, address, watts, customHost, customPort ->
                viewModel.addWallet(
                    label = label,
                    coin = coin,
                    poolProvider = pool,
                    walletAddress = address,
                    rigPowerWatts = watts,
                    customHost = customHost,
                    customPort = customPort,
                    onDone = { showAddWalletDialog = false }
                )
            }
        )
    }
}
