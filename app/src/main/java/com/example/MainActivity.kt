package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.MainViewModel
import com.example.ui.screens.ConfigScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.DiagnosticsScreen
import com.example.ui.screens.ResolversScreen
import com.example.ui.theme.MasterDnsVpnTheme

object AppRoutes {
    const val DASHBOARD = "dashboard"
    const val CONFIG = "config"
    const val RESOLVERS = "resolvers"
    const val DIAGNOSTICS = "diagnostics"
}

private data class NavDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val navDestinations = listOf(
    NavDestination(AppRoutes.DASHBOARD, "Tunnel", Icons.Rounded.Shield, Icons.Outlined.Shield, "nav_dashboard"),
    NavDestination(AppRoutes.CONFIG, "Config", Icons.Rounded.Tune, Icons.Outlined.Tune, "nav_config"),
    NavDestination(AppRoutes.RESOLVERS, "Resolvers", Icons.Rounded.Dns, Icons.Outlined.Dns, "nav_resolvers"),
    NavDestination(AppRoutes.DIAGNOSTICS, "Diagnostics", Icons.Rounded.MonitorHeart, Icons.Outlined.MonitorHeart, "nav_diagnostics")
)

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            MasterDnsVpnTheme(darkTheme = state.preferences.darkTheme) {
                MasterDnsApp(
                    viewModel = viewModel
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MasterDnsApp(viewModel: MainViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: AppRoutes.DASHBOARD
    val snackbarHostState = remember { SnackbarHostState() }

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        viewModel.onVpnPermissionResult(result.resultCode == android.app.Activity.RESULT_OK)
    }

    LaunchedEffect(state.uiMessage) {
        val msg = state.uiMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearUiMessage()
        }
    }

    val navigateTo: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(AppRoutes.DASHBOARD) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                CenterAlignedTopAppBar(
                    title = {
                        Text(
                            text = when (currentRoute) {
                                AppRoutes.CONFIG -> "Profile Config"
                                AppRoutes.RESOLVERS -> "DNS Resolvers"
                                AppRoutes.DIAGNOSTICS -> "Diagnostics"
                                else -> "MasterDNS VPN"
                            },
                            style = MaterialTheme.typography.titleLarge
                        )
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        windowInsets = WindowInsets.navigationBars,
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        navDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTo(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        navDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTo(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = AppRoutes.DASHBOARD,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        composable(AppRoutes.DASHBOARD) {
                            DashboardScreen(
                                state = state,
                                onSelectProfile = viewModel::selectProfile,
                                onToggleConnect = { profile ->
                                    viewModel.onConnectClicked(profile) { intent ->
                                        vpnPermissionLauncher.launch(intent)
                                    }
                                },
                                onOpenConfig = { navigateTo(AppRoutes.CONFIG) },
                                onOpenResolvers = { navigateTo(AppRoutes.RESOLVERS) },
                                onOpenDiagnostics = { navigateTo(AppRoutes.DIAGNOSTICS) }
                            )
                        }
                        composable(AppRoutes.CONFIG) {
                            ConfigScreen(
                                state = state,
                                onSelectProfile = viewModel::selectProfile,
                                onSaveProfile = viewModel::saveProfile,
                                onResetProfile = viewModel::resetProfile,
                                generateTomlPreview = viewModel::generateRedactedToml,
                                generateYamlPreview = viewModel::generateHevYaml
                            )
                        }
                        composable(AppRoutes.RESOLVERS) {
                            ResolversScreen(
                                state = state,
                                onSelectProfile = viewModel::selectProfile,
                                onAddResolver = viewModel::addResolver,
                                onToggleResolver = viewModel::toggleResolver,
                                onDeleteResolver = viewModel::deleteResolver,
                                onAddPresets = viewModel::addPresetResolvers
                            )
                        }
                        composable(AppRoutes.DIAGNOSTICS) {
                            DiagnosticsScreen(
                                state = state,
                                onRunProbe = viewModel::runSocks5Diagnostics,
                                onRefreshEngines = viewModel::refreshEngineAvailability,
                                onClearLogs = viewModel::clearLogs,
                                onToggleDarkTheme = viewModel::setDarkTheme,
                                onToggleAutoReconnect = viewModel::setAutoReconnect,
                                onToggleVerbose = viewModel::setVerboseDiagnostics
                            )
                        }
                    }
                }
            }
        }
    }
}
