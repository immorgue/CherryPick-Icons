package com.cosmod.launcherglass.util

import android.content.Context
import android.os.Process
import android.util.AtomicFile
import com.cosmod.launcherglass.BuildConfig
import java.io.File

internal object StartupTrace {
    const val TAG = "CherryPickStartup"
    private const val STAGES_FILE = "startup-stages.txt"
    private const val CRASH_FILE = "startup-crash.txt"
    private val stages = ArrayDeque<String>()

    @Synchronized fun mark(context: Context, stage: String) {
        if (!BuildConfig.STARTUP_DIAGNOSTICS) return
        if (stages.size >= 24) stages.removeFirst()
        stages.addLast("${System.currentTimeMillis()} pid=${Process.myPid()} $stage")
        write(context, STAGES_FILE, stages.joinToString("\n"))
    }

    fun installCrashHandler(context: Context) {
        val systemHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, failure ->
            try {
                val stack = java.io.StringWriter()
                failure.printStackTrace(java.io.PrintWriter(stack))
                write(context, CRASH_FILE, "${BuildConfig.VERSION_NAME} · ${System.currentTimeMillis()} · ${thread.name}\n${stack.toString().take(16_000)}")
            } finally {
                systemHandler?.uncaughtException(thread, failure)
            }
        }
    }

    fun read(context: Context): String = buildString {
        for ((name, description) in listOf(STAGES_FILE to "Last main-process startup", CRASH_FILE to "Captured Java crash")) {
            appendLine("=== $description ===")
            appendLine(runCatching {
                AtomicFile(File(context.filesDir, name)).openRead().bufferedReader().use { it.readText() }
            }.getOrDefault("No record"))
        }
    }

    private fun write(context: Context, name: String, value: String) {
        runCatching {
            val file = AtomicFile(File(context.filesDir, name))
            val output = file.startWrite()
            try {
                output.write(value.toByteArray(Charsets.UTF_8))
                file.finishWrite(output)
            } catch (failure: Exception) {
                file.failWrite(output)
                throw failure
            }
        }
    }
}
