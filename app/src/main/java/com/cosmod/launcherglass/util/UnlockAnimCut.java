package com.cosmod.launcherglass.util;

import android.animation.Animator;
import android.app.Activity;
import android.util.Log;
import android.view.MotionEvent;
import com.cosmod.launcherglass.bridge.HookCallback;
import com.cosmod.launcherglass.bridge.HookReflection;
import android.animation.ValueAnimator;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

/**
 * A touch finishes the unlock fly-in at once, the way iOS lets a gesture take
 * over the home screen's entrance.
 *
 * ColorOS's UnlockAnimHelper flies the icons, dock and page indicator in after
 * an unlock with OplusRenderNodeAnimator.createRtAnimator: RenderThread-side
 * animators that redraw the whole launcher window on their own clock
 * (dispatchFrameCallbacks -> prepareAndDraw), not inside the UI frame. For the
 * ~1 s the fly-in runs, a swipe frame shares the RenderThread with those extra
 * draws: a trace showed 16 frames over budget in the first second after an
 * unlock (RenderThread running 7-13 ms of an 8.3 ms vsync) and none after, and
 * a screen recording showed the page standing still on every third refresh
 * during exactly that second. Lowering the frame rate was rejected; cutting
 * the second draw is not a frame-rate change.
 *
 * The set's own cancel() runs its listener, which puts every icon, the dock
 * and the indicator at their resting translation, scale and alpha, so the
 * screen lands where the animation was going.
 *
 * Snapping there in one frame was a visible jump when the touch came early, so
 * the views are put back where the fly-in had them and eased to rest over
 * 120 ms with plain View property setters: those only move RenderNode
 * properties inside the UI frames the swipe draws anyway, so the ease adds no
 * second RenderThread draw (the thing that made the fly-in expensive).
 */
public final class UnlockAnimCut {
    private static final String TAG = "CherryUnlockCut";
    private static WeakReference<Animator> running = new WeakReference<>(null);

    private UnlockAnimCut() {}

    public static void install(ClassLoader cl) {
        try {
            // UnlockAnimHelper.e(...) builds the fly-in set and returns it; OplusWorkspace
            // starts it, so the helper is not on the stack at start(): take the set here.
            Class<?> set = Class.forName("com.android.launcher3.stack.view.edit.StackEditAnimationSet", false, cl);
            Class<?> helper = Class.forName("com.android.keyguardservice.UnlockAnimHelper", false, cl);
            int hooked = 0;
            for (java.lang.reflect.Method m : helper.getDeclaredMethods()) {
                if (m.getReturnType() != set) continue;
                Object[] args = new Object[m.getParameterTypes().length + 1];
                System.arraycopy(m.getParameterTypes(), 0, args, 0, args.length - 1);
                args[args.length - 1] = new HookCallback() {
                    @Override protected void afterHookedMethod(MethodHookParam p) {
                        Object r = p.getResult();
                        if (r instanceof Animator) running = new WeakReference<>((Animator) r);
                    }
                };
                HookReflection.findAndHookMethod(helper, m.getName(), args);
                hooked++;
            }
            Log.i(TAG, "builders hooked: " + hooked);
            HookReflection.findAndHookMethod(Activity.class, "dispatchTouchEvent", MotionEvent.class, new HookCallback() {
                @Override protected void beforeHookedMethod(MethodHookParam p) {
                    if (((MotionEvent) p.args[0]).getActionMasked() != MotionEvent.ACTION_DOWN) return;
                    Animator a = running.get();
                    if (a == null) return;
                    running = new WeakReference<>(null);
                    if (!a.isRunning()) return;
                    settle(a);
                }
            });
            Log.i(TAG, "installed");
        } catch (Throwable t) {
            Log.w(TAG, "install failed", t);
        }
    }

    private static final long SETTLE_MS = 120;

    private static void settle(Animator set) {
        List<View> views = new ArrayList<>();
        try {
            Field lf = null;
            for (Class<?> c = set.getClass(); c != null && lf == null; c = c.getSuperclass()) {
                for (Field f : c.getDeclaredFields()) if (f.getName().equals("mListeners") && f.getType() == ArrayList.class) lf = f;
            }
            if (lf != null) {
                lf.setAccessible(true);
                Object ls = lf.get(set);
                if (ls instanceof ArrayList) {
                    for (Object l : (ArrayList<?>) ls) {
                        if (l == null || !l.getClass().getName().startsWith("com.android.keyguardservice.UnlockAnimHelper")) continue;
                        for (Field f : l.getClass().getDeclaredFields()) {
                            if (!View.class.isAssignableFrom(f.getType())) continue;
                            f.setAccessible(true);
                            View v = (View) f.get(l);
                            if (v == null) continue;
                            if (v.getClass().getName().endsWith("ShortcutAndWidgetContainer") && v instanceof ViewGroup) {
                                ViewGroup g = (ViewGroup) v;
                                for (int k = 0; k < g.getChildCount(); k++) views.add(g.getChildAt(k));
                            } else {
                                views.add(v);
                            }
                        }
                    }
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "collect failed", t);
        }
        int n = views.size();
        final float[][] from = new float[n][];
        for (int k = 0; k < n; k++) from[k] = props(views.get(k));
        set.cancel();
        final List<View> moving = new ArrayList<>();
        final List<float[]> starts = new ArrayList<>();
        final List<float[]> ends = new ArrayList<>();
        for (int k = 0; k < n; k++) {
            View v = views.get(k);
            float[] to = props(v);
            if (far(from[k], to)) {
                moving.add(v);
                starts.add(from[k]);
                ends.add(to);
                apply(v, from[k], to, 0f);
            }
        }
        Log.i(TAG, "unlock fly-in handed to touch, easing " + moving.size() + "/" + n + " views");
        if (moving.isEmpty()) return;
        ValueAnimator va = ValueAnimator.ofFloat(0f, 1f);
        va.setDuration(SETTLE_MS);
        va.setInterpolator(new DecelerateInterpolator(1.5f));
        va.addUpdateListener(an -> {
            float t = (float) an.getAnimatedValue();
            for (int k = 0; k < moving.size(); k++) apply(moving.get(k), starts.get(k), ends.get(k), t);
        });
        va.start();
    }

    private static float[] props(View v) {
        return new float[] {v.getTranslationX(), v.getTranslationY(), v.getScaleX(), v.getScaleY(), v.getAlpha()};
    }

    private static boolean far(float[] a, float[] b) {
        return Math.abs(a[0] - b[0]) > 0.5f || Math.abs(a[1] - b[1]) > 0.5f
                || Math.abs(a[2] - b[2]) > 0.002f || Math.abs(a[3] - b[3]) > 0.002f || Math.abs(a[4] - b[4]) > 0.01f;
    }

    private static void apply(View v, float[] a, float[] b, float t) {
        v.setTranslationX(a[0] + (b[0] - a[0]) * t);
        v.setTranslationY(a[1] + (b[1] - a[1]) * t);
        v.setScaleX(a[2] + (b[2] - a[2]) * t);
        v.setScaleY(a[3] + (b[3] - a[3]) * t);
        v.setAlpha(a[4] + (b[4] - a[4]) * t);
    }
}
