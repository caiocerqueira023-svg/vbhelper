package com.tamerslab.gamesave

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The shipped Time Stranger tables come from the retail game data (`digimon_status` +
 * `digimon_status_dlc*` + `digimon_growth` + `experience_table`). These values were cross-checked
 * against the real PC saves in `TimeStrangerRealSaveValidationTest`; the DLC rows are the place the
 * older editor database was wrong (wrong EXP curve for several DLC forms, missing new DLC species).
 */
class TimeStrangerGameDataTest {
    private val data = TimeStrangerGameData.load()

    @Test fun dlcSpeciesArePresentWithRetailParameters() {
        val alterB = data.species(693)
        assertNotNull("Omnimon Alter-B is a vanilla DLC species", alterB)
        assertEquals("Omnimon Alter-B", alterB!!.name)
        assertEquals(3, alterB.expCurve) // the old datamine said 4; the retail table says 3
        assertEquals(listOf(2212, 720, 1520, 1020, 1290, 1090, 1020), alterB.baseStats.toList())

        assertEquals("Omnimon MM", data.species(448)?.name)
        assertEquals(3, data.species(448)?.expCurve)
        assertEquals(2, data.species(485)?.expCurve) // BanchoStingmon, also corrected by the retail table

        val agumonBond = data.species(840)
        assertNotNull("Agumon (Bond of Bravery) is a vanilla DLC species", agumonBond)
        assertTrue(agumonBond!!.name.contains("Agumon"))
        assertEquals(2800, agumonBond.baseStats[0])
        assertNotNull(data.species(841)?.name)
    }

    @Test fun realSaveDlcRecordExpSitsInTheRetailCurveBand() {
        // Omnimon Alter-B level 37 in two of the provided saves has EXP 385,049.
        val threshold = data.expForLevel(693, 37)
        val next = data.expForLevel(693, 38)
        assertTrue("EXP must be inside the curve-3 band", 385_049L >= threshold && 385_049L < next)
    }

    @Test fun unknownModdedSpeciesStillHaveNoDataAndDoNotThrow() {
        assertEquals(null, data.species(94_221))
        assertEquals(null, data.baseStats(94_221))
        assertEquals(0L, data.expForLevel(94_221, 20))
    }
}
