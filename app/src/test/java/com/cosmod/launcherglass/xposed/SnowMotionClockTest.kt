package com.cosmod.launcherglass.xposed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SnowMotionClockTest {
    @Test fun resumesAtThePhaseFromTheFlyingIcon() {
        val clock = SnowMotionClock(128f)
        clock.advance(1_000_000_000L, true)
        clock.advance(1_040_000_000L, true)
        clock.pause(7.5f)
        clock.advance(2_000_000_000L, true)
        assertEquals(7.5f, clock.phase, .00001f)
        clock.advance(2_040_000_000L, true)
        assertTrue(clock.phase > 7.5f)
    }

    @Test fun easesBothDirectionsAndResumesAtTheFrozenPosition() {
        val clock = SnowMotionClock(128f)
        val frame = 40_000_000L
        var time = 1_000_000_000L
        fun advance(active: Boolean): Float {
            val before = clock.phase
            time += frame
            clock.advance(time, active)
            return clock.phase - before
        }

        assertEquals(0f, advance(true), .00001f)
        val beginning = advance(true)
        assertTrue(beginning > 0f && beginning < advance(true))
        repeat(7) { advance(true) }
        val braking = advance(false)
        assertTrue(braking > advance(false))
        repeat(7) { advance(false) }
        assertFalse(clock.isMoving)

        clock.pause()
        val frozen = clock.phase
        time += 20_000_000_000L
        advance(true)
        assertEquals(frozen, clock.phase, .00001f)
        assertEquals(beginning, advance(true), .00001f)
    }
}
