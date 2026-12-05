package com.cosmod.launcherglass.util;

import android.app.Activity;
import android.util.Log;
import com.cosmod.launcherglass.bridge.HookCallback;
import com.cosmod.launcherglass.bridge.HookReflection;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;

/**
 * Keeps a folder's background blur through an app's open and close.
 *
 * AppWindowTilt rewrites OplusDepthController.setBlur for the first 80 ms of
 * an app transition to min(native, smooth(progress)), so the workspace blur
 * behind an opening app grows with the window instead of snapping in. Behind an
 * OPEN FOLDER the native blur is already 1 and has to stay 1, but the clamp
 * still started it at 0: the folder's frosted backdrop vanished as the app
 * launched from it, and again when the app was minimised back into the folder.
 * FlyingIconPose.workspaceBlur asks keep() first and passes the native value
 * through while a folder is open.
 */
public final class FolderBlurKeep {
    private static final String TAG = "CherryFolderBlur";
    private static volatile WeakReference<Activity> launcher = new WeakReference<>(null);
    private static Method getOpenFolder;

    private FolderBlurKeep() {}

    public static void install(ClassLoader cl) {
        try {
            final Class<?> base = Class.forName("com.android.launcher3.BaseQuickstepLauncher", false, cl);
            Class<?> afv = Class.forName("com.android.launcher3.AbstractFloatingView", false, cl);
            for (Method m : afv.getDeclaredMethods()) {
                if (m.getName().equals("getOpenFolder") && m.getParameterTypes().length == 1) {
                    m.setAccessible(true);
                    getOpenFolder = m;
                    break;
                }
            }
            // The moment a folder starts closing. OplusFolder overrides handleClose, so both
            // declarations are hooked; whichever runs stamps the same time.
            HookCallback closing = new HookCallback() {
                @Override protected void beforeHookedMethod(MethodHookParam p) {
                    closeNs = System.nanoTime();
                }
            };
            for (String name : new String[] {"com.android.launcher3.folder.Folder", "com.android.launcher3.folder.OplusFolder"}) {
                try {
                    HookReflection.findAndHookMethod(Class.forName(name, false, cl), "handleClose", boolean.class, closing);
                } catch (Throwable ignored) {
                }
            }
            HookReflection.findAndHookMethod(Activity.class, "onResume", new HookCallback() {
                @Override protected void afterHookedMethod(MethodHookParam p) {
                    if (base.isInstance(p.thisObject)) launcher = new WeakReference<>((Activity) p.thisObject);
                }
            });
            // The module installs after the launcher's first onResume.
            try {
                Object app = Class.forName("android.app.ActivityThread").getMethod("currentActivityThread").invoke(null);
                java.lang.reflect.Field f = app.getClass().getDeclaredField("mActivities");
                f.setAccessible(true);
                for (Object rec : ((java.util.Map<?, ?>) f.get(app)).values()) {
                    java.lang.reflect.Field a = rec.getClass().getDeclaredField("activity");
                    a.setAccessible(true);
                    Object act = a.get(rec);
                    if (base.isInstance(act)) launcher = new WeakReference<>((Activity) act);
                }
            } catch (Throwable ignored) {
            }
            Log.i(TAG, "installed, getOpenFolder " + (getOpenFolder != null) + ", launcher " + (launcher.get() != null));
        } catch (Throwable t) {
            Log.w(TAG, "install failed", t);
        }
    }

    // A folder closed while the app's transition is still running (the user minimises the
    // app, or leaves it while it is still opening, and backs out of the folder) is no longer
    // "open" to getOpenFolder, and the clamp then pulled the blur to 0 for its 80 ms window:
    // the sharp wallpaper flashed for ~65 ms (8 frames on a 120 Hz recording) before the
    // folder's own fade-out took over. Guessing from when keep() last saw the folder open
    // missed the close that lands in the transition's last frames, so the close itself is
    // stamped (handleClose): for 500 ms after it - longer than the folder's ~400 ms blur
    // fade - the native value passes through. A folder seen open earlier in the same run of
    // calls (no gap over 150 ms) keeps it too.
    private static volatile long closeNs;
    private static long lastCallNs;
    private static boolean folderSeen;

    public static boolean keep() {
        Method m = getOpenFolder;
        Activity a = launcher.get();
        if (m == null || a == null) return false;
        long now = System.nanoTime();
        if (now - lastCallNs > 150_000_000L) folderSeen = false;
        lastCallNs = now;
        try {
            if (m.invoke(null, a) != null) folderSeen = true;
        } catch (Throwable t) {
            return false;
        }
        long c = closeNs;
        return folderSeen || (c != 0 && now - c < 500_000_000L);
    }
}
