package com.tamerslab.pccompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CompanionFolderCacheTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun selectedFoldersSurviveARestartAndDropMissingPaths() {
        val state = temporary.newFolder("state").toPath()
        val first = temporary.newFolder("first").toPath()
        val second = temporary.newFolder("second").toPath()
        CompanionFolderCache.save(state, listOf(first, second))
        assertEquals(listOf(first, second), CompanionFolderCache.load(state))

        val third = temporary.newFolder("third").toPath()
        CompanionFolderCache.save(state, listOf(third))
        assertEquals(listOf(third), CompanionFolderCache.load(state))
    }

    @Test fun missingCacheIsEmpty() {
        val state = temporary.newFolder("empty").toPath()
        assertTrue(CompanionFolderCache.load(state).isEmpty())
    }
}
