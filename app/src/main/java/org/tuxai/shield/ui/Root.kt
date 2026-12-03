package org.tuxai.shield.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.tuxai.shield.ShieldViewModel
import org.tuxai.shield.vpn.ProtectionState
import org.tuxai.shield.vpn.VpnState

private enum class Route { Home, Settings, Privacy, Adb, Diagnostics, Blocklist, AppWhitelist }

@Composable
fun ShieldRoot(viewModel: ShieldViewModel, onToggle: () -> Unit) {
    val state by VpnState.state.collectAsStateWithLifecycle()
    val blocked by VpnState.blocked.collectAsStateWithLifecycle()
    val upstreamProblem by VpnState.upstreamProblem.collectAsStateWithLifecycle()
    var routeName by rememberSaveable { mutableStateOf(Route.Home.name) }
    val route = Route.valueOf(routeName)
    BackHandler(enabled = route != Route.Home) { routeName = Route.Home.name }

    val snackbar = remember { SnackbarHostState() }
    val notice = viewModel.notice
    LaunchedEffect(notice) {
        if (notice != null) {
            snackbar.showSnackbar(notice)
            viewModel.clearNotice()
        }
    }

    Box(Modifier.fillMaxSize()) {
        when (route) {
            Route.Home -> {
                val activeTier = (state as? ProtectionState.Running)?.tier ?: viewModel.settings.tier
                HomeScreen(
                    state = state,
                    activeTier = activeTier,
                    blockedCount = blocked,
                    upstreamProblem = upstreamProblem,
                    viewModel = viewModel,
                    onToggle = onToggle,
                    onOpenSettings = { routeName = Route.Settings.name },
                    onOpenPrivacy = { routeName = Route.Privacy.name },
                )
            }

            Route.Settings -> SettingsScreen(
                viewModel = viewModel,
                onBack = { routeName = Route.Home.name },
                onOpenAdb = { routeName = Route.Adb.name },
                onOpenDiagnostics = { routeName = Route.Diagnostics.name },
                onOpenBlocklist = { routeName = Route.Blocklist.name },
                onOpenAppWhitelist = { routeName = Route.AppWhitelist.name },
                onOpenPrivacy = { routeName = Route.Privacy.name },
            )

            Route.Privacy -> PrivacyScreen(onBack = { routeName = Route.Home.name })
            Route.Adb -> AdbScreen(onBack = { routeName = Route.Settings.name })
            Route.Diagnostics -> DiagnosticsScreen(
                viewModel = viewModel,
                onBack = { routeName = Route.Settings.name },
            )
            Route.Blocklist -> BlocklistScreen(
                viewModel = viewModel,
                onBack = { routeName = Route.Settings.name },
            )
            Route.AppWhitelist -> AppWhitelistScreen(
                viewModel = viewModel,
                onBack = { routeName = Route.Settings.name },
            )
        }
        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp),
        )
    }
}
