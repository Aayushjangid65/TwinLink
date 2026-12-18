package com.twinlink.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.twinlink.app.AppContainer
import com.twinlink.app.data.model.DeviceMode
import com.twinlink.app.server.ServerForegroundService
import com.twinlink.app.ui.auth.AuthScreen
import com.twinlink.app.ui.auth.AuthViewModel
import com.twinlink.app.ui.mode.ModeSelectionScreen
import com.twinlink.app.ui.security.AppLockScreen
import com.twinlink.app.ui.security.PinConfirmDialog
import com.twinlink.app.ui.security.SecuritySetupScreen
import com.twinlink.app.ui.server.AccessibilitySetupScreen
import com.twinlink.app.ui.server.ServerDashboardScreen
import com.twinlink.app.ui.server.ServerViewModel
import com.twinlink.app.ui.viewer.ViewerMainScreen
import com.twinlink.app.ui.viewer.ViewerViewModel
import kotlinx.coroutines.launch

private object Routes {
    const val AUTH = "auth"
    const val MODE_SELECT = "mode_select"
    const val SECURITY_SETUP = "security_setup"
    const val APP_LOCK = "app_lock"
    const val SERVER_DASHBOARD = "server_dashboard"
    const val ACCESSIBILITY_SETUP = "accessibility_setup"
    const val VIEWER_MAIN = "viewer_main"
}

