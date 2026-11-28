package com.cosmod.launcherglass.ui

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.StringRes
import com.cosmod.launcherglass.R
import com.google.android.material.color.MaterialColors
import com.google.android.material.R as M
import kotlin.math.roundToInt

internal class CouiPanel(private val activity: Activity) {
    private fun dp(value: Int) = (value * activity.resources.displayMetrics.density).roundToInt()

    fun show(bottom: Boolean = false, content: (Dialog) -> View) {
        val dialog = Dialog(activity)
        dialog.setContentView(CouiCardView(activity).apply {
            radius = dp(28).toFloat()
            cardElevation = 0f
            strokeWidth = 0
            setCardBackgroundColor(MaterialColors.getColor(this, M.attr.colorSurfaceContainer))
            ContinuousOutline.apply(this) { radius }
            addView(content(dialog))
        })
        dialog.show()
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(.38f)
            if (bottom) setGravity(Gravity.BOTTOM)
            setLayout(minOf(dp(408), decorView.resources.displayMetrics.widthPixels - dp(32)).coerceAtLeast(1), -2)
        }
    }

    fun confirm(@StringRes title: Int, @StringRes message: Int, @StringRes accept: Int, action: () -> Unit) {
        show { dialog ->
            LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPaddingRelative(dp(20), dp(20), dp(20), dp(16))
                addView(TextView(context).apply {
                    setText(title)
                    textSize = 20f
                    setTextColor(MaterialColors.getColor(this, M.attr.colorOnSurface))
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    isAccessibilityHeading = true
                })
                addView(TextView(context).apply {
                    setText(message)
                    textSize = 14f
                    setTextColor(MaterialColors.getColor(this, M.attr.colorOnSurfaceVariant))
                }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
                val actions = LinearLayout(context).apply {
                    orientation = if (resources.configuration.fontScale >= 1.3f) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
                    for ((label, emphasis) in listOf(
                        R.string.ui_cancel to CouiActionButton.Emphasis.SECONDARY,
                        accept to CouiActionButton.Emphasis.DESTRUCTIVE
                    )) {
                        addView(CouiActionButton(context, emphasis).apply {
                            setText(label)
                            setOnClickListener {
                                it.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                dialog.dismiss()
                                if (label == accept) action()
                            }
                        }, if (orientation == LinearLayout.VERTICAL) LinearLayout.LayoutParams(-1, -2).apply {
                            if (label == accept) topMargin = dp(8)
                        } else LinearLayout.LayoutParams(0, -2, 1f).apply {
                            if (label == accept) marginStart = dp(8)
                        })
                    }
                }
                addView(actions, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(20) })
            }
        }
    }
}
