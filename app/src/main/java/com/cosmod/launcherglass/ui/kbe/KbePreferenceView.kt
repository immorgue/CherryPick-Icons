package com.cosmod.launcherglass.ui.kbe

import android.widget.LinearLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import com.cosmod.launcherglass.ui.MainActivity

/** Keeps an existing preference's View position and gate while its row is rendered by COUI. */
internal class KbePreferenceView(private val activity: MainActivity) : LinearLayout(activity) {
    private val available = mutableStateOf(true)

    init { orientation = VERTICAL }

    fun render(row: @Composable (Boolean) -> Unit) {
        val owner = activity.composeBackOwner
        val compose = ComposeView(context)
        compose.setContent {
            CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides owner) {
                row(available.value)
            }
        }
        addView(compose, LayoutParams(-1, -2))
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        available.value = enabled
    }
}

internal fun kbePreference(context: MainActivity, content: @Composable (Boolean) -> Unit): KbePreferenceView =
    KbePreferenceView(context).also { it.render(content) }
