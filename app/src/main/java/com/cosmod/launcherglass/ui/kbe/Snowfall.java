package com.cosmod.launcherglass.ui.kbe;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;

public final class Snowfall extends View {
    public interface SurfaceSource {
        void visit(SurfaceVisitor visitor);
    }

    public interface SurfaceVisitor {
        void accept(long id, boolean round, float left, float top, float right, float bottom);
    }

    private static final int RANDOM_FLAKES = 26;
    private static final int GUIDED_FLAKES = 6;
    private static final float SLIDE_DURATION = 1.65f;
    private static final ColorFilter LIGHT_FLAKES = new PorterDuffColorFilter(0xffaaa0a4, PorterDuff.Mode.SRC_IN);
    private static final ColorFilter LIGHT_DEPOSITS = new PorterDuffColorFilter(0xffb3a5a8, PorterDuff.Mode.SRC_IN);

    private final SurfaceSource surfaceSource;
    private final float density;
    private final Random random = new Random(65139L);
    private final Bitmap[] shapes = new Bitmap[6];
    private final Flake[] flakes = new Flake[RANDOM_FLAKES + GUIDED_FLAKES];
    private final Map<Long,Ledge> ledges = new HashMap<>();
    private final List<Ledge> visibleLedges = new ArrayList<>();
    private final SurfaceVisitor collectLedge = this::collectLedge;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF target = new RectF();
    private final int[] windowOrigin = new int[2];
    private boolean running;
    private boolean dark;
    private boolean initialized;
    private long lastFrame;
    private float time;
    private float nextPrune;
    private int frame;
    private int nextTarget;

    public Snowfall(Context context, SurfaceSource surfaceSource) {
        super(context);
        this.surfaceSource = surfaceSource;
        density = getResources().getDisplayMetrics().density;
        for (int i = 0; i < shapes.length; i++) shapes[i] = sprite(random);
        for (int i = 0; i < flakes.length; i++) flakes[i] = new Flake(i % shapes.length);
        setVisibility(INVISIBLE);
    }

    public void update(boolean enabled, boolean darkMode) {
        boolean next = enabled && ValueAnimator.areAnimatorsEnabled();
        boolean changed = dark != darkMode;
        dark = darkMode;
        if (next != running) {
            lastFrame = 0;
            running = next;
            setVisibility(next ? VISIBLE : INVISIBLE);
            changed = true;
        }
        if (next && changed) invalidate();
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        initialized = false;
    }

    @Override protected void onDraw(Canvas canvas) {
        if (!running || getWidth() == 0 || getHeight() == 0) return;
        long now = SystemClock.uptimeMillis();
        float elapsed = lastFrame == 0 ? 0f : Math.min(.072f, (now - lastFrame) / 1000f);
        lastFrame = now;
        time += elapsed;
        updateLedges();
        if (!initialized) {
            for (int i = 0; i < flakes.length; i++) spawn(i, true);
            initialized = true;
        }

        paint.setColorFilter(dark ? null : LIGHT_DEPOSITS);
        for (Ledge ledge : visibleLedges) drawDeposit(canvas, ledge);
        paint.setColorFilter(dark ? null : LIGHT_FLAKES);
        for (int i = 0; i < flakes.length; i++) drawFlake(canvas, i, elapsed);
        postInvalidateDelayed(20);
    }

    private void updateLedges() {
        frame++;
        visibleLedges.clear();
        getLocationInWindow(windowOrigin);
        surfaceSource.visit(collectLedge);
        if (time < nextPrune) return;
        nextPrune = time + 1f;
        Iterator<Ledge> iterator = ledges.values().iterator();
        while (iterator.hasNext()) {
            Ledge ledge = iterator.next();
            if (time - ledge.lastVisible > 18f) iterator.remove();
        }
    }

    private void collectLedge(long id, boolean round, float left, float top, float right, float bottom) {
        left -= windowOrigin[0];
        right -= windowOrigin[0];
        top -= windowOrigin[1];
        bottom -= windowOrigin[1];
        if (right <= 0f || left >= getWidth() || top < 0f || top >= getHeight() ||
                right - left <= density * 12f || bottom <= top) return;
        Ledge ledge = ledges.computeIfAbsent(id, key -> new Ledge(key, round));
        ledge.bounds.set(left, top, right, bottom);
        ledge.lastVisible = time;
        ledge.frameSeen = frame;
        if (time - ledge.slideAt >= SLIDE_DURATION) {
            ledge.puffs.clear();
            ledge.slideAt = Float.POSITIVE_INFINITY;
        }
        visibleLedges.add(ledge);
    }

