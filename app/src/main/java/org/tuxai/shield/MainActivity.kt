package org.tuxai.shield

import android.Manifest
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import org.tuxai.shield.ui.ShieldRoot
import org.tuxai.shield.ui.theme.ShieldTheme
import org.tuxai.shield.vpn.ProtectionState
import org.tuxai.shield.vpn.VpnState

class MainActivity : ComponentActivity() {
    private val viewModel: ShieldViewModel by viewModels()

    private val prepareLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                viewModel.startProtection()
            } else {
                VpnState.set(ProtectionState.Off)
            }
        }

    private val notificationLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        askNotificationPermission()
        setContent {
            ShieldTheme {
                ShieldRoot(
                    viewModel = viewModel,
                    onToggle = {
                        if (VpnState.state.value is ProtectionState.Running) {
                            viewModel.stopProtection()
                        } else {
                            requestStart()
                        }
                    },
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.onForeground()
    }

    override fun onStop() {
        viewModel.onBackground()
        super.onStop()
    }

    private fun requestStart() {
        val prepare = VpnService.prepare(this)
        if (prepare != null) {
            VpnState.set(ProtectionState.Preparing)
            prepareLauncher.launch(prepare)
        } else {
            viewModel.startProtection()
        }
    }

    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}
