package org.tuxai.shield

import android.app.Application
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.tuxai.shield.data.BlocklistRealtime
import org.tuxai.shield.data.BlocklistRepository
import org.tuxai.shield.data.ShieldPreferences
import org.tuxai.shield.diagnostics.DiagnosticsBuffer
import org.tuxai.shield.diagnostics.DiagnosticsReporter

class ShieldApp : Application() {
    lateinit var prefs: ShieldPreferences
        private set
    lateinit var repository: BlocklistRepository
        private set
    lateinit var diagnosticsBuffer: DiagnosticsBuffer
        private set
    lateinit var diagnosticsReporter: DiagnosticsReporter
        private set
    lateinit var realtime: BlocklistRealtime
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** 把本次会话的拦截数并入本机累计；异常退出（进程被杀）可能少记，UI 里已写明。 */
    fun persistBlocked(count: Long) {
        if (count <= 0) return
        appScope.launch { prefs.addBlocked(count) }
    }

    override fun onCreate() {
        super.onCreate()
        prefs = ShieldPreferences(this)
        repository = BlocklistRepository(this, prefs)
        diagnosticsBuffer = DiagnosticsBuffer(File(filesDir, "diagnostics.log"))
        diagnosticsReporter = DiagnosticsReporter(this, prefs, diagnosticsBuffer)
        realtime = BlocklistRealtime(repository, prefs, appScope)
        appScope.launch {
            prefs.settings.collect { settings ->
                diagnosticsBuffer.enabled = settings.diagnosticsEnabled
                if (settings.installId.isBlank()) {
                    prefs.setInstallId(UUID.randomUUID().toString())
                }
            }
        }
    }
}
