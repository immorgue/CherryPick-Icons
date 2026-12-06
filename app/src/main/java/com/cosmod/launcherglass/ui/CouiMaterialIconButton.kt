package com.cosmod.launcherglass.ui

import android.content.Context
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.github.suqi8.coui.kmp.basic.IconButton
import io.github.suqi8.coui.kmp.effect.LocalMaterialBackdrop
import io.github.suqi8.coui.kmp.theme.COUITheme
import kotlin.math.roundToInt

/** Uses the catalog's toolbar material while keeping the launcher's original vector assets. */
internal class CouiMaterialIconButton(context: Context, private val ink: Int, private val material: CouiViewBackdrop,
    forceDark:Boolean=true, private val filled:Boolean=false, roundClip:Boolean=false
) : CouiComposeControl(context, 48) {
    private var icon by mutableStateOf<Drawable?>(null)
    private var active by mutableStateOf(true)
    private var toggled by mutableStateOf(false)
    private var description by mutableStateOf("")
    private var status by mutableStateOf("")

    init {
        content(forceDark = forceDark) {
            CompositionLocalProvider(LocalMaterialBackdrop provides material.provider) {
                Box(Modifier.fillMaxSize().then(if (roundClip) Modifier.clip(CircleShape) else Modifier),
                    contentAlignment = Alignment.Center) {
                    IconButton(
                        onClick = { performClick() },
                        enabled = active, material = true, holdDownState = toggled,
                        backgroundColor = if(filled)COUITheme.colorScheme.labelPrimary.copy(alpha=.16f)else Color.Unspecified,
                        minWidth = 40.dp, minHeight = 40.dp,
                        modifier = Modifier.semantics {
                            if (description.isNotEmpty()) contentDescription = description
                            if (status.isNotEmpty()) stateDescription = status
                        }
                    ) {
                        Canvas(Modifier.size(22.dp)) {
                            drawIntoCanvas { canvas ->
                                icon?.let {
                                    it.setBounds(0, 0, size.width.roundToInt(), size.height.roundToInt())
                                    it.alpha = if (active) 255 else 125
                                    it.draw(canvas.nativeCanvas)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    fun setImageDrawable(drawable: Drawable?) { icon = drawable?.mutate()?.apply { setTint(ink) } }
    override fun setEnabled(enabled: Boolean) { super.setEnabled(enabled); active = enabled }
    override fun setSelected(value: Boolean) { super.setSelected(value); toggled = value }
    override fun setContentDescription(value: CharSequence?) { description = value?.toString().orEmpty() }
    override fun setStateDescription(value: CharSequence?) { status = value?.toString().orEmpty() }
}
