package com.cosmod.launcherglass.diagnostic

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.os.StatFs
import android.system.Os
import android.system.OsConstants
import com.cosmod.launcherglass.BuildConfig
import com.cosmod.launcherglass.util.LsposedScopeStatus
import com.cosmod.launcherglass.util.StartupTrace
import com.cosmod.launcherglass.util.SuUtil
import java.util.Date
import java.util.concurrent.TimeUnit

internal object StartupDiagnostics {
    private val launchers = setOf("com.android.launcher", "com.oppo.launcher", "com.oplus.launcher",
        "com.coloros.launcher", "com.android.launcher3")
    private val managers = listOf("org.lsposed.manager", "io.github.lsposed.manager")
    @Volatile private var lastRootReport: String? = null

    @Suppress("DEPRECATION")
    fun collect(context: Context, checkRoot: Boolean): String = buildString {
        val pm = context.packageManager
        val home = pm.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        val self = pm.getApplicationInfo(context.packageName, 0)
        appendLine("CherryPick startup report")
        appendLine("Build: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) | ${Date()}")
        appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
        appendLine("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), patch ${Build.VERSION.SECURITY_PATCH}")
        appendLine("Firmware: ${Build.DISPLAY}")
        appendLine("Fingerprint: ${Build.FINGERPRINT}")
        appendLine("ABIs: ${Build.SUPPORTED_ABIS.joinToString()}, process ${if (Process.is64Bit()) 64 else 32}-bit")
        appendLine("Page size: ${Os.sysconf(OsConstants._SC_PAGESIZE)} bytes")
        appendLine("Free app storage: ${StatFs(context.filesDir.path).availableBytes / (1024 * 1024)} MiB")
        appendLine("Default HOME: ${home ?: "unknown"}")
        for (name in launchers + listOfNotNull(home) + managers) {
            val pkg = runCatching { pm.getPackageInfo(name, 0) }.getOrNull() ?: continue
            appendLine("$name: ${pkg.versionName} (${pkg.longVersionCode})")
        }
        appendLine("System icon configuration: ${probe {
            val config = android.provider.Settings.System.getString(context.contentResolver, "key_ux_icon_config")
                ?.toLongOrNull()?.takeIf { it != -1L }
            config?.let { "theme id ${(it ushr 4) and 15L}" } ?: "unavailable"
        }}")
        appendLine("Module framework API required: 102")
        appendLine("Module installed at: ${Date(pm.getPackageInfo(context.packageName, 0).lastUpdateTime)}")
        appendLine("App target API: ${self.targetSdkVersion}")
        appendLine("Native graphics path: ${NativeGraphicsProbe.result(context)}")
        appendLine()
        appendLine(StartupTrace.read(context))
        appendLine("=== Android process exits ===")
        appendLine(probe { exits(context) })
        appendLine()
        appendLine("=== Root / LSPosed ===")
        appendLine(probe { "su on PATH: ${hasSuOnPath()}" })
        if (checkRoot) lastRootReport = rootReport(context)
        appendLine(lastRootReport ?: "Root access has not been requested. Use the root check to verify the grant and module scope.")
    }

    private fun exits(context: Context): String {
        val am = context.getSystemService(ActivityManager::class.java)
        val main = context.packageName
        val graphics = "$main:startup_native_probe"
        val entries = am.getHistoricalProcessExitReasons(main, 0, 0)
            .filter { it.processName == main || it.processName == graphics }.take(8)
        return entries.joinToString("\n") { exit ->
            val process = if (exit.processName == main) "main" else "graphics probe"
            "${Date(exit.timestamp)} $process pid=${exit.pid} ${reason(exit.reason)} (${exit.reason}) " +
                "status=${exit.status} rss=${exit.rss} KiB ${exit.description.orEmpty().take(360)}"
        }.ifEmpty { "No retained exits for the main process or graphics probe" }
    }

    private fun reason(value: Int): String = when (value) {
        ApplicationExitInfo.REASON_CRASH -> "Java crash"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "Native crash"
        ApplicationExitInfo.REASON_ANR -> "ANR"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "Initialization failure"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "Low memory"
        ApplicationExitInfo.REASON_SIGNALED -> "Signal"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "User requested stop"
        ApplicationExitInfo.REASON_USER_STOPPED -> "Android user stopped"
        else -> "Process exit"
    }

    private fun hasSuOnPath(): Boolean {
        val process = ProcessBuilder("sh", "-c", "command -v su >/dev/null").start()
        if (process.waitFor(2, TimeUnit.SECONDS)) return process.exitValue() == 0
        process.destroyForcibly()
        return false
    }

    private fun rootReport(context: Context): String = buildString {
        appendLine("Checked at: ${Date()}")
        val root = SuUtil.collect("id -u", 15).trim()
        appendLine("Root uid check: $root")
        if (root != "0") return@buildString
        appendLine(SuUtil.collect("""
            if [ -d /data/adb/lspd ] || [ -d /data/adb/lsposed ]; then
                echo 'LSPosed data directory: present'
            else
                echo 'LSPosed data directory: not found'
            fi
        """.trimIndent(), 4).trim())
        appendLine(probe {
            val scope = LsposedScopeStatus.read(context, timeoutSeconds = 5)
            if (scope == null) "LSPosed scope database unavailable"
            else "LSPosed module enabled: ${scope.enabled}; supported launcher selected: ${scope.launcherSelected}"
        })
        appendLine("Module load records from logcat:")
        appendLine(SuUtil.collect("logcat -b main -d -v brief -s '${StartupTrace.TAG}:I' '*:S' | tail -n 24", 5).trim())
    }

    private inline fun probe(action: () -> String): String =
        runCatching(action).getOrElse { "${it.javaClass.simpleName}: ${it.message.orEmpty().take(500)}" }
}
