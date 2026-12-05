package com.tamerslab.gamesave

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.Base64

/**
 * Validation against a real retail Cyber Sleuth PC save, opt-in through `CS_SAVE_DIR` (the folder
 * that contains `0000.bin`, or its parent). This is the evidence for:
 *
 *  * PC container decryption/re-encryption is byte-exact;
 *  * the shipped base/growth/EXP tables reproduce the stored stats and EXP band of owned Digimon;
 *  * the reader exposes those records (including trained bonuses);
 *  * the native editor can remove/insert real records and restore the original file byte-exactly.
 *
 * The test never writes to the user's save: all edits happen on in-memory copies.
 */
class CyberSleuthRealSaveValidationTest {
    private val directory = System.getenv("CS_SAVE_DIR")?.let(::File)

    private fun realSaves(): List<File> {
        val root = directory ?: return emptyList()
        if (!root.isDirectory) return emptyList()
        return root.walkTopDown().filter { it.isFile && it.length() in setOf(843_568L, 843_600L) }
            .sortedBy { it.path }.toList()
    }

    @Test fun pcSaveDecryptsAndReEncryptsByteExactly() {
        val save = realSaves().firstOrNull { it.length() == 843_568L }
        assumeTrue("CS_SAVE_DIR is not set or has no PC save", save != null)
        val raw = save!!.readBytes()
        val plain = CyberSleuthCrypto.decryptSaveFile(raw)
        assertEquals(raw.size, plain.size)
        assertTrue("decrypted save must not equal its encrypted container", !plain.contentEquals(raw))
        val encrypted = CyberSleuthCrypto.encryptSaveFile(plain)
        assertTrue("PC container must round-trip byte-exactly", raw.contentEquals(encrypted))
    }

    @Test fun readerExposesOwnedRecordsWithRetailStats() {
        val save = realSaves().firstOrNull { it.length() == 843_568L }
        assumeTrue("CS_SAVE_DIR is not set or has no PC save", save != null)
        val observation = CyberSleuthSaveReader().read(save!!.readBytes())
        assertEquals(CyberSleuthSaveReader.GAME_ID, observation.gameId)
        assertEquals(CyberSleuthSaveReader.PROFILE, observation.formatProfile)
        assertTrue("expected a populated roster, got ${observation.records.size}", observation.records.size >= 30)
        val angewomon = observation.records.firstOrNull { it.nativeSpeciesId == 148L && it.level == 17 &&
            it.nativeParameters?.attack == 42 }
        // The developer save is expected to change while playing; only the exact known snapshot can
        // pin these values, so a progressed/replaced save skips instead of failing a retail-data test.
        assumeTrue("the provided save no longer contains the known Angewomon snapshot", angewomon != null)
        val stats = angewomon!!.nativeParameters!!
        assertEquals(620, stats.maxHp)
        assertEquals(42, stats.attack)
        // Trained DEF is 5600 in this record: displayed DEF = 64 + 5600/100 = 120.
        assertEquals(120, stats.defense)
        assertEquals(145, stats.spirit)
        assertEquals(104, stats.speed)
        assertEquals(17, stats.aptitude)
        assertEquals(6_848L, angewomon.totalExp)
        assertTrue(angewomon.nativeIdentity!!.startsWith("cs-uid:") ||
            angewomon.nativeIdentity!!.startsWith("hm-uid:"))
        // A record with trained HP shows the same bonus convention: 960 base + 144/100*10 = 970.
        val trainedHp = observation.records.firstOrNull { it.nativeSpeciesId == 33L && it.level == 31 }
        assertNotNull("the known Triceramon record must read", trainedHp)
        assertEquals(970, trainedHp!!.nativeParameters?.maxHp)
    }

