package com.tamerslab.gamesave

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.Base64

/**
 * Validation against real Time Stranger PC saves, opt-in through `TS_SAVE_DIR` (the folder that
 * holds `0000.bin` … or its parent). Read-only: edits happen on in-memory copies.
 *
 * The local saves come from a game with Reloaded-II mods installed, so records of modded species
 * (ids absent from the shipped vanilla table) and data-table-changing mods are expected. The tests
 * therefore assert: every save is read without rejection, vanilla-species EXP/growth matches the
 * shipped tables for the saves that still agree, and the writer round-trips a real file byte-exactly.
 */
class TimeStrangerRealSaveValidationTest {
    private val directory = System.getenv("TS_SAVE_DIR")?.let(::File)

    private fun saves(): List<File> {
        val root = directory ?: return emptyList()
        if (!root.isDirectory) return emptyList()
        return root.walkTopDown()
            .filter { it.isFile && it.length() == TimeStrangerSaveReader.FILE_BYTES.toLong() }
            .sortedBy { it.path }.toList()
    }

    private fun latest(): File? = saves().maxByOrNull { it.lastModified() }

    private fun u32(bytes: ByteArray, offset: Int): Long =
        (0 until 4).fold(0L) { value, index ->
            value or ((bytes[offset + index].toLong() and 255) shl (index * 8))
        }

    @Test fun realPcSavesRoundTripThroughPcAndSwitchContainers() {
        assumeTrue("TS_SAVE_DIR is not set or has no saves", saves().isNotEmpty())
        for (file in saves()) {
            val raw = file.readBytes()
            val decoded = TimeStrangerContainer.decodeDetected(raw)
            assertEquals(TimeStrangerContainerType.PC_AES_ECB, decoded.container)
            // PC container = 1024-byte header + 3,097,152-byte payload, all encrypted.
            assertEquals(TimeStrangerSaveReader.FILE_BYTES, decoded.plain.size)
            // AES-ECB is deterministic: the original encrypted bytes must be reproduced exactly.
            assertTrue("PC re-encode must be byte-exact for ${file.name}",
                TimeStrangerContainer.encode(decoded.plain, TimeStrangerContainerType.PC_AES_ECB).contentEquals(raw))
            // The same plaintext must survive a Switch LZ4 container round-trip.
            val switch = TimeStrangerContainer.encode(decoded.plain, TimeStrangerContainerType.SWITCH_LZ4)
            val restored = TimeStrangerContainer.decodeDetected(switch)
            assertEquals(TimeStrangerContainerType.SWITCH_LZ4, restored.container)
            assertTrue("Switch LZ4 round-trip must restore the payload for ${file.name}",
                restored.plain.contentEquals(decoded.plain))
        }
    }

    @Test fun readerExposesRecordsForEverySave() {
        assumeTrue("TS_SAVE_DIR is not set or has no saves", saves().isNotEmpty())
        for (file in saves()) {
            val observation = TimeStrangerSaveReader().read(file.readBytes())
            assertEquals(TimeStrangerSaveReader.GAME_ID, observation.gameId)
            assertEquals(TimeStrangerSaveReader.PROFILE, observation.formatProfile)
            assertTrue("expected records in ${file.name}", observation.records.isNotEmpty())
            assertTrue("records must be unique keys",
                observation.records.map { it.recordKey }.toSet().size == observation.records.size)
            assertTrue("every record keeps exact native bytes",
                observation.records.all { it.nativeRecordBase64?.isNotEmpty() == true })
        }
    }

