package com.cosmod.launcherglass.xposed

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ValueAnimator
import android.os.Looper
import android.os.Handler
import android.os.SystemClock
import android.view.View
import com.cosmod.launcherglass.bridge.HookCallback
import com.cosmod.launcherglass.bridge.HookReflection
import com.cosmod.launcherglass.util.GlassLogger
import java.lang.ref.WeakReference

/** Observe launcher folder timing without changing its transforms or duration. */
internal object FolderMaterialMotion {
    private var settled: WeakReference<View>? = null
    private var flight: Flight? = null
    private val main = Handler(Looper.getMainLooper())

    private class Flight(val folder: View, val animator: Animator, val opening: Boolean, val from: Float) {
        val started = SystemClock.uptimeMillis()
        val views = ArrayList<WeakReference<View>>()
        val duration = animator.totalDuration.takeIf { it > 0L } ?: 180L
        var intermediateDraws = 0

        fun mix(): Float {
            val elapsed = when (animator) {
                is AnimatorSet -> animator.currentPlayTime
                is ValueAnimator -> animator.currentPlayTime
                else -> SystemClock.uptimeMillis() - started
            }
            val t = (elapsed.toFloat() / duration).coerceIn(0f, 1f)
            val weight = t * t * (3f - 2f * t)
            return from + ((if (opening) 1f else 0f) - from) * weight
        }

        fun invalidate() {
            for (reference in views) reference.get()?.takeIf { it.isShown }?.invalidate()
        }
    }

    fun isSmallIcon(icon: View): Boolean {
        if (!icon.javaClass.name.endsWith("FolderIcon")) return false
        val info = icon.tag ?: NativeIconAccess.field(icon, "mInfo") ?: return false
        val x = (NativeIconAccess.call(info, "getSpanX") ?: NativeIconAccess.field(info, "spanX")) as? Number
        val y = (NativeIconAccess.call(info, "getSpanY") ?: NativeIconAccess.field(info, "spanY")) as? Number
        return x?.toInt() == 1 && y?.toInt() == 1
    }

    fun isSettled(root: View): Boolean {
        val panel = settled?.get() ?: return false
        return panel.isAttachedToWindow && panel.isShown && panel.rootView === root
    }

    fun glassMix(view: View?): Float {
        if (!PrefsHelper.colorOnlySmallFolderIcons || Looper.myLooper() != Looper.getMainLooper()) return 1f
        val active = flight ?: return 1f
        var current = view
        while (current != null) {
            if (current === active.folder) return active.mix().also {
                if (it > 0f && it < 1f) active.intermediateDraws++
            }
            current = current.parent as? View
        }
        return 1f
    }

    fun install(loader: ClassLoader) {
        val folder = HookReflection.findClassIfExists("com.android.launcher3.folder.Folder", loader) ?: return
        ModuleHooks.hookAllMethods(folder, "setState", object : HookCallback() {
            override fun afterHookedMethod(param: MethodHookParam) {
                if (param.hasThrowable()) return
                val panel = param.thisObject as? View ?: return
                if (param.args.singleOrNull() == 2) settled = WeakReference(panel)
                else if (settled?.get() === panel) settled = null
            }
        })
        ModuleHooks.hookAllMethods(folder, "startAnimation", object : HookCallback() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                if (!PrefsHelper.enabled || !PrefsHelper.colorOnlySmallFolderIcons || !ValueAnimator.areAnimatorsEnabled()) return
                val panel = param.thisObject as? View ?: return
                val icon = NativeIconAccess.field(panel, "mFolderIcon") as? View ?: return
                if (!isSmallIcon(icon)) return
                val animator = param.args.singleOrNull() as? Animator ?: return
                if (animator.isStarted) return
                val opening = NativeIconAccess.field(panel, "mIsOpen") == true
                val previous = flight?.takeIf { it.folder === panel }
                val active = Flight(panel, animator, opening, previous?.mix() ?: if (opening) 0f else 1f)
                val children = NativeIconAccess.call(panel, "getIconsInReadingOrder") as? Collection<*>
                children?.filterIsInstance<View>()?.forEach { active.views.add(WeakReference(it)) }
                flight = active
                GlassLogger.animationLimited("FolderMaterial", "mini-material-motion", 30) {
                    "Small-folder material ${if (opening) "opening" else "closing"}, blend duration=${active.duration} ms"
                }
                val frame = object : Runnable {
                    override fun run() {
                        if (flight !== active) return
                        active.invalidate()
                        if (active.mix() != if (opening) 1f else 0f) panel.postOnAnimation(this)
                    }
                }
                animator.addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        // ColorOS iterates its own mutable listener list for render-thread springs.
                        main.post {
                            animation.removeListener(this)
                            if (animation.javaClass.simpleName == "RtSpringAnimatorSet")
                                (NativeIconAccess.field(animation, "listenerList") as? MutableList<*>)?.remove(this)
                            panel.removeCallbacks(frame)
                            if (flight !== active) return@post
                            flight = null
                            active.invalidate()
                            GlassLogger.animationLimited("FolderMaterial", "mini-material-blend", 30) {
                                "Small-folder material ${if (opening) "opening" else "closing"} finished, mixed draws=${active.intermediateDraws}"
                            }
                        }
                    }
                })
                param.setObjectExtra("folderMaterialFlight", active)
                active.invalidate()
                panel.postOnAnimation(frame)
            }

            override fun afterHookedMethod(param: MethodHookParam) {
                val active = param.getObjectExtra("folderMaterialFlight") as? Flight ?: return
                if (flight === active && (param.hasThrowable() || !active.animator.isStarted)) flight = null
            }
        })
    }
}
