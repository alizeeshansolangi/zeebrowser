package com.zeebrowser.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BurnModeTest {
    @Test
    fun burnModeEntriesAndLookupWork() {
        assertEquals(3, BurnMode.entries.size)
        assertEquals(BurnMode.CURRENT_TAB_HISTORY, BurnMode.fromName("CURRENT_TAB_HISTORY"))
        assertEquals(BurnMode.ALL_TABS_AND_HISTORY, BurnMode.fromName("ALL_TABS_AND_HISTORY"))
        assertEquals(BurnMode.FACTORY_CLEAN_SLATE, BurnMode.fromName("FACTORY_CLEAN_SLATE"))
    }

    @Test
    fun unknownOrNullDefaultsToRecommendedAllTabsAndHistory() {
        assertEquals(BurnMode.ALL_TABS_AND_HISTORY, BurnMode.fromName(null))
        assertEquals(BurnMode.ALL_TABS_AND_HISTORY, BurnMode.fromName("INVALID_MODE"))
    }

    @Test
    fun allModesHaveNonBlankMetadata() {
        BurnMode.entries.forEach { mode ->
            assertTrue(mode.displayName.isNotBlank())
            assertTrue(mode.description.isNotBlank())
        }
    }
}