@Composable
fun TwinLinkNavHost(container: AppContainer) {
    val navController = rememberNavController()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val currentUser by container.authRepository.authStateFlow
        .collectAsStateWithLifecycle(initialValue = container.authRepository.currentUser)
    val deviceMode by container.userPreferencesRepository.deviceModeFlow
        .collectAsStateWithLifecycle(initialValue = DeviceMode.UNSET)
    val pinHash by container.userPreferencesRepository.appPinHashFlow
        .collectAsStateWithLifecycle(initialValue = null)
    val biometricEnabled by container.userPreferencesRepository.biometricEnabledFlow
        .collectAsStateWithLifecycle(initialValue = false)
    val wrappedSyncKey by container.userPreferencesRepository.wrappedSyncKeyFlow
        .collectAsStateWithLifecycle(initialValue = null)

    var isViewerUnlocked by rememberSaveable { mutableStateOf(false) }

    val needsSyncKey = wrappedSyncKey.isNullOrBlank()
    val needsPinSetup = deviceMode == DeviceMode.VIEWER && pinHash.isNullOrBlank()

    val targetRoute = when {
        currentUser == null -> Routes.AUTH
        deviceMode == DeviceMode.UNSET -> Routes.MODE_SELECT
        needsSyncKey || needsPinSetup -> Routes.SECURITY_SETUP
        deviceMode == DeviceMode.SERVER -> Routes.SERVER_DASHBOARD
        !isViewerUnlocked -> Routes.APP_LOCK
        else -> Routes.VIEWER_MAIN
    }

    LaunchedEffect(targetRoute, deviceMode, currentUser) {
        if (deviceMode == DeviceMode.SERVER && currentUser != null && !needsSyncKey) {
            ServerForegroundService.start(context)
            container.viewerAlertManager.stopMonitoring()
        } else if (deviceMode == DeviceMode.VIEWER && currentUser != null && !needsSyncKey) {
            ServerForegroundService.stop(context)
            container.viewerAlertManager.startMonitoring()
        } else {
            ServerForegroundService.stop(context)
            container.viewerAlertManager.stopMonitoring()
        }

        val currentRoute = navController.currentDestination?.route
        if (currentRoute != targetRoute) {
            navController.navigate(targetRoute) {
                popUpTo(0) { inclusive = true }
                launchSingleTop = true
            }
        }
    }

    NavHost(
        navController = navController,
        startDestination = Routes.AUTH
    ) {
        composable(Routes.AUTH) {
            val vm: AuthViewModel = viewModel(
                factory = AuthViewModel.Factory(container.authRepository)
            )
            AuthScreen(viewModel = vm)
        }

        composable(Routes.MODE_SELECT) {
            ModeSelectionScreen(
                userEmail = currentUser?.email.orEmpty(),
                onSelectMode = { chosen ->
                    scope.launch {
                        container.userPreferencesRepository.setDeviceMode(chosen)
                    }
                },
                onSignOut = {
                    isViewerUnlocked = false
                    container.authRepository.signOut()
                }
            )
        }

        composable(Routes.SECURITY_SETUP) {
            SecuritySetupScreen(
                needsPinSetup = needsPinSetup,
                needsSyncPassphrase = needsSyncKey,
                onCompleteSetup = { pin, enableBio, passphrase ->
                    scope.launch {
                        if (passphrase != null) {
                            container.cryptoManager.configureSyncPassphrase(passphrase)
                        }
                        if (pin != null) {
                            container.userPreferencesRepository.setAppPinHash(
                                container.cryptoManager.hashPin(pin)
                            )
                            container.userPreferencesRepository.setBiometricEnabled(enableBio)
                            isViewerUnlocked = true
                        }
                    }
                }
            )
        }

        composable(Routes.APP_LOCK) {
            AppLockScreen(
                biometricEnabled = biometricEnabled,
                onVerifyPin = { entered ->
                    pinHash != null && container.cryptoManager.hashPin(entered) == pinHash
                },
                onUnlocked = { isViewerUnlocked = true }
            )
        }

        composable(Routes.SERVER_DASHBOARD) {
            val vm: ServerViewModel = viewModel(
                factory = ServerViewModel.Factory(
                    appContext = context,
                    callLogSyncManager = container.callLogSyncManager,
                    smsSyncManager = container.smsSyncManager,
                    statusCollector = container.deviceStatusCollector,
                    repository = container.twinLinkRepository,
                    preferencesRepository = container.userPreferencesRepository,
                    shizukuHotspotManager = container.shizukuHotspotManager,
                    ringPhoneManager = container.ringPhoneManager
                )
            )
            ServerDashboardScreen(
                viewModel = vm,
                onOpenAccessibilitySetup = {
                    navController.navigate(Routes.ACCESSIBILITY_SETUP)
                },
                onSwitchMode = {
                    scope.launch {
                        ServerForegroundService.stop(context)
                        container.userPreferencesRepository.setDeviceMode(DeviceMode.UNSET)
                    }
                },
                onSignOut = {
                    ServerForegroundService.stop(context)
                    container.authRepository.signOut()
                }
            )
        }

        composable(Routes.ACCESSIBILITY_SETUP) {
            AccessibilitySetupScreen(
                onBack = { navController.popBackStack() }
            )
        }

        composable(Routes.VIEWER_MAIN) {
            val vm: ViewerViewModel = viewModel(
                factory = ViewerViewModel.Factory(
                    repository = container.twinLinkRepository,
                    preferencesRepository = container.userPreferencesRepository
                )
            )

            var pendingPinActionTitle by remember { mutableStateOf<String?>(null) }
            var pendingPinAction by remember { mutableStateOf<(() -> Unit)?>(null) }

            ViewerMainScreen(
                viewModel = vm,
                onRequirePinForAction = { title, action ->
                    pendingPinActionTitle = title
                    pendingPinAction = action
                },
                onSwitchMode = {
                    scope.launch {
                        isViewerUnlocked = false
                        container.viewerAlertManager.stopMonitoring()
                        container.userPreferencesRepository.setDeviceMode(DeviceMode.UNSET)
                    }
                },
                onSignOut = {
                    isViewerUnlocked = false
                    container.viewerAlertManager.stopMonitoring()
                    container.authRepository.signOut()
                }
            )

            if (pendingPinActionTitle != null && pendingPinAction != null) {
                PinConfirmDialog(
                    actionTitle = pendingPinActionTitle!!,
                    onVerifyPin = { entered ->
                        pinHash != null && container.cryptoManager.hashPin(entered) == pinHash
                    },
                    onConfirmed = {
                        pendingPinAction?.invoke()
                        pendingPinActionTitle = null
                        pendingPinAction = null
                    },
                    onDismiss = {
                        pendingPinActionTitle = null
                        pendingPinAction = null
                    }
                )
            }
        }
    }
}
