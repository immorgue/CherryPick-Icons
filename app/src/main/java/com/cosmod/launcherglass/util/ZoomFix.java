package com.cosmod.launcherglass.util;

import android.app.WallpaperManager;
import android.graphics.RectF;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.Choreographer;
import android.view.View;
import android.view.ViewTreeObserver;
import java.util.WeakHashMap;
import com.cosmod.launcherglass.xposed.DockLayer;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;

import com.cosmod.launcherglass.bridge.HookCallback;
import com.cosmod.launcherglass.bridge.HookReflection;
import com.cosmod.launcherglass.xposed.IconGlassHook;

/**
 * ColorOS zooms the wallpaper layer itself (1.0 on Home, 1.2 behind Recents and app
 * transitions): OplusDepthController sends ONE "oplus.wallpaper.animation" command with
 * from/to scale and a critically damped spring, and SystemUI's ImageWallpaper plays it on
 * its own surface. CherryPick samples its own copy of the wallpaper, never sees that
 * transform, so the glass stood still while the wallpaper behind it moved.
 *
 * We intercept the command in the launcher process, replay the same spring
 * (x(t) = 1 - (1 + w t) e^(-w t), w = sqrt(stiffness) - matches the layer scale sampled
 * from SurfaceFlinger on the device), and map every glass source rect through the
 * current scale about the screen centre (pivot 0.5/0.5 in the command).
 */
public final class ZoomFix {
    private static final String TAG = "CherryZoomFix";
    private static final boolean DEBUG = false;
    private static volatile boolean installed;
    private static volatile float from = 1f, to = 1f, cur = 1f;
    private static volatile long startNs;
    private static volatile double omega = 10.0;
    private static volatile long durationNs;   // used when the command is not a spring
    private static volatile boolean spring = true;
    private static volatile boolean animating;
    private static final Handler main = new Handler(Looper.getMainLooper());

    private ZoomFix() {}

    // The dock's glass view redraws only when the dock itself moves, and the launcher's
    // dock animation settles before the wallpaper spring does, so the dock froze early.
    // DockRenderer.draw reports its view here; frames during the zoom invalidate it.
    private static WeakReference<View> dock0, dock1;

    // DockLayer re-reads the hotseat's pose in an OnPreDrawListener, but the launcher moves
    // the hotseat from a pre-draw listener of its own that runs LATER in the same pass, so the
    // plate drew one frame behind the icons. Invisible while the dock slides; at the end of the
    // unlock animation the icons stop and the plate arrives a frame later - a 1 px hop
    // (measured on a screen recording: plate edge stepped 222 -> 221 -> 219.8 exactly one frame
    // after the icons did). An OnDrawListener runs after every pre-draw listener and before the
    // display lists are recorded, so a second sync there lands in the same frame.
    private static final WeakHashMap<View, Boolean> late = new WeakHashMap<>();

    private static void attachLate(View v) {
        if (late.containsKey(v)) return;
        late.put(v, Boolean.TRUE);
        final WeakReference<View> ref = new WeakReference<>(v);
        final ViewTreeObserver vto = v.getViewTreeObserver();
        final ViewTreeObserver.OnDrawListener[] self = new ViewTreeObserver.OnDrawListener[1];
        self[0] = () -> {
            View d = ref.get();
            if (d == null || !d.isAttachedToWindow()) {
                // removing a listener from inside dispatchOnDraw throws: defer it
                main.post(() -> { if (vto.isAlive()) vto.removeOnDrawListener(self[0]); });
                if (d != null) late.remove(d);
                return;
            }
            if (d.getVisibility() != View.VISIBLE || !(d instanceof DockLayer)) return;
            try {
                boolean was = d.isDirty();
                ((DockLayer) d).sync();
                if (DEBUG && !was && d.isDirty()) Log.i(TAG, "late dock sync moved the plate");
                snapshot(d);
            } catch (Throwable ignored) {
            }
        };
        // track() is called from onDraw; add outside of any dispatch
        main.post(() -> { if (vto.isAlive() && ref.get() != null) vto.addOnDrawListener(self[0]); });
    }

