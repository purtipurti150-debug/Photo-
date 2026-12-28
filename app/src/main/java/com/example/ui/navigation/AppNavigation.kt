package com.example.ui.navigation

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Terminal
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.screens.BuildConfigScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.FirstTimeSetupDialog
import com.example.ui.screens.LogsScreen
import com.example.ui.screens.ProjectsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.StorageScreen
import com.example.ui.state.BuilderUiState
import com.example.ui.state.BuilderViewModel

enum class AppRoute(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    DASHBOARD("dashboard", "डैशबोर्ड", Icons.Rounded.Dashboard, Icons.Outlined.Dashboard),
    PROJECTS("projects", "प्रोजेक्ट्स", Icons.Rounded.FolderZip, Icons.Outlined.FolderZip),
    BUILD("build", "बिल्ड", Icons.Rounded.Build, Icons.Outlined.Build),
    LOGS("logs", "लॉग्स", Icons.Rounded.Terminal, Icons.Outlined.Terminal),
    STORAGE("storage", "स्टोरेज", Icons.Rounded.Storage, Icons.Outlined.Storage),
    SETTINGS("settings", "सेटिंग्स", Icons.Rounded.Settings, Icons.Outlined.Settings)
}

@Composable
fun VijenderBuilderShell(
    state: BuilderUiState,
    viewModel: BuilderViewModel,
    onImportZipClick: () -> Unit,
    onPickKeystoreClick: () -> Unit,
    onExportApkClick: (String) -> Unit,
    onExportLogsClick: () -> Unit,
    onExportSetupScriptClick: () -> Unit,
    onExportBuildScriptClick: () -> Unit,
    onCopyText: (String, String) -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onRequestTermuxPermission: () -> Unit,
    onChooseSharedWorkspace: () -> Unit
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: AppRoute.DASHBOARD.route
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.transient.snackbarMessage) {
        val msg = state.transient.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeMessage()
    }

    fun navigateTo(route: AppRoute) {
        navController.navigate(route.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        windowInsets = WindowInsets.navigationBars,
                        containerColor = MaterialTheme.colorScheme.surfaceContainer
                    ) {
                        AppRoute.entries.forEach { item ->
                            val selected = currentRoute == item.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTo(item) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.label
                                    )
                                },
                                label = {
                                    Text(
                                        text = item.label,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                alwaysShowLabel = false,
                                modifier = Modifier.testTag("nav_${item.route}")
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
                        containerColor = MaterialTheme.colorScheme.surfaceContainer
                    ) {
                        AppRoute.entries.forEach { item ->
                            val selected = currentRoute == item.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTo(item) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.label
                                    )
                                },
                                label = { Text(item.label, maxLines = 1) },
                                modifier = Modifier.testTag("rail_${item.route}")
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = AppRoute.DASHBOARD.route,
                    modifier = Modifier.weight(1f)
                ) {
                    composable(AppRoute.DASHBOARD.route) {
                        DashboardScreen(
                            state = state,
                            onImportZipClick = onImportZipClick,
                            onOpenSetupGuide = { viewModel.openOnboarding() },
                            onOpenProjects = { navigateTo(AppRoute.PROJECTS) },
                            onOpenLogsForJob = { jobId ->
                                viewModel.selectLogJob(jobId)
                                navigateTo(AppRoute.LOGS)
                            },
                            onCancelActiveBuild = { viewModel.cancelActiveBuild() },
                            onExportApkClick = onExportApkClick,
                            onOpenStorage = { navigateTo(AppRoute.STORAGE) },
                            onOpenSettings = { navigateTo(AppRoute.SETTINGS) }
                        )
                    }
                    composable(AppRoute.PROJECTS.route) {
                        ProjectsScreen(
                            state = state,
                            decodeWarnings = viewModel::decodeWarnings,
                            decodeStrings = viewModel::decodeStrings,
                            onImportZipClick = onImportZipClick,
                            onCancelImport = { viewModel.cancelImport() },
                            onSelectForBuild = { projectId ->
                                viewModel.selectProject(projectId)
                                navigateTo(AppRoute.BUILD)
                            },
                            onReinspect = { viewModel.reinspectProject(it) },
                            onDelete = { viewModel.deleteProject(it) }
                        )
                    }
                    composable(AppRoute.BUILD.route) {
                        BuildConfigScreen(
                            state = state,
                            gradleCommandPreview = viewModel.gradleCommandPreview(),
                            decodeWarnings = viewModel::decodeWarnings,
                            onImportZipClick = onImportZipClick,
                            onSelectProject = { viewModel.selectProject(it) },
                            onSetBuildType = { viewModel.setBuildType(it) },
                            onSetFlavor = { viewModel.setFlavor(it) },
                            onSetOfflineMode = { viewModel.setOfflineMode(it) },
                            onSetLowRam = { viewModel.setLowRamProfile(it) },
                            onPickKeystore = onPickKeystoreClick,
                            onSetSigningAlias = { viewModel.setSigningAlias(it) },
                            onSetStorePassword = { viewModel.setSigningStorePassword(it) },
                            onSetKeyPassword = { viewModel.setSigningKeyPassword(it) },
                            onSetConsent = { viewModel.setUserConsent(it) },
                            onCopyCommand = { cmd -> onCopyText(cmd, "Gradle कमांड कॉपी हो गई") },
                            onExportBuildScript = onExportBuildScriptClick,
                            onStartBuild = {
                                viewModel.startBuild { _ ->
                                    navigateTo(AppRoute.LOGS)
                                }
                            },
                            onCancelBuild = { viewModel.cancelActiveBuild() }
                        )
                    }
                    composable(AppRoute.LOGS.route) {
                        LogsScreen(
                            state = state,
                            onSelectJob = { viewModel.selectLogJob(it) },
                            onSetFilter = { viewModel.setLogFilter(it) },
                            onCopyLogs = { text -> onCopyText(text, "Build logs कॉपी हो गए") },
                            onExportLogs = onExportLogsClick
                        )
                    }
                    composable(AppRoute.STORAGE.route) {
                        StorageScreen(
                            state = state,
                            onRefresh = { viewModel.forceRefreshStats() },
                            onCleanTempFiles = { viewModel.cleanTemporaryFiles() }
                        )
                    }
                    composable(AppRoute.SETTINGS.route) {
                        SettingsScreen(
                            state = state,
                            onSavePreferences = { viewModel.updatePreferences(it) },
                            onOpenSetupGuide = { viewModel.openOnboarding() },
                            onCopySetupScript = {
                                onCopyText(viewModel.setupScriptPreview(), "Setup script कॉपी हो गई")
                            },
                            onExportSetupScript = onExportSetupScriptClick,
                            onRequestNotificationPermission = onRequestNotificationPermission,
                            onRequestTermuxPermission = onRequestTermuxPermission,
                            onChooseSharedWorkspace = onChooseSharedWorkspace,
                            onCheckTermuxSetup = { viewModel.checkTermuxExternalApps() }
                        )
                    }
                }
            }
        }
    }

    if (state.transient.showOnboarding) {
        FirstTimeSetupDialog(
            termuxInstalled = state.transient.deviceMetrics?.termuxInstalled == true,
            onCopySetupScript = {
                onCopyText(viewModel.setupScriptPreview(), "Setup script कॉपी हो गई")
            },
            onExportSetupScript = onExportSetupScriptClick,
            onDismissAndContinue = { viewModel.dismissOnboarding(markCompleted = true) },
            onOpenSettings = {
                viewModel.dismissOnboarding(markCompleted = true)
                navigateTo(AppRoute.SETTINGS)
            }
        )
    }
}