    private void spawn(int index, boolean initial) {
        Flake flake = flakes[index];
        flake.size = (2.5f + random.nextFloat() * 5.8f) * density;
        flake.speed = (14f + random.nextFloat() * 29f) * density;
        flake.phase = random.nextFloat() * 6.28f;
        flake.opacity = 32 + random.nextInt(74);
        flake.guidedTarget = 0L;
        flake.x = getWidth() * random.nextFloat();
        flake.y = initial ? getHeight() * random.nextFloat() : -flake.size - density * random.nextFloat() * 18f;

        // A few flakes enter near the visible ledges, including narrow toolbar buttons.
        // They still fall and must physically cross the ledge to become part of the snow.
        if (index >= RANDOM_FLAKES && !visibleLedges.isEmpty()) {
            int targetIndex = Math.floorMod(nextTarget++, visibleLedges.size());
            Ledge ledge = visibleLedges.get(targetIndex);
            RectF b = ledge.bounds;
            float left = Math.max(0f, b.left);
            float right = Math.min(getWidth(), b.right);
            float width = right - left;
            float center = left + width * (.27f + random.nextFloat() * .46f);
            if (!ledge.puffs.isEmpty() && time < ledge.slideAt) {
                Puff last = ledge.puffs.get(ledge.puffs.size() - 1);
                center = b.left + b.width() * last.position + (random.nextFloat() - .5f) * 16f * density;
            }
            flake.x = SnowLanding.clamp(center, left + width * .13f, right - width * .13f);
            flake.y = Math.max(-18f * density, b.top - density * (26f + 92f * random.nextFloat()));
            flake.speed = (22f + random.nextFloat() * 25f) * density;
            flake.guidedTarget = ledge.id;
        }
    }

    private void drawFlake(Canvas canvas, int index, float elapsed) {
        Flake flake = flakes[index];
        if (index >= RANDOM_FLAKES && !visibleLedges.isEmpty()) {
            Ledge target = ledges.get(flake.guidedTarget);
            if (target == null || target.frameSeen != frame) spawn(index, false);
        }
        float previous = flake.y;
        flake.y += flake.speed * elapsed;
        float drift = (float)Math.sin(time * .65f + flake.phase) * (index < RANDOM_FLAKES ? 10f : 5f) * density;
        float x = flake.x + drift;
        Ledge landed = null;
        float firstContact = Float.POSITIVE_INFINITY;
        for (Ledge ledge : visibleLedges) {
            RectF b = ledge.bounds;
            float margin = ledge.round ? b.width() * .10f : 5f * density;
            if (time >= ledge.slideAt || x <= b.left + margin || x >= b.right - margin) continue;
            float contact = lip(ledge, x) - flake.size * .32f;
            if (contact < firstContact && SnowLanding.crossed(previous, flake.y, contact)) {
                firstContact = contact;
                landed = ledge;
            }
        }
        if (landed != null) {
            deposit(landed, flake, x);
            spawn(index, false);
            return;
        }
        if (flake.y > getHeight() + flake.size) {
            spawn(index, false);
            return;
        }
        float fade = SnowLanding.clamp(flake.y / (58f * density), 0f, 1f);
        int alpha = Math.round(flake.opacity * fade * (dark ? .93f : .65f));
        drawSprite(canvas, flake.sprite, x, flake.y, flake.size, flake.size, alpha);
    }

    private void deposit(Ledge ledge, Flake flake, float x) {
        float width = ledge.bounds.width();
        float position = (x - ledge.bounds.left) / width;
        float radius = Math.max(3.2f * density, flake.size * 1.06f);
        int overlapping = 0;
        for (Puff puff : ledge.puffs) {
            if (Math.abs(puff.position - position) * width < radius * 2f) overlapping++;
        }
        float pileHeight = Math.min(7f, overlapping * 1.48f) * density;
        ledge.puffs.add(new Puff(position, radius, pileHeight, flake.sprite, time));
        // A landed flake is the only thing that adds mass. The oldest small cap can also
        // slip away if the wall-clock arrival rate stays below the load threshold.
        if (ledge.puffs.size() == 1) ledge.slideAt = time + (ledge.round ? 9f : 15f);
        int capacity = ledge.round ? 4 : 7;
        if (ledge.puffs.size() >= capacity) ledge.slideAt = Math.min(ledge.slideAt, time + .65f);

        float center = 0f;
        for (Puff puff : ledge.puffs) center += puff.position;
        ledge.slideSide = center / ledge.puffs.size() < .5f ? -1f : 1f;
    }

