package com.cosmod.launcherglass.util;

import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import java.io.BufferedReader;
import java.io.FileReader;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * Turns on hwui's RenderEffect snapshot cache in the launcher process.
 *
 * hwui can keep the filtered image of a layer that carries a RenderEffect and
 * reuse it until the layer's content, the effect or its clip changes
 * (RenderNode::updateSnapshotIfRequired). Without it the effect is run again
 * every time the parent is drawn. AOSP switches the cache off when the GL
 * vendor string is "Qualcomm" (EglManager::initialize; b/193145089, a GL
 * fence wait that hung the system). This phone is an Adreno that renders
 * through Vulkan, so the GL workaround only costs it the cache. The glass puts
 * a RenderEffect on every icon, folder and the dock, and ColorOS draws each
 * workspace page as a layer, so without the cache every moving frame re-ran
 * ~130 glass effects on the GPU.
 *
 * Measured on the phone, page swipes A/B with the flag flipped in place,
 * two rounds: frames over 16.6 ms 28% -> 18%, p90 16-17 -> 13-14 ms,
 * p99 21-22 -> 17-18 ms, GPU p99 13 -> 10-11 ms. Screens identical.
 *
 * The flag is a byte in libhwui's .bss. Its address is not hard-coded: it is
 * decoded from the exported setter android::unirender::setEnableRenderEffectCache(bool),
 * which is exactly `adrp xN, page; strb w0, [xN, #off]; ret`. Any other shape
 * (a different libhwui) and nothing is written. The byte is written through
 * /proc/self/mem, the process's own memory, and only if it reads 0 or 1.
 * Re-applied on every screen-on in case EGL initialises later and resets it.
 */
public final class RenderEffectCache {
    private static final String TAG = "CherryRenderCache";
    private static final String SYM = "_ZN7android9unirender26setEnableRenderEffectCacheEb";
    private static long flagAddr = -1; // runtime address, 0 = unsupported
    private static boolean receiver;

    private RenderEffectCache() {}

    public static void install() {
        final Handler h = new Handler(Looper.getMainLooper());
        h.postDelayed(new Runnable() {
            @Override public void run() {
                apply("start");
                registerScreenOn();
            }
        }, 1500);
    }

