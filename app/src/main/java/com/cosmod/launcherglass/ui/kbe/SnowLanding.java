package com.cosmod.launcherglass.ui.kbe;

final class SnowLanding {
    private SnowLanding() {}

    static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    /** Height of the upper curve relative to the top of a rounded control. */
    static float edgeDepth(float x, float width, float radius) {
        float nearestSide = Math.min(x, width - x);
        float corner = clamp(radius - nearestSide, 0f, radius);
        return radius - (float)Math.sqrt(Math.max(0f, radius * radius - corner * corner));
    }

    static boolean crossed(float previous, float current, float ledge) {
        return previous < ledge && current >= ledge;
    }

    static float smooth(float fraction) {
        float t = clamp(fraction, 0f, 1f);
        return t * t * (3f - 2f * t);
    }
}
