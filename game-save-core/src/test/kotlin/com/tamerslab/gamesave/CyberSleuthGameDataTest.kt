package com.tamerslab.gamesave

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The shipped Cyber Sleuth stat tables and the recovered created-at-level rule. The expected values
 * below are the stored/displayed stats of real owned Digimon in a retail PC save (see
 * `CyberSleuthRealSaveValidationTest`), so this test pins the extraction to observed game data.
 */
class CyberSleuthGameDataTest {
    @Test fun bundledModTableAddsUltimateDigimonPackIdsWithoutOverridingRetailNames() {
        assertEquals("HeavyLeomon", CyberSleuthGameData.modName(331))
        assertEquals("Devidramon", CyberSleuthGameData.modName(234))
        // These ids are absent from the retail playable-name table; the mod table owns them.
        assertNull(CyberSleuthGameData.name(331))
        assertNull(CyberSleuthGameData.name(234))
        // A retail id/name pair is never replaced by the bundled mod table.
        assertEquals("Agumon", CyberSleuthGameData.name(50))
        assertFalse(CyberSleuthGameData.loadModSpecies().containsKey(50))
        assertEquals(431, CyberSleuthGameData.loadModSpecies().size)
        assertEquals("Rosemon X", CyberSleuthGameData.modName(591))
    }

    @Test fun knownSpeciesExposeRetailBaseAndGrowthParameters() {
        val angewomon = CyberSleuthGameData.species(148)
        assertNotNull(angewomon)
        assertEquals(6, angewomon!!.growthType)
        assertEquals(2, angewomon.expCurve)
        assertEquals(40, angewomon.maxLevel)
        assertEquals(5, angewomon.stage) // Ultimate
        assertEquals(listOf(5000, 10000, 3000, 5000, 12500, 8500), angewomon.base.toList())
        assertNotNull(CyberSleuthGameData.name(148))
    }

    @Test fun createdAtLevelValuesMatchARealRetailSaveRecord() {
        // cs:party0 of the validation save: Angewomon level 17, personality 4, no training.
        val totals = CyberSleuthGameData.createdTotals(148, 17)
        assertNotNull(totals)
        assertEquals(listOf(620, 120, 42, 64, 145, 104), totals!!.toList())
        // Level-1 Wanyamon from the same save.
        assertEquals(listOf(300, 29, 30, 26, 26, 29),
            CyberSleuthGameData.createdTotals(321, 1)!!.toList())
    }

    @Test fun levelsAreCappedToTheSpeciesRetailMaximum() {
        assertEquals(9, CyberSleuthGameData.maxLevel(321))
        assertEquals(9, CyberSleuthGameData.cappedLevel(321, 50))
        assertEquals(40, CyberSleuthGameData.cappedLevel(148, 99))
        // Unknown/modded species has no cap data and is never rejected.
        assertNull(CyberSleuthGameData.maxLevel(424242))
        assertEquals(99, CyberSleuthGameData.cappedLevel(424242, 120))
        assertNull(CyberSleuthGameData.createdTotals(424242, 20))
    }

    @Test fun expThresholdsComeFromTheGamesSevenRankedCurves() {
        assertEquals(5_824L, CyberSleuthGameData.expForLevel(148, 17))
        assertEquals(0L, CyberSleuthGameData.expForLevel(148, 1))
        val level99 = CyberSleuthGameData.expForLevel(905, 99)
        assertNotNull(level99)
        assertTrue(level99!! >= 1_000_000L)
        assertNull(CyberSleuthGameData.expForLevel(424242, 20))
    }

    @Test fun factoryAppliesTheGameStructuralFieldsForCreatedDigimon() {
        val bytes = CyberSleuthRecordFactory.createFromGameData(
            speciesId = 148, name = "Angewomon", level = 17, personalityId = 4)
        assertEquals(0x240, bytes.size)
        val digimon = CyberSleuthLayout.DIGIMON_OFFSET_MAIN
        fun u16(r: Int) = CyberSleuthLayout.u16(bytes, digimon + r)
        fun u32(r: Int) = CyberSleuthLayout.u32(bytes, digimon + r)
        assertEquals(148L, u32(CyberSleuthLayout.D_SPECIES))
        assertEquals(6L, u32(CyberSleuthLayout.D_GROWTH_TYPE))
        assertEquals(17, u16(CyberSleuthLayout.D_LEVEL))
        assertEquals(40, u16(CyberSleuthLayout.D_LEVEL_CAP_BONUS))
        assertEquals(5L, u32(CyberSleuthLayout.D_STAGE))
        assertEquals(7L, u32(CyberSleuthLayout.D_ELEMENT))
        assertEquals(5_824L, u32(CyberSleuthLayout.D_EXP))
        // Displayed values: current HP 620, stored base HP 62, ATK 42, DEF 64, INT 145, SPD 104.
        assertEquals(620L, u32(CyberSleuthLayout.D_CURRENT_HP))
        assertEquals(62L, u32(CyberSleuthLayout.D_BASE_HP))
        assertEquals(42, u16(CyberSleuthLayout.D_BASE_ATK))
        assertEquals(64, u16(CyberSleuthLayout.D_BASE_DEF))
        assertEquals(145, u16(CyberSleuthLayout.D_BASE_INT))
        assertEquals(104, u16(CyberSleuthLayout.D_BASE_SPD))
    }

    @Test fun createdLevelIsClampedToTheSpeciesCap() {
        val bytes = CyberSleuthRecordFactory.createFromGameData(
            speciesId = 321, name = "Wanyamon", level = 50, personalityId = 1)
        assertEquals(9, CyberSleuthLayout.u16(bytes,
            CyberSleuthLayout.DIGIMON_OFFSET_MAIN + CyberSleuthLayout.D_LEVEL))
    }
}