    // The unlock animation (keyguardservice.UnlockAnimHelper) moves the hotseat with
    // OplusAsyncAnimatorUtils.setTranslationY, which writes the RenderNode from the RenderThread
    // animator and never runs a UI frame: no pre-draw, no sync, so the plate stood still through
    // the last ~150 ms of the bounce and hopped ~2 px when the end listener finally drew a frame.
    // Mirror those writes: when an ancestor of the dock's owner is moved that way, move the
    // DockLayer's RenderNode by the same delta through the same call, in the same instant.
    // The pose computed at the last sync stays valid because both move together.
    private static final class Snap {
        final View dock;
        final View[] anc;
        final float[] ty0;
        final float base;
        Snap(View dock, View[] anc, float[] ty0, float base) {
            this.dock = dock; this.anc = anc; this.ty0 = ty0; this.base = base;
        }
    }
    private static volatile Snap snap0, snap1;
    private static Field fOwner;
    private static java.lang.reflect.Method asyncTy;
    private static final ThreadLocal<Boolean> mirroring = new ThreadLocal<>();

    private static void snapshot(View d) {
        try {
            if (fOwner == null) {
                Field f = d.getClass().getDeclaredField("owner");
                f.setAccessible(true);
                fOwner = f;
            }
            Object w = fOwner.get(d);
            View owner = w instanceof WeakReference ? (View) ((WeakReference<?>) w).get() : null;
            if (owner == null) return;
            Object stop = d.getParent();
            View[] tmp = new View[8];
            int n = 0;
            for (View a = owner; a != null && a != stop && n < 8; ) {
                tmp[n++] = a;
                Object p = a.getParent();
                a = p instanceof View ? (View) p : null;
            }
            View[] anc = java.util.Arrays.copyOf(tmp, n);
            float[] ty = new float[n];
            for (int i = 0; i < n; i++) ty[i] = anc[i].getTranslationY();
            Snap s = new Snap(d, anc, ty, d.getTranslationY());
            Snap a0 = snap0;
            if (a0 == null || a0.dock == d) snap0 = s;
            else snap1 = s;
        } catch (Throwable ignored) {
        }
    }

    static void onAsyncTranslationY(View v) {
        if (v == null || mirroring.get() != null) return;
        mirror(snap0, v);
        mirror(snap1, v);
    }

    private static void mirror(Snap s, View v) {
        if (s == null || asyncTy == null) return;
        boolean hit = false;
        for (View a : s.anc) if (a == v) { hit = true; break; }
        if (!hit) return;
        float delta = 0f;
        for (int i = 0; i < s.anc.length; i++) delta += s.anc[i].getTranslationY() - s.ty0[i];
        try {
            mirroring.set(Boolean.TRUE);
            asyncTy.invoke(null, s.dock, s.base + delta);
        } catch (Throwable ignored) {
        } finally {
            mirroring.remove();
        }
    }

    public static void track(View v) {
        if (v == null) return;
        attachLate(v);
        View a = dock0 == null ? null : dock0.get();
        if (a == v) return;
        View b = dock1 == null ? null : dock1.get();
        if (b == v) return;
        if (a == null) dock0 = new WeakReference<>(v);
        else dock1 = new WeakReference<>(v);   // the second slot is reused if a third ever shows up
    }

    private static void invalidateDocks() {
        View a = dock0 == null ? null : dock0.get();
        if (a != null && a.isAttachedToWindow()) a.invalidate();
        View b = dock1 == null ? null : dock1.get();
        if (b != null && b.isAttachedToWindow()) b.invalidate();
    }

    /** Glass source rect (screen coordinates) -> what the zoomed wallpaper shows there. */
    public static RectF adjust(RectF r, int screenW, int screenH) {
        if (!installed) install();
        if (r == null) return r;
        float s = scale();

        if (Math.abs(s - 1f) < 1e-4f) return r;
        // Rects arrive in workspace space: page N spans [N*screenW, (N+1)*screenW).
        // The zoom pivots on the centre of the SCREEN, i.e. of the page the rect is on.
        float page = (float) Math.floor(((r.left + r.right) * 0.5f) / screenW);
        float cx = page * screenW + screenW * 0.5f, cy = screenH * 0.5f;
        return new RectF(cx + (r.left - cx) / s, cy + (r.top - cy) / s,
                cx + (r.right - cx) / s, cy + (r.bottom - cy) / s);
    }