    private static void registerScreenOn() {
        if (receiver) return;
        try {
            Object app = Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null);
            if (!(app instanceof Application)) return;
            ((Context) app).registerReceiver(new BroadcastReceiver() {
                @Override public void onReceive(Context c, Intent i) { apply("screen on"); }
            }, new IntentFilter(Intent.ACTION_SCREEN_ON));
            receiver = true;
        } catch (Throwable t) {
            Log.w(TAG, "screen-on receiver failed", t);
        }
    }

    static synchronized void apply(String why) {
        try {
            if (flagAddr == 0) return;
            if (flagAddr < 0) flagAddr = locate();
            if (flagAddr == 0) return;
            int v = peek(flagAddr);
            if (v == 1) return;
            if (v != 0) { Log.w(TAG, "unexpected flag value " + v + ", leaving it"); flagAddr = 0; return; }
            poke(flagAddr, (byte) 1);
            Log.i(TAG, "render effect cache on (" + why + "), now " + peek(flagAddr));
        } catch (Throwable t) {
            flagAddr = 0;
            Log.w(TAG, "could not enable render effect cache", t);
        }
    }

    private static Object unsafe;
    private static java.lang.reflect.Method getB, putB;

    private static void unsafeInit() throws Exception {
        if (unsafe != null) return;
        Class<?> c = Class.forName("sun.misc.Unsafe");
        java.lang.reflect.Field f = c.getDeclaredField("theUnsafe");
        f.setAccessible(true);
        unsafe = f.get(null);
        getB = c.getMethod("getByte", long.class);
        putB = c.getMethod("putByte", long.class, byte.class);
    }

    private static int peek(long a) throws Exception {
        unsafeInit();
        return ((Byte) getB.invoke(unsafe, a)) & 0xff;
    }

    private static void poke(long a, byte v) throws Exception {
        unsafeInit();
        putB.invoke(unsafe, a, v);
    }

    private static long locate() throws Exception {
        String path = null; long base = -1;
        long[][] rw = new long[16][]; int nrw = 0;
        try (BufferedReader r = new BufferedReader(new FileReader("/proc/self/maps"))) {
            String line; boolean afterHwui = false;
            while ((line = r.readLine()) != null) {
                String[] f = line.trim().split("\\s+");
                if (f.length < 5) continue;
                String[] se = f[0].split("-");
                long s = Long.parseUnsignedLong(se[0], 16), e = Long.parseUnsignedLong(se[1], 16);
                boolean hw = f.length >= 6 && f[5].endsWith("/libhwui.so");
                if (hw && path == null && Long.parseLong(f[2], 16) == 0) { path = f[5]; base = s; }
                // libhwui's own writable segments and the .bss right behind them
                if ((hw || (afterHwui && line.endsWith("[anon:.bss]"))) && f[1].startsWith("rw") && nrw < rw.length) rw[nrw++] = new long[]{s, e};
                afterHwui = hw;
            }
        }
        if (path == null) { Log.w(TAG, "libhwui not mapped"); return 0; }
        try (RandomAccessFile so = new RandomAccessFile(path, "r")) {
            long sym = findDynSym(so, SYM);
            if (sym <= 0) { Log.i(TAG, "setter not exported; skipping"); return 0; }
            long fileOff = vaddrToOffset(so, sym);
            if (fileOff < 0) return 0;
            byte[] b = new byte[16];
            so.seek(fileOff); so.readFully(b);
            ByteBuffer bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
            int i = 0; long pc = sym;
            if (bb.getInt(0) == 0xd503245f) { i = 4; pc += 4; } // bti c
            int adrp = bb.getInt(i), strb = bb.getInt(i + 4), ret = bb.getInt(i + 8);
            if ((adrp & 0x9f000000) != 0x90000000 || (strb & 0xffc00000) != 0x39000000 || ret != 0xd65f03c0) {
                Log.i(TAG, "setter has an unexpected shape; skipping");
                return 0;
            }
            int rd = adrp & 0x1f;
            if (((strb >> 5) & 0x1f) != rd || (strb & 0x1f) != 0) { Log.i(TAG, "setter registers differ; skipping"); return 0; }
            long imm = ((long) ((adrp >> 5) & 0x7ffff) << 2) | ((adrp >> 29) & 3);
            if ((imm & (1L << 20)) != 0) imm -= (1L << 21);
            long page = (pc & ~0xfffL) + (imm << 12);
            long flag = base + page + ((strb >> 10) & 0xfff);
            for (int k = 0; k < nrw; k++) if (flag >= rw[k][0] && flag < rw[k][1]) return flag;
            Log.w(TAG, "decoded flag outside libhwui's writable memory; skipping");
            return 0;
        }
    }

    private static ByteBuffer read(RandomAccessFile f, long off, int len) throws Exception {
        byte[] b = new byte[len]; f.seek(off); f.readFully(b);
        return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
    }

    private static long vaddrToOffset(RandomAccessFile f, long va) throws Exception {
        ByteBuffer h = read(f, 0, 64);
        long phoff = h.getLong(0x20); int phentsize = h.getShort(0x36) & 0xffff, phnum = h.getShort(0x38) & 0xffff;
        for (int i = 0; i < phnum; i++) {
            ByteBuffer p = read(f, phoff + (long) i * phentsize, 56);
            if (p.getInt(0) != 1) continue;
            long off = p.getLong(8), vaddr = p.getLong(16), filesz = p.getLong(32);
            if (i == 0 && vaddr != 0) return -1;
            if (va >= vaddr && va < vaddr + filesz) return va - vaddr + off;
        }
        return -1;
    }

    private static long findDynSym(RandomAccessFile f, String name) throws Exception {
        ByteBuffer h = read(f, 0, 64);
        if (h.getInt(0) != 0x464c457f || h.get(4) != 2) return 0;
        long shoff = h.getLong(0x28); int shentsize = h.getShort(0x3a) & 0xffff, shnum = h.getShort(0x3c) & 0xffff;
        for (int i = 0; i < shnum; i++) {
            ByteBuffer s = read(f, shoff + (long) i * shentsize, 64);
            if (s.getInt(4) != 11) continue; // SHT_DYNSYM
            long off = s.getLong(24), size = s.getLong(32), ent = s.getLong(56);
            int link = s.getInt(40);
            ByteBuffer str = read(f, shoff + (long) link * shentsize, 64);
            long stroff = str.getLong(24), strsize = str.getLong(32);
            byte[] strtab = new byte[(int) strsize]; f.seek(stroff); f.readFully(strtab);
            byte[] want = name.getBytes(StandardCharsets.US_ASCII);
            byte[] syms = new byte[(int) size]; f.seek(off); f.readFully(syms);
            ByteBuffer sb = ByteBuffer.wrap(syms).order(ByteOrder.LITTLE_ENDIAN);
            for (long p = 0; p + ent <= size; p += ent) {
                int nm = sb.getInt((int) p);
                if (nm <= 0 || nm + want.length >= strsize || strtab[nm + want.length] != 0) continue;
                boolean eq = true;
                for (int k = 0; k < want.length; k++) if (strtab[nm + k] != want[k]) { eq = false; break; }
                if (eq) return sb.getLong((int) p + 8);
            }
        }
        return 0;
    }
}
