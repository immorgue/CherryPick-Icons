package com.cosmod.launcherglass.util;

import android.os.SystemClock;
import android.util.Log;
import com.cosmod.launcherglass.bridge.HookCallback;
import com.cosmod.launcherglass.bridge.HookReflection;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Keeps the launcher's recorded drawing while its window is hidden.
 *
 * When the launcher window stops being visible (screen locked, an app opened
 * full screen) ViewRootImpl.performTraversals calls destroyHardwareResources():
 * View.destroyHardwareResources() on the whole tree plus ThreadedRenderer.destroy(),
 * and the native side (CanvasContext::destroy) discards every RenderNode's
 * display list again. Coming back, every icon, folder and widget had to be
 * recorded from scratch, and the glass module then saw all its wallpaper
 * samples "discarded" and invalidated every icon once more
 * (IconGlassHook.recoverDiscardedIcons). That is the heavy first frame after an
 * unlock: ~12 ms of recording on the main thread, 27-30 ms frames.
 *
 * Here, for the launcher's own window and only when the call comes from
 * performTraversals (a visibility change), the renderer just lets go of the
 * surface: setSurface(null) and disabled, still initialised, display lists and
 * layers kept. The next visible traversal hands it the new surface through
 * initialize()/updateSurface() as usual. Every other path is untouched: a
 * window being removed (doDie / detach), WindowManagerGlobal.trimMemory under
 * memory pressure, high-contrast text toggles.
 */
public final class KeepDisplayLists {
    private static final String TAG = "CherryKeepDL";
    private static Field fTag, fRemoved, fView, fAttach, fRenderer;
    private static Method setEnabled;
    private static int kept;

    private KeepDisplayLists() {}

    private static boolean fromVisibilityTraversal() {
        boolean traversal = false;
        for (StackTraceElement e : new Throwable().getStackTrace()) {
            String m = e.getMethodName();
            if (m.equals("doDie") || m.equals("dispatchDetachedFromWindow") || m.equals("trimMemory") || m.equals("destroyHardwareRenderer")) return false;
            if (m.equals("performTraversals") && e.getClassName().equals("android.view.ViewRootImpl")) traversal = true;
        }
        return traversal;
    }

    public static void install() {
        try {
            final Class<?> vri = Class.forName("android.view.ViewRootImpl");
            final Class<?> tr = Class.forName("android.view.ThreadedRenderer");
            fTag = vri.getDeclaredField("mTag"); fTag.setAccessible(true);
            fRemoved = vri.getDeclaredField("mRemoved"); fRemoved.setAccessible(true);
            fAttach = vri.getDeclaredField("mAttachInfo"); fAttach.setAccessible(true);
            fRenderer = Class.forName("android.view.View$AttachInfo").getDeclaredField("mThreadedRenderer"); fRenderer.setAccessible(true);
            setEnabled = tr.getDeclaredMethod("setEnabled", boolean.class); setEnabled.setAccessible(true);

            // VRI.destroyHardwareResources(): renderer.destroyHardwareResources(mView) + renderer.destroy()
            HookReflection.findAndHookMethod(vri, "destroyHardwareResources", new HookCallback() {
                @Override protected void beforeHookedMethod(MethodHookParam p) {
                    try {
                        Object root = p.thisObject;
                        String tag = String.valueOf(fTag.get(root));
                        if (!tag.endsWith("[Launcher]") || fRemoved.getBoolean(root) || !fromVisibilityTraversal()) return;
                        Object r = fRenderer.get(fAttach.get(root));
                        if (r == null) return;
                        release(r);
                        p.setResult(null);
                        if (kept++ < 5) Log.i(TAG, "kept launcher display lists across hide (" + kept + ")");
                    } catch (Throwable t) {
                        Log.w(TAG, "keep failed, falling back", t);
                    }
                }
            });
            // performTraversals also calls ThreadedRenderer.destroy() directly when the surface goes away.
            // The renderer has no name getter, so this applies to any window of this (launcher) process,
            // still only on the visibility path: a hidden popup keeping its lists is the same trade.
            HookReflection.findAndHookMethod(tr, "destroy", new HookCallback() {
                @Override protected void beforeHookedMethod(MethodHookParam p) {
                    try {
                        if (!fromVisibilityTraversal()) return;
                        release(p.thisObject);
                        p.setResult(null);
                        if (kept++ < 5) Log.i(TAG, "kept launcher renderer across surface loss (" + kept + ")");
                    } catch (Throwable t) {
                        Log.w(TAG, "keep failed, falling back", t);
                    }
                }
            });
            Log.i(TAG, "installed");
        } catch (Throwable t) {
            Log.w(TAG, "install failed", t);
        }
    }

    private static void release(Object r) throws Exception {
        // Drop the surface, keep the context and its display lists.
        Method ss = Class.forName("android.view.ThreadedRenderer").getMethod("setSurface", android.view.Surface.class);
        ss.invoke(r, (Object) null);
        setEnabled.invoke(r, false);
    }
}