    /** True while the wallpaper zoom is moving: samplers refresh every frame meanwhile. */
    public static boolean active() {
        if (mirrorMoving()) return true;
        if (!animating) return false;
        zoomScale();
        return animating;
    }

    // Folders do not zoom the wallpaper at all. The launcher blurs a MIRROR of it behind the
    // open folder (OplusDepthController.setBlur -> OplusBlurParam.setMirrorParams), shrunk to
    // mMirrorScale (0.92 open), and on close the mirror grows back to 1.0 while its blur fades
    // out - that is the "wallpaper moving" after a folder closes, and the glass, sampling the
    // plain wallpaper, did not follow. setBlur is the only place the mirror reaches the
    // screen, so we read the scale there, after the call, and treat it as visible only while
    // the blur is above zero (at zero setBlur itself has mapped it back to 1).
    private static volatile float mirror = 1f;
    private static volatile long mirrorChangedNs;
    private static Field fMirror;

    public static float scale() {
        float z = zoomScale();
        float m = mirror;
        return m == 1f ? z : z * m;
    }

    private static boolean mirrorMoving() {
        return mirror != 1f && System.nanoTime() - mirrorChangedNs < 80_000_000L;
    }

    static void onBlur(Object ctl, float b) {
        if (ctl == null || fMirror == null) return;
        try {
            float m = b > 0f ? fMirror.getFloat(ctl) : 1f;
            if (!(m > 0.5f && m < 1.5f)) m = 1f;
            if (m != mirror) {
                boolean wasIdle = !mirrorMoving();
                mirror = m;
                mirrorChangedNs = System.nanoTime();
                if (DEBUG) Log.i(TAG, "mirror " + m + " blur " + b);
                if (wasIdle || m == 1f) kick();
            }
        } catch (Throwable ignored) {
        }
    }

    private static float zoomScale() {
        if (!animating) return cur;
        double t = (System.nanoTime() - startNs) / 1e9;
        if (t < 0) t = 0;
        double p;
        if (spring) {
            // Fitted against SurfaceFlinger's wallpaper layer, sampled every ~35 ms through a
            // Recents exit (stiffness 40, duration 900): ColorOS runs the critically damped
            // spring a little stiffer than sqrt(k) and NORMALISES it to land exactly at
            // `duration`. RMS error 0.0011 of scale (~1 px at the dock). The plain spring
            // was still 1.3% zoomed when the wallpaper had stopped and crept on for another
            // half second, which showed most on the dock, the farthest glass from the pivot.
            double d = durationNs > 0 ? durationNs / 1e9 : 0;
            if (d > 0) {
                if (t >= d) {
                    p = 1.0;
                } else {
                    p = springAt(t) / springAt(d);
                }
            } else {
                p = springAt(t);
            }
        } else {
            p = durationNs <= 0 ? 1.0 : Math.min(1.0, (System.nanoTime() - startNs) / (double) durationNs);
            p = 1.0 - Math.pow(1.0 - p, 3);          // decelerate, like ColorOS' default curve
        }
        if (p >= 0.9995) {
            animating = false;
            cur = to;
            return to;
        }
        float v = (float) (from + (to - from) * p);
        cur = v;
        return v;
    }

    private static double springAt(double t) {
        return 1.0 - (1.0 + omega * t) * Math.exp(-omega * t);
    }