    private void drawDeposit(Canvas canvas, Ledge ledge) {
        if (ledge.puffs.isEmpty()) return;
        float slide = SnowLanding.clamp((time - ledge.slideAt) / SLIDE_DURATION, 0f, 1f);
        float shift = (ledge.round ? 24f : 35f) * density * slide * slide * ledge.slideSide;
        float drop = (ledge.round ? 17f : 26f) * density * SnowLanding.smooth((slide - .24f) / .76f);
        float opacity = 1f - SnowLanding.smooth((slide - .20f) / .80f);
        for (Puff puff : ledge.puffs) {
            float settle = SnowLanding.smooth((time - puff.born) / .46f);
            float x = ledge.bounds.left + puff.position * ledge.bounds.width() + shift;
            float y = lip(ledge, x) - (puff.radius * .30f + puff.pileHeight) * settle + drop;
            float radius = puff.radius * (.72f + .28f * settle);
            int alpha = Math.round((dark ? 163 : 120) * (.68f + .32f * settle) * opacity);
            drawSprite(canvas, puff.sprite, x, y, radius * 1.46f, radius * .75f, alpha);
        }
    }

    private float lip(Ledge ledge, float x) {
        RectF b = ledge.bounds;
        float maxRadius = ledge.round ? 20f * density : 24f * density;
        float radius = Math.min(maxRadius, Math.min(b.width(), b.height()) / 2f);
        return b.top + SnowLanding.edgeDepth(x - b.left, b.width(), radius);
    }

    private void drawSprite(Canvas canvas, int sprite, float x, float y, float rx, float ry, int alpha) {
        if (alpha <= 0) return;
        paint.setAlpha(alpha);
        target.set(x - rx, y - ry, x + rx, y + ry);
        canvas.drawBitmap(shapes[sprite], null, target, paint);
    }

    private static final class Ledge {
        final long id;
        final boolean round;
        final RectF bounds = new RectF();
        final List<Puff> puffs = new ArrayList<>(7);
        float lastVisible;
        int frameSeen;
        float slideAt = Float.POSITIVE_INFINITY;
        float slideSide = 1f;

        Ledge(long id, boolean round) {
            this.id = id;
            this.round = round;
        }
    }

    private static final class Flake {
        final int sprite;
        float x;
        float y;
        float size;
        float speed;
        float phase;
        int opacity;
        long guidedTarget;

        Flake(int sprite) { this.sprite = sprite; }
    }

    private record Puff(float position, float radius, float pileHeight, int sprite, float born) {}

    private static Bitmap sprite(Random random) {
        Bitmap bitmap = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        float x = 23f + random.nextFloat()*3f;
        float y = 23f + random.nextFloat()*3f;
        RadialGradient feather = new RadialGradient(x, y, 22f,
            new int[]{0xfffffff8, 0xeeffffff, 0x77ffffff, Color.TRANSPARENT},
            new float[]{0f, .44f, .75f, 1f}, Shader.TileMode.CLAMP);
        Matrix matrix = new Matrix();
        matrix.setScale(.91f + random.nextFloat()*.17f, .76f + random.nextFloat()*.2f, x, y);
        matrix.postRotate(random.nextFloat()*180f,x,y);
        feather.setLocalMatrix(matrix);
        paint.setShader(feather);
        float pinch = random.nextFloat()*3f;
        Path shape = new Path();
        shape.moveTo(24, 2);
        shape.cubicTo(34, 1+pinch, 46, 11, 45, 22);
        shape.cubicTo(47, 34, 37, 45, 26, 46);
        shape.cubicTo(13, 47, 2+pinch, 39, 2, 26);
        shape.cubicTo(0, 12, 12, 2, 24, 2);
        shape.close();
        canvas.drawPath(shape,paint);
        return bitmap;
    }

}
