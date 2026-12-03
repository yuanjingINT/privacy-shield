package org.tuxai.shield

import android.app.Application
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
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

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        prefs = ShieldPreferences(this)
        repository = BlocklistRepository(this, prefs)
        diagnosticsBuffer = DiagnosticsBuffer(File(filesDir, "diagnostics.log"))
        diagnosticsReporter = DiagnosticsReporter(this, prefs, diagnosticsBuffer)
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
