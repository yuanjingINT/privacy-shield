package org.tuxai.shield.vpn

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import org.tuxai.shield.data.ProtectionTier

object VpnController {
    fun start(
        context: Context,
        tier: ProtectionTier,
        dohEndpoint: String,
        strictMode: Boolean = false,
    ) {
        VpnState.set(ProtectionState.Preparing)
        val intent = Intent(context, ShieldVpnService::class.java).apply {
            action = ShieldVpnService.ACTION_START
            putExtra(ShieldVpnService.EXTRA_TIER, tier.id)
            putExtra(ShieldVpnService.EXTRA_DOH, dohEndpoint)
            putExtra(ShieldVpnService.EXTRA_STRICT, strictMode)
        }
        try {
            ContextCompat.startForegroundService(context, intent)
        } catch (error: Exception) {
            VpnState.fail(error.message ?: "无法启动防护服务")
        }
    }

    fun stop(context: Context) {
        val intent = Intent(context, ShieldVpnService::class.java).apply {
            action = ShieldVpnService.ACTION_STOP
        }
        try {
            context.startService(intent)
        } catch (error: Exception) {
            VpnState.set(ProtectionState.Off)
        }
    }
}
