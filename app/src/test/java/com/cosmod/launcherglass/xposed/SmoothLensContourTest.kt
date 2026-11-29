package com.cosmod.launcherglass.xposed

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmoothLensContourTest {
    @Test fun cornerStartsTangentiallyWithZeroChangeInNormal() {
        fun normalX(x: Float): Float {
            var nx = 0f
            SmoothLensContour.sample(x, -102f, 110f, 110f, 45f) { value, _, _ -> nx = value }
            return nx
        }
        assertEquals(0f, normalX(65f), 0f)
        val first = normalX(65.5f)
        assertTrue(first > 0f)
        assertEquals(4f, normalX(66f) / first, .02f)
    }

    @Test fun bothCornersUseTheSameDiagonalDepthAndOppositeNormals() {
        val fittedRadius = SmoothLensContour.radius(220f, .25f)
        val diagonal = 110f - 220f * .25f * .29289322f
        SmoothLensContour.sample(-diagonal, diagonal, 110f, 110f, fittedRadius) { nx, ny, depth ->
            assertEquals(-.7071f, nx, .001f)
            assertEquals(.7071f, ny, .001f)
            assertEquals(0f, depth, .0001f)
        }
    }

    @Test fun displacementIsMonotoneAndFlatAtTheLip() {
        var previous = 0f
        for (step in 0..1000) {
            val next = SmoothLensContour.shift(step / 1000f)
            assertTrue(next >= previous)
            previous = next
        }
        assertEquals(1f, previous, 0f)
        val left = SmoothLensContour.shift(.85f) - SmoothLensContour.shift(.8499f)
        val right = SmoothLensContour.shift(.8501f) - SmoothLensContour.shift(.85f)
        assertTrue(abs(left - right) < .000002f)
        assertTrue(1f - SmoothLensContour.shift(.9999f) < .000001f)
    }
}
