package com.cosmod.launcherglass.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.suqi8.coui.kmp.basic.ToolbarTextButton
import io.github.suqi8.coui.kmp.effect.LocalMaterialBackdrop

/** Text actions use the same toolbar material as the adjacent icon buttons. */
internal class CouiPresetButton(
    context:Context, label:String, backdrop:CouiViewBackdrop, onClick:()->Unit
):CouiComposeControl(context,48) {
    init {
        content {
            CompositionLocalProvider(LocalMaterialBackdrop provides backdrop.provider) {
                Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) {
                    ToolbarTextButton(text=label,onClick=onClick,modifier=Modifier.fillMaxWidth(),
                        material=true,maxWidth=420.dp,insideMargin=PaddingValues(horizontal=8.dp))
                }
            }
        }
    }
}