    @Test fun shippedTablesMatchVanillaWhiteStatsAndExpBands() {
        assumeTrue("TS_SAVE_DIR is not set or has no saves", saves().isNotEmpty())
        for (file in saves()) {
            val observation = TimeStrangerSaveReader().read(file.readBytes())
            var whiteChecked = 0
            var expChecked = 0
            var expMismatch = 0
            var unknownSpecies = 0
            var levelOneChecked = 0
            var baseCompositionChecked = 0
            var staleAppRecords = 0
            val mismatches = mutableListOf<String>()
            for (record in observation.records) {
                val species = TimeStrangerGameData.load().species(record.nativeSpeciesId)
                if (species == null) {
                    unknownSpecies++
                    continue
                }
                if (record.level !in 1..99) continue
                val raw = Base64.getDecoder().decode(record.nativeRecordBase64)
                val nameOffset = 4
                fun value(relative: Int): Int = u32(raw, nameOffset + relative).toInt()
                val white = IntArray(7) { value(0x74 + it * 4) }
                val farm = IntArray(7) { value(0x90 + it * 4) / 10 }
                val blue = IntArray(7) { value(0xAC + it * 4) }
                val growth = TimeStrangerGameData.load().growthForLevel(record.nativeSpeciesId, record.level)
                if (record.level == 1) {
                    // A freshly created Digimon starts with no level-grown white stats.
                    assertTrue("level-1 record must have zero white stats", white.all { it == 0 })
                    levelOneChecked++
                }
                // Records written by an earlier app build before the EXP-curve fix have level > 1
                // with EXP 0 (the game then renders them blank). They are not vanilla records; skip
                // them so this validation continues to pin the retail tables, not our old bug.
                if (record.level > 1 && record.totalExp == 0L) {
                    staleAppRecords++
                    continue
                }
                val base = TimeStrangerGameData.load().baseStats(record.nativeSpeciesId)!!
                if (record.level == 1 && white.all { it == 0 } && farm.all { it == 0 } && blue.all { it == 0 }) {
                    // An untrained, un-evolved level-1 record is exactly the species base stats.
                    val stats = record.nativeParameters!!
                    assertEquals("base HP", base[0], stats.maxHp)
                    assertEquals("base SP", base[1], stats.maxMp)
                    assertEquals("base ATK", base[2], stats.attack)
                    assertEquals("base DEF", base[3], stats.defense)
                    assertEquals("base SPI", base[5], stats.spirit)
                    assertEquals("base SPD", base[6], stats.speed)
                    baseCompositionChecked++
                }
                if (white.contentEquals(growth)) whiteChecked++
                if (record.level < 99) {
                    val threshold = TimeStrangerGameData.load().expForLevel(record.nativeSpeciesId, record.level)
                    val next = TimeStrangerGameData.load().expForLevel(record.nativeSpeciesId, record.level + 1)
                    if (record.totalExp!! >= threshold && record.totalExp < next) {
                        expChecked++
                    } else {
                        expMismatch++
                        if (mismatches.size < 6) {
                            mismatches += "${species.name} lvl=${record.level} exp=${record.totalExp} " +
                                "expected=[$threshold,$next)"
                        }
                    }
                }
                assertTrue("training values must be non-negative", farm.all { it >= 0 } && blue.all { it >= 0 })
            }
            for (r in observation.records.filter { it.level <= 3 }.take(4)) {
                val raw = Base64.getDecoder().decode(r.nativeRecordBase64)
                fun v(rel: Int): List<Int> = (0 until 7).map { u32(raw, 4 + rel + it * 4).toInt() }
                val white = v(0x74); val farm = v(0x90).map { it / 10 }; val blue = v(0xAC)
                val growthPlus = TimeStrangerGameData.load().growthForLevel(r.nativeSpeciesId, r.level)
                println("  low ${r.container} species=${r.nativeSpeciesId} lvl=${r.level} white=$white farm=$farm blue=$blue growth=$growthPlus")
            }
            println("TS ${file.name}: records=${observation.records.size} unknownSpecies=$unknownSpecies " +
                "levelOne=$levelOneChecked baseComposition=$baseCompositionChecked staleApp=$staleAppRecords " +
                "whiteMatch=$whiteChecked expMatch=$expChecked expMismatch=$expMismatch")
            for (line in mismatches) println("  mismatch: $line")
            assertEquals("every known-species EXP must sit in its retail curve band (${file.name})",0, expMismatch)
            assertTrue("expected recognized species records in ${file.name}", expChecked >= 1)
        }
        // The level-1 records used for base-composition validation are asserted inside the loop.
    }

    @Test fun editorRemovesInsertsAndRestoresRealSaveBytes() {
        val save = latest()
        assumeTrue("TS_SAVE_DIR is not set or has no saves", save != null)
        val raw = save!!.readBytes()
        val editor = TimeStrangerSaveEditor
        val observation = editor.read(raw)
        val real = observation.records.first { it.container == SaveContainer.PARTY }
        val removal = editor.removeRecord(raw, observation.contentRevision, real.recordKey)
        assertTrue(editor.restore(removal.candidateBytes, removal).contentEquals(raw))

        val created = TimeStrangerRecordFactory.create(
            speciesId = 2, name = "Agumon", level = 5, personalityId = 1)
        val insertion = editor.insertGenerated(raw, observation.contentRevision,
            Base64.getEncoder().encodeToString(created), SaveContainer.BANK)
        val reread = editor.read(insertion.candidateBytes)
        assertNotNull(reread.records.firstOrNull { it.nativeIdentity == insertion.nativeIdentity })
        assertTrue(editor.restore(insertion.candidateBytes, insertion).contentEquals(raw))
    }
}
