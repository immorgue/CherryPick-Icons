package com.cosmod.launcherglass.diagnostic

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.cosmod.launcherglass.R
import java.util.concurrent.Executors

class StartupDiagnosticsActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var reportView: TextView
    private lateinit var shareButton: Button
    private var report = ""
    private var includeRoot = false
    private var generation = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val inset = (16 * resources.displayMetrics.density).toInt()
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(inset, inset, inset, inset)
        }
        setContentView(content)
        content.addView(TextView(this).apply {
            setText(R.string.startup_diagnostics_title)
            textSize = 24f
        })
        content.addView(TextView(this).apply { setText(R.string.startup_diagnostics_instructions) })
        fun addButton(label: Int, action: () -> Unit) = Button(this).apply {
            setText(label)
            setOnClickListener { action() }
            content.addView(this, MATCH_PARENT, WRAP_CONTENT)
        }
        addButton(R.string.startup_diagnostics_test) {
            NativeGraphicsProbe.resultFile(this).delete()
            startService(Intent(this, NativeGraphicsProbe::class.java))
            startActivity(Intent().setClassName(packageName, "$packageName.ui.MainActivity"))
        }
        addButton(R.string.startup_diagnostics_refresh) { refresh() }
        addButton(R.string.startup_diagnostics_root) {
            includeRoot = true
            refresh()
        }
        shareButton = addButton(R.string.startup_diagnostics_share, ::share)
        reportView = TextView(this).apply {
            setTextIsSelectable(true)
            typeface = android.graphics.Typeface.MONOSPACE
            textSize = 12f
        }
        content.addView(ScrollView(this).apply { addView(reportView) },
            LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val request = ++generation
        val root = includeRoot
        includeRoot = false
        shareButton.isEnabled = false
        reportView.setText(R.string.startup_diagnostics_working)
        worker.execute {
            val result = runCatching {
                StartupDiagnostics.collect(applicationContext, root)
            }.getOrElse { "Diagnostic collection failed\n${it.javaClass.name}: ${it.message}" }
            runOnUiThread {
                if (isDestroyed || request != generation) return@runOnUiThread
                report = result
                reportView.text = result
                shareButton.isEnabled = true
            }
        }
    }

    private fun share() {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, report)
        }
        try {
            startActivity(Intent.createChooser(intent, getString(R.string.startup_diagnostics_share)))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.startup_diagnostics_no_share, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
    }
}