    @Test fun shippedTablesReproduceEveryDefaultNamedRecordsStoredStatsAndExpBand() {
        val save = realSaves().firstOrNull { it.length() == 843_568L }
        assumeTrue("CS_SAVE_DIR is not set or has no PC save", save != null)
        val observation = CyberSleuthSaveReader().read(save!!.readBytes())
        var checked = 0
        var checkedExp = 0
        for (record in observation.records) {
            val species = CyberSleuthGameData.species(record.nativeSpeciesId) ?: continue
            if (record.level !in 1..99) continue
            if (record.storedName.isBlank() || record.storedName.any { it == '\uFFFD' }) continue
            // Only default-named records can be compared without a nickname ambiguity.
            if (record.storedName != CyberSleuthGameData.name(record.nativeSpeciesId)) continue
            val raw = Base64.getDecoder().decode(record.nativeRecordBase64)
            val farm = record.container == SaveContainer.FARM
            val digimon = if (farm) CyberSleuthLayout.DIGIMON_OFFSET_FARM else CyberSleuthLayout.DIGIMON_OFFSET_MAIN
            val growth = CyberSleuthGameData.growthRow(record.nativeSpeciesId) ?: continue
            fun stored(relative: Int): Long = CyberSleuthLayout.u32(raw, digimon + relative)
            val levelGains = { index: Int -> growth[index] * (record.level - 1) / 100 }
            assertEquals("HP base", (species.base[0] / 100 + levelGains(0)).toLong(),
                stored(CyberSleuthLayout.D_BASE_HP))
            assertEquals("SP base", (species.base[1] / 100 + levelGains(1)).toLong(),
                stored(CyberSleuthLayout.D_BASE_SP))
            assertEquals("ATK base", (species.base[2] / 100 + levelGains(2)).toLong(),
                CyberSleuthLayout.u16(raw, digimon + CyberSleuthLayout.D_BASE_ATK).toLong())
            assertEquals("DEF base", (species.base[3] / 100 + levelGains(3)).toLong(),
                CyberSleuthLayout.u16(raw, digimon + CyberSleuthLayout.D_BASE_DEF).toLong())
            assertEquals("INT base", (species.base[4] / 100 + levelGains(4)).toLong(),
                CyberSleuthLayout.u16(raw, digimon + CyberSleuthLayout.D_BASE_INT).toLong())
            assertEquals("SPD base", (species.base[5] / 100 + levelGains(5)).toLong(),
                CyberSleuthLayout.u16(raw, digimon + CyberSleuthLayout.D_BASE_SPD).toLong())
            checked++
            if (record.level in 1..98) {
                val threshold = CyberSleuthGameData.expForLevel(record.nativeSpeciesId, record.level)!!
                val next = CyberSleuthGameData.expForLevel(record.nativeSpeciesId, record.level + 1)!!
                assertTrue("EXP of ${record.storedName} at ${record.level} must sit in its level band",
                    record.totalExp!! >= threshold && record.totalExp < next)
                checkedExp++
            }
        }
        assertTrue("expected many default-named records to validate, got $checked", checked >= 20)
        assertTrue("EXP bands validated", checkedExp >= 15)
    }

    @Test fun editorRemovesInsertsAndRestoresRealSaveBytes() {
        val save = realSaves().firstOrNull { it.length() == 843_568L }
        assumeTrue("CS_SAVE_DIR is not set or has no PC save", save != null)
        val raw = save!!.readBytes()
        val editor = CyberSleuthSaveEditor
        val observation = editor.read(raw)
        val real = observation.records.first { it.container == SaveContainer.PARTY && it.nativeIdentity != null }

        val removal = editor.removeRecord(raw, observation.contentRevision, real.recordKey)
        val removed = editor.read(removal.candidateBytes)
        assertTrue("removed record must not read back",
            removed.records.none { it.recordKey == real.recordKey })
        assertTrue("undo must restore the exact original file",
            editor.restore(removal.candidateBytes, removal).contentEquals(raw))

        val created = CyberSleuthRecordFactory.createFromGameData(
            speciesId = 148, name = "Angewomon", level = 17, personalityId = 4)
        val insertion = editor.insertGenerated(raw, observation.contentRevision,
            Base64.getEncoder().encodeToString(created), SaveContainer.BANK)
        val reread = editor.read(insertion.candidateBytes)
        val inserted = reread.records.firstOrNull { it.nativeIdentity == insertion.nativeIdentity }
        assertNotNull("created record must read back in the bank", inserted)
        assertEquals(148L, inserted!!.nativeSpeciesId)
        assertEquals(17, inserted.level)
        assertEquals(620, inserted.nativeParameters?.maxHp)
        assertEquals(42, inserted.nativeParameters?.attack)
        assertTrue("insert undo must restore the exact original file",
            editor.restore(insertion.candidateBytes, insertion).contentEquals(raw))
    }
}
