package dev.aura.music

import androidx.compose.runtime.saveable.SaverScope
import dev.aura.music.ui.TabHistory
import dev.aura.music.ui.browsingPageDirection
import org.junit.Assert.*
import org.junit.Test

class TabHistoryTest {
    @Test fun tabsRestoreTheirOwnDetailAndBackStack() {
        val history = TabHistory()
        history.open("Home", "catalogue:artist")
        history.open("Home", "catalogue:album")
        history.select("Library")
        history.open("Library", "playlist:daily")
        val playlist = history.page
        history.select("Search")
        history.open("Search", "catalogue:search-album")
        val search = history.page

        history.select("Library")
        assertEquals(playlist, history.page)
        history.select("Search")
        assertEquals(search, history.page)
        history.select("Home")
        assertEquals("catalogue:album", history.page.route)
        assertEquals("catalogue:album", history.back("Home")?.route)
        assertEquals("catalogue:artist", history.page.route)
    }

    @Test fun reselectionClearsOnlyThatTabsScreensAndSavedRoot() {
        val history = TabHistory()
        val root = history.page
        history.open("Home", "catalogue:album")
        history.open("Search", "catalogue:search")
        val album = history.page
        assertEquals(listOf(root, album), history.reset("Home"))
        assertNull(history.page.route)
        assertNotEquals(root.stateKey, history.page.stateKey)
        history.select("Search")
        assertEquals("catalogue:search", history.page.route)
    }

    @Test fun backPreviewPreservesHistoryAndNavigationDirectionFollowsTheRequestedTabs() {
        val history = TabHistory()
        val home = history.page
        history.select("Library")
        val library = history.page
        assertEquals(-1, browsingPageDirection(home, library))
        assertEquals(1, browsingPageDirection(library, home))
        history.open("Library", "downloads")
        val downloads = history.page
        history.open("Library", "offline-backup")
        val backup = history.page
        assertEquals(downloads, history.previousPage)
        assertEquals(backup, history.page)
        assertEquals(-1, browsingPageDirection(backup, downloads))
        assertEquals(1, browsingPageDirection(downloads, backup))
    }

    @Test fun repeatedRoutesAtDifferentStackDepthsHaveIndependentSavedState() {
        val history = TabHistory()
        history.open("Home", "playlist:shared")
        val shallow = history.page
        history.open("Home", "playlist:other")
        history.open("Home", "playlist:shared")
        assertEquals(shallow.route, history.page.route)
        assertNotEquals(shallow.stateKey, history.page.stateKey)
    }

    @Test fun saveRestorePreservesSelectedTabAndRootIdentity() {
        val history = TabHistory()
        history.reset("Home")
        history.open("Home", "playlist:from-home")
        history.select("Library")
        history.open("Library", "playlist:saved")
        val state = with(TabHistory.Saver) { SaverScope { true }.save(history) }
        val restored = TabHistory.Saver.restore(checkNotNull(state))!!
        assertEquals(history.page, restored.page)
        restored.select("Home")
        history.select("Home")
        assertEquals(history.page, restored.page)
    }
}
