package com.cosmod.launcherglass.xposed

/** Preserves the particle position across a freeze and eases the speed when focus changes. */
internal class SnowMotionClock(private val cycle: Float) {
    @Volatile var phase = 0f
        private set
    private var previousFrame = 0L
    private var ramp = 0f
    val isMoving get() = ramp > 0f

    fun advance(frame: Long, active: Boolean) {
        val delta = if (previousFrame == 0L) 0f
            else ((frame - previousFrame) / 1_000_000_000f).coerceIn(0f, .05f)
        previousFrame = frame
        val start = speed(ramp)
        val step = delta / .26f
        ramp = (ramp + if (active) step else -step).coerceIn(0f, 1f)
        phase = (phase + delta * (start + speed(ramp)) / 2f) % cycle
    }

    fun pause(position: Float = phase) {
        phase = position
        previousFrame = 0L
        ramp = 0f
    }

    private fun speed(progress: Float) = progress * progress * (3f - 2f * progress)
}
