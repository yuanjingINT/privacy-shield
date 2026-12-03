package org.tuxai.shield.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.tuxai.shield.ShieldApp

/** 安装结果（PackageInstaller 回调写入），进程内可读，同时落盘供下次启动展示。 */
object UpdateState {
    sealed interface Result {
        data object Installed : Result
        data object Cancelled : Result
        data class Failed(val message: String) : Result
    }

    @Volatile
    var lastResult: Result? = null
}

/**
 * 用 PackageInstaller 会话流式写入 APK 再由系统弹确认框。
 *
 * 没有任何静默安装的可能：系统一定会让用户确认；本类只负责把校验过的字节交给系统。
 */
object UpdateInstaller {
    sealed interface StartResult {
        data object Started : StartResult

        /** 系统设置里还没允许「安装未知应用」，需要引导用户去开。 */
        data object NeedsInstallPermission : StartResult

        data class Failed(val message: String) : StartResult
    }

    suspend fun startInstall(context: Context, apk: File): StartResult = withContext(Dispatchers.IO) {
        try {
            if (!context.packageManager.canRequestPackageInstalls()) {
                return@withContext StartResult.NeedsInstallPermission
            }
            val installer = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            val sessionId = installer.createSession(params)
            installer.openSession(sessionId).use { session ->
                session.openWrite("base.apk", 0, apk.length()).use { output ->
                    apk.inputStream().use { input -> input.copyTo(output) }
                    session.fsync(output)
                }
                val callback = Intent(context, UpdateInstallReceiver::class.java)
                    .putExtra(UpdateInstallReceiver.EXTRA_SESSION, sessionId)
                val pending = PendingIntent.getBroadcast(
                    context,
                    sessionId,
                    callback,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                )
                session.commit(pending.intentSender)
            }
            StartResult.Started
        } catch (error: Exception) {
            StartResult.Failed(error.message ?: "安装会话创建失败")
        }
    }

    /** 引导去系统「安装未知应用」开关；Activity 由系统打开，App 不代劳。 */
    fun openInstallPermissionSettings(context: Context) {
        val intent = Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
            .setData(android.net.Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }
}

class UpdateInstallReceiver : BroadcastReceiver() {
    companion object {
        const val EXTRA_SESSION = "session"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
        val sessionId = intent.getIntExtra(EXTRA_SESSION, -1)

        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            // 系统要求用户确认：把系统给的确认 Intent 拉起来（没有它安装就停在会话里）
            val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
            confirm?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(confirm) }
            return
        }

        val result = when (status) {
            PackageInstaller.STATUS_SUCCESS -> UpdateState.Result.Installed
            PackageInstaller.STATUS_FAILURE_ABORTED -> UpdateState.Result.Cancelled
            else -> UpdateState.Result.Failed(message.ifBlank { "安装失败（status=$status）" })
        }
        UpdateState.lastResult = result
        val app = context.applicationContext as? ShieldApp
        app?.let { shield ->
            val text = when (result) {
                UpdateState.Result.Installed -> "installed"
                UpdateState.Result.Cancelled -> "cancelled"
                is UpdateState.Result.Failed -> "failed:${result.message}"
            }
            kotlinx.coroutines.runBlocking { shield.prefs.setUpdateInstallStatus(text) }
        }
        if (sessionId >= 0) {
            runCatching { context.packageManager.packageInstaller.abandonSession(sessionId) }
        }
    }
}
