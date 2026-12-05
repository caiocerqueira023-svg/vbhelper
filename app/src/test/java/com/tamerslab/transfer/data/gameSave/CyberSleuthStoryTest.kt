package com.tamerslab.transfer.data.gameSave

import com.tamerslab.gamesave.ObservedDigimon
import com.tamerslab.gamesave.SaveContainer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The Complete Edition save contains both story rosters; the workspace must scope them apart. */
class CyberSleuthStoryTest {
    private fun record(key: String, species: Long = 50) = ObservedDigimon(
        recordKey = key,
        container = SaveContainer.PARTY,
        position = 1,
        nativeSpeciesId = species,
        storedName = "Agumon",
        level = 10,
        personalityId = 1,
        identityCandidate = 1,
        nativeParameters = null,
    )

    @Test fun nativeRecordKeysCarryTheirStory() {
        assertEquals(CyberSleuthStory.CYBER_SLEUTH, CyberSleuthStory.of(record("cs:party:2")))
        assertEquals(CyberSleuthStory.CYBER_SLEUTH, CyberSleuthStory.of(record("cs:bank:7")))
        assertEquals(CyberSleuthStory.HACKERS_MEMORY, CyberSleuthStory.of(record("hm:party:0")))
        assertEquals(CyberSleuthStory.HACKERS_MEMORY, CyberSleuthStory.of(record("hm:farm:3")))
        assertNull(CyberSleuthStory.of(record("main:4096")))
    }

    @Test fun countsAndDefaultFollowThePopulatedStory() {
        val records = listOf(
            record("cs:party:2"), record("cs:bank:0"), record("hm:party:0"), record("other:0"))
        assertEquals(mapOf(CyberSleuthStory.CYBER_SLEUTH to 2, CyberSleuthStory.HACKERS_MEMORY to 1),
            CyberSleuthStory.counts(records))
        assertEquals(CyberSleuthStory.CYBER_SLEUTH, CyberSleuthStory.default(
            mapOf(CyberSleuthStory.CYBER_SLEUTH to 2, CyberSleuthStory.HACKERS_MEMORY to 1)))
        assertEquals(CyberSleuthStory.CYBER_SLEUTH, CyberSleuthStory.default(emptyMap()))
        assertEquals(CyberSleuthStory.HACKERS_MEMORY, CyberSleuthStory.default(
            mapOf(CyberSleuthStory.CYBER_SLEUTH to 1, CyberSleuthStory.HACKERS_MEMORY to 4)))
    }
}
