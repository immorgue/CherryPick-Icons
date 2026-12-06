package com.cosmod.launcherglass.diagnostic

import android.app.Application
import android.content.Context
import com.cosmod.launcherglass.util.StartupTrace

class DiagnosticApplication : Application() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        if (getProcessName() == base.packageName) {
            StartupTrace.installCrashHandler(base)
            StartupTrace.mark(base, "Application attached")
        }
    }
}
