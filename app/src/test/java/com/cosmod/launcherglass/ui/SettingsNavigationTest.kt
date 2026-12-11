package com.cosmod.launcherglass.ui

import org.junit.Assert.*
import org.junit.Test

class SettingsNavigationTest {
    @Test fun backRestoresCategoriesAndTabs() {
        val nav=SettingsNavigation()
        nav.open(SettingsScreen.MODULE);nav.open(SettingsScreen.FOLDERS)
        assertTrue(nav.back());assertEquals(SettingsScreen.MODULE,nav.current)
        nav.open(SettingsScreen.APP);assertTrue(nav.back());assertEquals(SettingsScreen.MODULE,nav.current)
        assertTrue(nav.back());assertEquals(SettingsScreen.HOME,nav.current);assertFalse(nav.back())
    }
    @Test fun recreationRestoresHistoryAndIgnoresInvalidDestinations() {
        val nav=SettingsNavigation();nav.open(SettingsScreen.MODULE);nav.open(SettingsScreen.WALLPAPERS)
        val restored=SettingsNavigation(nav.save()+intArrayOf(999))
        assertEquals(SettingsScreen.WALLPAPERS,restored.current)
        assertTrue(restored.back());assertEquals(SettingsScreen.MODULE,restored.current)
        assertFalse(restored.open(SettingsScreen.MODULE))
    }
    @Test fun positionEditorReturnsToDesktopAfterRecreation() {
        val nav=SettingsNavigation();nav.open(SettingsScreen.MODULE);nav.open(SettingsScreen.DESKTOP);nav.open(SettingsScreen.POSITIONS)
        val restored=SettingsNavigation(nav.save())
        assertEquals(SettingsScreen.POSITIONS,restored.current)
        assertEquals(1,restored.current.tab)
        assertTrue(restored.back());assertEquals(SettingsScreen.DESKTOP,restored.current)
    }

    @Test fun removingCatalogPreservesSavedAppIconScreens() {
        val restored=SettingsNavigation(intArrayOf(0,2,18,19,20))
        assertEquals(SettingsScreen.APP_ICON_EDITOR,restored.current)
        assertTrue(restored.back());assertEquals(SettingsScreen.APP_ICONS,restored.current)
        assertTrue(restored.back());assertEquals(SettingsScreen.APP,restored.current)
        assertArrayEquals(intArrayOf(0,2),restored.save())
    }

    @Test fun slidingThroughTabsOnlyCommitsTheFinalSelection() {
        val nav=SettingsNavigation()
        assertTrue(nav.previewTab(SettingsScreen.MODULE))
        assertEquals(SettingsScreen.MODULE,nav.current)
        assertEquals(SettingsScreen.HOME,SettingsNavigation(nav.save()).current)
        assertTrue(nav.previewTab(SettingsScreen.APP))
        assertFalse(nav.open(SettingsScreen.APP))
        assertTrue(nav.back())
        assertEquals(SettingsScreen.HOME,nav.current)
        assertFalse(nav.back())
    }

    @Test fun returningToTheOriginalTabLeavesHistoryUnchanged() {
        val nav=SettingsNavigation()
        nav.open(SettingsScreen.MODULE)
        nav.previewTab(SettingsScreen.APP)
        assertTrue(nav.previewTab(SettingsScreen.MODULE))
        assertFalse(nav.open(SettingsScreen.MODULE))
        assertTrue(nav.back())
        assertEquals(SettingsScreen.HOME,nav.current)
    }
}
