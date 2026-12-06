package com.cosmod.launcherglass.diagnostic

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.os.IBinder
import java.io.File

class NativeGraphicsProbe : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val result = runCatching {
            System.loadLibrary("androidx.graphics.path")
            val path = Path().apply {
                moveTo(0f, 0f)
                lineTo(1f, 1f)
            }
            // Compose exposes graphics-path at runtime through an implementation dependency.
            val iterator = Class.forName("androidx.graphics.path.PathIterator")
            val evaluation = Class.forName("androidx.graphics.path.PathIterator\$ConicEvaluation")
            val mode = checkNotNull(evaluation.enumConstants?.firstOrNull())
            val instance = iterator.getConstructor(Path::class.java, evaluation, Float::class.javaPrimitiveType)
                .newInstance(path, mode, .25f) as Iterator<*>
            check(instance.hasNext()) { "PathIterator returned no segments" }
            "OK"
        }.getOrElse { failure ->
            val cause = (failure as? java.lang.reflect.InvocationTargetException)?.targetException ?: failure
            "${cause.javaClass.name}: ${cause.message.orEmpty().take(500)}"
        }
        runCatching { resultFile(this).writeText(result) }
        stopSelf(startId)
        return START_NOT_STICKY
    }

    companion object {
        fun resultFile(context: Context) = File(context.filesDir, "startup-graphics-probe.txt")
        fun result(context: Context): String = runCatching { resultFile(context).readText() }
            .getOrDefault("No result. Run Test app launch and check Android process exits for a graphics probe crash.")
    }
}
