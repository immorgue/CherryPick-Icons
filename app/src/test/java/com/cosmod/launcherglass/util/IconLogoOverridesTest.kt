package com.cosmod.launcherglass.util

import org.junit.Assert.assertEquals
import org.junit.Test

class IconLogoOverridesTest {
    @Test fun resettingOneIconPreservesOtherPlacements() {
        val other=IconLogoOverrides.Placement(120,-8,12)
        val saved=IconLogoOverrides.encode(mapOf(
            "com.example.first" to IconLogoOverrides.default,
            "com.example.second" to other
        ))
        assertEquals(mapOf("com.example.second" to other),IconLogoOverrides.read(saved))
    }

    @Test fun invalidEntriesAreIgnoredAndOutOfRangeValuesAreClamped() {
        val stored=listOf("invalid","com.example.broken|x|0|0","com.example.app|999|-99|99")
        assertEquals(mapOf("com.example.app" to IconLogoOverrides.Placement(180,-35,35)),
            IconLogoOverrides.read(stored))
    }
}