    private static synchronized void install() {
        if (installed) return;
        installed = true;
        try {
            HookReflection.findAndHookMethod(WallpaperManager.class, "sendWallpaperCommand",
                    IBinder.class, String.class, int.class, int.class, int.class, Bundle.class,
                    new HookCallback() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam p) {
                            try {
                                onCommand((String) p.args[1], (Bundle) p.args[5]);
                            } catch (Throwable t) {
                                Log.w(TAG, "command parse failed", t);
                            }
                        }
                    });
            try {
                // The thread's context loader is LoadedApk's WarningContextClassLoader, which cannot
                // see the launcher's classes; the Application's loader can.
                Object app = Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null);
                ClassLoader cl = ((android.content.Context) app).getClassLoader();
                Class<?> dc = Class.forName("com.android.launcher3.uioverrides.states.OplusDepthController", false, cl);
                Field m = dc.getDeclaredField("mMirrorScale");
                m.setAccessible(true);
                fMirror = m;
                UnlockAnimCut.install(cl);
                FolderBlurKeep.install(cl);
                HookReflection.findAndHookMethod(dc, "setBlur", float.class, boolean.class,
                        new HookCallback() {
                            @Override
                            protected void afterHookedMethod(MethodHookParam p) {
                                onBlur(p.thisObject, (Float) p.args[0]);
                            }
                        });
            } catch (Throwable t) {
                Log.w(TAG, "mirror hook failed", t);
            }
            try {
                Class<?> au = Class.forName("com.oplus.animation.OplusAsyncAnimatorUtils");
                java.lang.reflect.Method m = au.getMethod("setTranslationY", View.class, float.class);
                asyncTy = m;
                HookReflection.findAndHookMethod(au, "setTranslationY", View.class, float.class,
                        new HookCallback() {
                            @Override
                            protected void afterHookedMethod(MethodHookParam p) {
                                onAsyncTranslationY((View) p.args[0]);
                            }
                        });
            } catch (Throwable t) {
                Log.w(TAG, "async hook failed", t);
            }
            KeepDisplayLists.install();
            RenderEffectCache.install();
            Log.i(TAG, "installed");
        } catch (Throwable t) {
            Log.w(TAG, "install failed", t);
        }
    }

    static void onCommand(String command, Bundle b) {
        if (DEBUG) Log.i(TAG, "cmd " + command + " " + (b == null ? "null" : (b.keySet().size() + " " + b)));
        if (b == null || !b.containsKey("scale_to_x")) return;
        if (command != null && !command.startsWith("oplus.wallpaper")) return;
        float current = zoomScale();
        float target = b.getFloat("scale_to_x", 1f);
        String action = b.getString("action", "");
        int duration = b.getInt("duration", 0);
        boolean jump = "move_animation".equals(action) || duration <= 1;
        if (jump) {
            animating = false;
            cur = to = target;
            from = target;
            kick();
            return;
        }
        float start = (b.getBoolean("noStartScale", false) || animating)
                ? current : b.getFloat("scale_from_x", current);
        from = start;
        to = target;
        spring = "spring_interpolator".equals(b.getString("interpolator_type", ""));
        double k = b.getDouble("spring_stiffness", 100.0);
        // The "stiffness" in the command is not the physical one: fitted per command on the
        // device, omega = 1.1*sqrt(k) at k=40 (Recents/app exit, 900 ms) and 1.5*sqrt(k) at
        // k=100 (Recents enter, 650 ms), RMS 0.0011 / 0.0009 of scale. Linear in between.
        double kk = k > 0 ? k : 100.0;
        double f = Math.max(1.0, Math.min(1.8, 1.1 + (kk - 40.0) * (0.4 / 60.0)));
        omega = f * Math.sqrt(kk);
        durationNs = duration * 1_000_000L;
        startNs = System.nanoTime();
        cur = start;
        animating = Math.abs(target - start) > 1e-4f;
        kick();
    }

    private static final Choreographer.FrameCallback frame = new Choreographer.FrameCallback() {
        private int tail;
        @Override
        public void doFrame(long frameTimeNanos) {
            boolean moving = active();
            invalidateDocks();
            try {
                IconGlassHook.INSTANCE.requestLiveFrame();
            } catch (Throwable ignored) {
            }
            if (moving) {
                tail = 2;
                Choreographer.getInstance().postFrameCallback(this);
            } else if (tail-- > 0) {
                Choreographer.getInstance().postFrameCallback(this);   // settle on the final scale
            }
        }
    };

    private static void kick() {
        main.post(() -> {
            Choreographer.getInstance().removeFrameCallback(frame);
            Choreographer.getInstance().postFrameCallback(frame);
        });
    }
}
