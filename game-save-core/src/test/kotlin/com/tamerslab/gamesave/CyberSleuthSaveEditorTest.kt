package com.tamerslab.gamesave

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.Base64

/** End-to-end native edit tests: create → read back → delete → byte-exact restore. */
class CyberSleuthSaveEditorTest {
    private val editor = CyberSleuthSaveEditor

    private fun base64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

    private fun insert(container: ByteArray, record: ByteArray, target: SaveContainer) =
        editor.insertGenerated(container, CyberSleuthFixtures.revisionOf(container), base64(record), target)

    @Test fun pcInsertReadRemoveRestoresTheExactOriginalBytes() {
        val original = CyberSleuthFixtures.pcImage()
        val generated = CyberSleuthFixtures.record(speciesId = 50, name = "Agumon", level = 12, uniqueId = 0)
        val insertion = insert(original, generated, SaveContainer.BANK)
        assertEquals(843568, insertion.candidateBytes.size)
        assertEquals("cs:bank:0", insertion.recordKey)
        assertEquals("cs-uid:1", insertion.nativeIdentity)
        assertEquals(300L, CyberSleuthFixtures.bankSize(insertion.candidateBytes))

        val observation = editor.read(insertion.candidateBytes)
        val inserted = observation.records.single()
        assertEquals("Agumon", inserted.storedName)
        assertEquals(12, inserted.level)
        assertEquals(SaveContainer.BANK, inserted.container)
        assertEquals(insertion.nativeIdentity, inserted.nativeIdentity)
        assertEquals(1, inserted.nativeParameters?.saveBlock)

        val removal = editor.removeRecord(insertion.candidateBytes,
            CyberSleuthFixtures.revisionOf(insertion.candidateBytes), inserted.recordKey)
        assertTrue(editor.read(removal.candidateBytes).records.isEmpty())
        assertEquals(300L, CyberSleuthFixtures.bankSize(removal.candidateBytes))
        assertArrayEquals(original, removal.candidateBytes)
        assertArrayEquals(insertion.candidateBytes, editor.restore(removal.candidateBytes, removal))
    }

    @Test fun switchInsertStaysPlaintextAndRemovalRestoresTheExactOriginalBytes() {
        val original = CyberSleuthFixtures.switchImage()
        val generated = CyberSleuthFixtures.record(speciesId = 400, name = "AeroVeedramon", level = 15, uniqueId = 0)
        val insertion = insert(original, generated, SaveContainer.BANK)
        assertEquals(843600, insertion.candidateBytes.size)
        // Same container: a Switch save is never obfuscated on write.
        assertEquals(0x13, insertion.candidateBytes[0].toInt() and 0xFF)
        assertEquals("AeroVeedramon", editor.read(insertion.candidateBytes).records.single().storedName)
        val removal = editor.removeRecord(insertion.candidateBytes,
            CyberSleuthFixtures.revisionOf(insertion.candidateBytes), "cs:bank:0")
        assertArrayEquals(original, removal.candidateBytes)
        assertArrayEquals(insertion.candidateBytes, editor.restore(removal.candidateBytes, removal))
    }

    @Test fun partyInsertUsesTheFirstFreeSlotAndMaxPlusOneIdentity() {
        val existing = CyberSleuthFixtures.record(speciesId = 50, name = "Agumon", level = 10, uniqueId = 7)
        val original = CyberSleuthFixtures.switchImage(listOf(
            CyberSleuthFixtures.placed(0, CyberSleuthSlotKind.PARTY, 0, existing),
        ))
        val generated = CyberSleuthFixtures.record(speciesId = 11, name = "Airdramon", level = 18, uniqueId = 0)
        val insertion = insert(original, generated, SaveContainer.PARTY)
        assertEquals("cs:party:1", insertion.recordKey)
        assertEquals("cs-uid:8", insertion.nativeIdentity)
        val afterInsert = editor.read(insertion.candidateBytes)
        assertEquals(2, afterInsert.records.count { it.container == SaveContainer.PARTY })
        assertEquals("Airdramon", afterInsert.records.single { it.recordKey == "cs:party:1" }.storedName)
        val removal = editor.removeRecord(insertion.candidateBytes,
            CyberSleuthFixtures.revisionOf(insertion.candidateBytes), insertion.recordKey)
        assertArrayEquals(original, removal.candidateBytes)
    }

    @Test fun bankInsertSkipsFilledSlotsAndKeepsTheUnlockedCapacity() {
        val existing = CyberSleuthFixtures.record(uniqueId = 5)
        val original = CyberSleuthFixtures.switchImage(
            listOf(CyberSleuthFixtures.placed(0, CyberSleuthSlotKind.BANK, 0, existing)),
            mapOf(0 to 10),
        )
        assertEquals(10L, CyberSleuthFixtures.bankSize(original))
        val insertion = insert(original, CyberSleuthFixtures.record(speciesId = 143, name = "Agumon (Blk)", uniqueId = 0),
            SaveContainer.BANK)
        assertEquals("cs:bank:1", insertion.recordKey)
        // bankSize is the unlocked capacity, so an insertion never rewrites it.
        assertEquals(10L, CyberSleuthFixtures.bankSize(insertion.candidateBytes))
        assertEquals(2, editor.read(insertion.candidateBytes).records.count { it.container == SaveContainer.BANK })
        val removal = editor.removeRecord(insertion.candidateBytes,
            CyberSleuthFixtures.revisionOf(insertion.candidateBytes), insertion.recordKey)
        assertEquals(10L, CyberSleuthFixtures.bankSize(removal.candidateBytes))
        assertArrayEquals(original, removal.candidateBytes)
    }

    @Test fun bankRemovalLeavesTheUnlockedCapacityUnchanged() {
        val first = CyberSleuthFixtures.record(uniqueId = 5)
        val second = CyberSleuthFixtures.record(speciesId = 400, name = "AeroVeedramon", uniqueId = 6)
        val original = CyberSleuthFixtures.switchImage(listOf(
            CyberSleuthFixtures.placed(0, CyberSleuthSlotKind.BANK, 0, first),
            CyberSleuthFixtures.placed(0, CyberSleuthSlotKind.BANK, 1, second),
        ), mapOf(0 to 10))
        val removal = editor.removeRecord(original, CyberSleuthFixtures.revisionOf(original), "cs:bank:0")
        assertEquals(10L, CyberSleuthFixtures.bankSize(removal.candidateBytes))
        val remaining = editor.read(removal.candidateBytes).records.single()
        assertEquals("AeroVeedramon", remaining.storedName)
        assertEquals("cs:bank:1", remaining.recordKey)
    }

    @Test fun bankInsertDoesNotUseSlotsBeyondTheUnlockedCapacity() {
        val original = CyberSleuthFixtures.switchImage(
            listOf(CyberSleuthFixtures.placed(0, CyberSleuthSlotKind.BANK, 0,
                CyberSleuthFixtures.record(uniqueId = 5))),
            mapOf(0 to 1),
        )
        try {
            insert(original, CyberSleuthFixtures.record(uniqueId = 0), SaveContainer.BANK)
            fail("A bank whose unlocked capacity is used up must reject the insertion")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("full"))
        }
    }

    @Test fun insertionMarksTheFieldGuideAsObtainedWithoutFabricatingScan() {
        val species = 143
        val guideIndex = 142
        val original = CyberSleuthFixtures.switchImage()
        // Model a save where the guide scan slot for id 143 exists but the entry is unregistered.
        for (block in 0..1) {
            val story = CyberSleuthLayout.storyBase(block, CyberSleuthPlatform.SWITCH)
            CyberSleuthLayout.putU16(original, story + guideIndex * 4, species)
            CyberSleuthLayout.putU16(original, story + guideIndex * 4 + 2, 0)
        }
        CyberSleuthLayout.putU32(original, 0x9CC + guideIndex * 8, species.toLong())
        CyberSleuthLayout.putU16(original, 0x9CC + guideIndex * 8 + 4, 0)

        val generated = CyberSleuthFixtures.record(speciesId = species.toLong(),
            name = "Agumon (Blk)", level = 7, uniqueId = 0)
        val insertion = editor.insertGenerated(original, CyberSleuthFixtures.revisionOf(original),
            base64(generated), SaveContainer.BANK)
        val plain = CyberSleuthFixtures.plainOf(insertion.candidateBytes)
        try {
            for (block in 0..1) {
                val story = CyberSleuthLayout.storyBase(block, CyberSleuthPlatform.SWITCH)
                assertEquals(species, CyberSleuthLayout.u16(plain, story + guideIndex * 4))
                assertEquals(0, CyberSleuthLayout.u16(plain, story + guideIndex * 4 + 2))
            }
            assertEquals(species.toLong(), CyberSleuthLayout.u32(plain, 0x9CC + guideIndex * 8))
            assertEquals(2, CyberSleuthLayout.u16(plain, 0x9CC + guideIndex * 8 + 4))
        } finally {
            plain.fill(0)
        }
    }

    @Test fun insertionWritesTheGuideStateIntoTheEntryOwningTheSpecies() {
        // Mods change the guide's slot count and ordering: the scan slot for the species sits at
        // index 9 while the seen entry whose entryId is the species sits at index 300. The state
        // must follow the entryId, never the scan index, entry 9 (claimed by another Digimon)
        // must stay untouched, and the species' scan progress must not be fabricated.
        val species = 143
        val original = CyberSleuthFixtures.switchImage()
        for (block in 0..1) {
            val story = CyberSleuthLayout.storyBase(block, CyberSleuthPlatform.SWITCH)
            CyberSleuthLayout.putU16(original, story + 9 * 4, species)
            CyberSleuthLayout.putU16(original, story + 9 * 4 + 2, 37)
        }
        CyberSleuthLayout.putU32(original, 0x9CC + 300 * 8, species.toLong())
        CyberSleuthLayout.putU16(original, 0x9CC + 300 * 8 + 4, 0)
        CyberSleuthLayout.putU32(original, 0x9CC + 9 * 8, 77L)
        CyberSleuthLayout.putU16(original, 0x9CC + 9 * 8 + 4, 3)

        val generated = CyberSleuthFixtures.record(speciesId = species.toLong(),
            name = "Agumon (Blk)", level = 7, uniqueId = 0)
        val insertion = editor.insertGenerated(original, CyberSleuthFixtures.revisionOf(original),
            base64(generated), SaveContainer.BANK)
        val plain = CyberSleuthFixtures.plainOf(insertion.candidateBytes)
        try {
            assertEquals(2, CyberSleuthLayout.u16(plain, 0x9CC + 300 * 8 + 4))
            assertEquals(77L, CyberSleuthLayout.u32(plain, 0x9CC + 9 * 8))
            assertEquals(3, CyberSleuthLayout.u16(plain, 0x9CC + 9 * 8 + 4))
            for (block in 0..1) {
                val story = CyberSleuthLayout.storyBase(block, CyberSleuthPlatform.SWITCH)
                assertEquals(37, CyberSleuthLayout.u16(plain, story + 9 * 4 + 2))
            }
        } finally {
            plain.fill(0)
        }
    }

    @Test fun insertionNeverTouchesAnEntryClaimedByAnotherDigimon() {
        // The scan slot for the species exists, but the positional seen entry belongs to another
        // Digimon (entryId 77) and the species is registered nowhere in the guide. Writing there
        // would corrupt another entry, so the guide must stay untouched.
        val species = 143
        val original = CyberSleuthFixtures.switchImage()
        for (block in 0..1) {
            val story = CyberSleuthLayout.storyBase(block, CyberSleuthPlatform.SWITCH)
            CyberSleuthLayout.putU16(original, story + 9 * 4, species)
        }
        CyberSleuthLayout.putU32(original, 0x9CC + 9 * 8, 77L)
        CyberSleuthLayout.putU16(original, 0x9CC + 9 * 8 + 4, 1)

        val generated = CyberSleuthFixtures.record(speciesId = species.toLong(),
            name = "Agumon (Blk)", level = 7, uniqueId = 0)
        val insertion = editor.insertGenerated(original, CyberSleuthFixtures.revisionOf(original),
            base64(generated), SaveContainer.BANK)
        val plain = CyberSleuthFixtures.plainOf(insertion.candidateBytes)
        try {
            assertEquals(77L, CyberSleuthLayout.u32(plain, 0x9CC + 9 * 8))
            assertEquals(1, CyberSleuthLayout.u16(plain, 0x9CC + 9 * 8 + 4))
        } finally {
            plain.fill(0)
        }
    }

    @Test fun insertionStaysAboveAStaleArchiveBindingFloor() {
        val original = CyberSleuthFixtures.switchImage()
        val generated = CyberSleuthFixtures.record(speciesId = 234, name = "Devidramon", uniqueId = 0)
        val insertion = editor.insertGenerated(original, CyberSleuthFixtures.revisionOf(original),
            base64(generated), SaveContainer.BANK, null, 7L)
        assertEquals("cs-uid:8", insertion.nativeIdentity)
    }

    @Test fun insertCanTargetHackersMemoryExplicitly() {
        val original = CyberSleuthFixtures.switchImage()
        val generated = CyberSleuthFixtures.record(speciesId = 143, name = "Agumon (Blk)", uniqueId = 0)
        val insertion = editor.insertGenerated(original, CyberSleuthFixtures.revisionOf(original),
            base64(generated), SaveContainer.BANK, 1)
        assertEquals("hm:bank:0", insertion.recordKey)
        assertEquals("hm-uid:1", insertion.nativeIdentity)
        val inserted = editor.read(insertion.candidateBytes).records.single()
        assertEquals(SaveContainer.BANK, inserted.container)
        assertEquals("hm:bank:0", inserted.recordKey)
    }

    @Test fun insertWithoutStorySelectionKeepsTheContentHeuristic() {
        val csRecord = CyberSleuthFixtures.record(uniqueId = 5)
        val original = CyberSleuthFixtures.switchImage(listOf(
            CyberSleuthFixtures.placed(0, CyberSleuthSlotKind.BANK, 0, csRecord),
        ))
        val insertion = editor.insertGenerated(original, CyberSleuthFixtures.revisionOf(original),
            base64(CyberSleuthFixtures.record(speciesId = 50, uniqueId = 0)), SaveContainer.BANK)
        assertEquals("cs:bank:1", insertion.recordKey)
    }

    @Test fun farmInsertUsesTheFarmShapeAndRestoresExactly() {
        val original = CyberSleuthFixtures.switchImage()
        val generated = CyberSleuthFixtures.record(speciesId = 143, name = "Agumon (Blk)", level = 7, uniqueId = 0)
        val insertion = insert(original, generated, SaveContainer.FARM)
        assertEquals("cs:farm:0", insertion.recordKey)
        assertEquals("cs-uid:1", insertion.nativeIdentity)

        val inserted = editor.read(insertion.candidateBytes).records.single()
        assertEquals(SaveContainer.FARM, inserted.container)
        assertEquals("Agumon (Blk)", inserted.storedName)
        assertEquals(0x244, Base64.getDecoder().decode(inserted.nativeRecordBase64).size)
        // Farm records put the Digimon block at +0x10 (SPEC §6): species is at farmBase + 0x14.
        val plain = CyberSleuthFixtures.plainOf(insertion.candidateBytes)
        try {
            val farmBase = CyberSleuthFixtures.CS_BLOCK_BASE + CyberSleuthFixtures.FARM_STORY_OFFSET
            assertEquals(1, plain[farmBase].toInt() and 0xFF)
            assertEquals(143L, CyberSleuthLayout.u32(plain, farmBase + 0x10 + CyberSleuthLayout.D_SPECIES))
            assertEquals(1L, CyberSleuthLayout.u32(plain, farmBase + 0x10 + CyberSleuthLayout.D_UNIQUE_ID))
            assertEquals(7, CyberSleuthLayout.u16(plain, farmBase + 0x10 + CyberSleuthLayout.D_LEVEL))
        } finally {
            plain.fill(0)
        }

        val removal = editor.removeRecord(insertion.candidateBytes,
            CyberSleuthFixtures.revisionOf(insertion.candidateBytes), insertion.recordKey)
        assertArrayEquals(original, removal.candidateBytes)
    }

    @Test fun retainedFarmRecordInsertsIntoTheBankInTheMainShape() {
        val farm = CyberSleuthFixtures.farmRecord(CyberSleuthFixtures.record(speciesId = 143,
            name = "Agumon (Blk)", level = 7, uniqueId = 9))
        farm[0x0C] = 0x7B // the farm-only third opaque word must not leak into a main record
        val original = CyberSleuthFixtures.switchImage()
        val insertion = editor.insertRetained(original, CyberSleuthFixtures.revisionOf(original), base64(farm),
            SaveContainer.BANK)
        // A retained record gets a fresh id in this layout; the source's id is not preserved.
        assertEquals("cs-uid:1", insertion.nativeIdentity)
        val inserted = editor.read(insertion.candidateBytes).records.single()
        assertEquals(143L, inserted.nativeSpeciesId)
        assertEquals(7, inserted.level)
        assertEquals(0x240, Base64.getDecoder().decode(inserted.nativeRecordBase64).size)
        val expectedMain = ByteArray(0x240)
        farm.copyInto(expectedMain, 0, 0, 0x0C)
        farm.copyInto(expectedMain, 0x0C, 0x10, 0x244)
        CyberSleuthLayout.putU32(expectedMain,
            CyberSleuthLayout.DIGIMON_OFFSET_MAIN + CyberSleuthLayout.D_UNIQUE_ID, 1)
        // A retained record with an empty move block is repaired on insertion so the game does not
        // crash when its move screen opens.
        val expectedRepaired = CyberSleuthRecordFactory.ensureDefaultMoves(expectedMain)
        assertArrayEquals(expectedRepaired, Base64.getDecoder().decode(inserted.nativeRecordBase64))
    }

    @Test fun replaceRetainedOverwritesInPlaceByUniqueId() {
        val original = CyberSleuthFixtures.switchImage(listOf(
            CyberSleuthFixtures.placed(0, CyberSleuthSlotKind.PARTY, 0,
                CyberSleuthFixtures.record(speciesId = 50, name = "Agumon", level = 10, uniqueId = 7)),
        ))
        val replacement = CyberSleuthFixtures.record(speciesId = 400, name = "AeroVeedramon", level = 22,
            uniqueId = 7)
        val edit = editor.replaceRetained(original, CyberSleuthFixtures.revisionOf(original), base64(replacement))
        assertEquals("cs:party:0", edit.recordKey)
        assertEquals("cs-uid:7", edit.nativeIdentity)
        val replaced = editor.read(edit.candidateBytes).records.single()
        assertEquals(400L, replaced.nativeSpeciesId)
        assertEquals("AeroVeedramon", replaced.storedName)
        assertEquals(22, replaced.level)
        assertEquals("cs-uid:7", replaced.nativeIdentity)
        assertArrayEquals(original, editor.restore(edit.candidateBytes, edit))
    }

    @Test fun replaceRejectsAnUnknownIdentity() {
        val original = CyberSleuthFixtures.switchImage(listOf(
            CyberSleuthFixtures.placed(0, CyberSleuthSlotKind.PARTY, 0,
                CyberSleuthFixtures.record(uniqueId = 7)),
        ))
        val foreign = CyberSleuthFixtures.record(uniqueId = 404)
        try {
            editor.replaceRetained(original, CyberSleuthFixtures.revisionOf(original), base64(foreign))
            fail("Expected an unknown-identity rejection")
        } catch (_: IllegalArgumentException) {
            // expected
        }
    }

    @Test fun supportsContainerAndRemovalReflectTheNativeShape() {
        assertTrue(editor.supportsContainer(SaveContainer.PARTY))
        assertTrue(editor.supportsContainer(SaveContainer.BANK))
        assertTrue(editor.supportsContainer(SaveContainer.FARM))
        assertFalse(editor.supportsContainer(SaveContainer.UNASSIGNED))

        val image = CyberSleuthFixtures.switchImage(listOf(
            CyberSleuthFixtures.placed(0, CyberSleuthSlotKind.PARTY, 0,
                CyberSleuthFixtures.record(uniqueId = 7)),
            CyberSleuthFixtures.placed(0, CyberSleuthSlotKind.BANK, 0,
                CyberSleuthFixtures.record(uniqueId = 0)),
        ))
        val observation = editor.read(image)
        val identified = observation.records.single { it.recordKey == "cs:party:0" }
        assertTrue(editor.supportsRemoval(identified))
        val anonymous = observation.records.single { it.recordKey == "cs:bank:0" }
        assertNull(anonymous.nativeIdentity)
        assertFalse(editor.supportsRemoval(anonymous))
        assertFalse(editor.supportsRemoval(identified.copy(nativeIdentity = null)))
    }

    @Test fun insertIntoAFullBankFails() {
        val records = (0 until CyberSleuthSaveReader.BANK_COUNT).map { index ->
            CyberSleuthFixtures.placed(0, CyberSleuthSlotKind.BANK, index,
                CyberSleuthFixtures.record(uniqueId = index + 1L, name = "Agumon"))
        }
        val full = CyberSleuthFixtures.switchImage(records, mapOf(0 to CyberSleuthSaveReader.BANK_COUNT))
        try {
            insert(full, CyberSleuthFixtures.record(speciesId = 400, name = "AeroVeedramon", uniqueId = 0),
                SaveContainer.BANK)
            fail("Expected a full-bank rejection")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message.orEmpty().contains("full"))
        }
    }

    @Test fun insertionChoosesTheStoryBlockFromTheDestinationContents() {
        val cs = CyberSleuthFixtures.record(uniqueId = 7, name = "Agumon")
        val hm = CyberSleuthFixtures.record(uniqueId = 10, name = "AeroVeedramon", speciesId = 400)
        val image = CyberSleuthFixtures.switchImage(listOf(
            CyberSleuthFixtures.placed(0, CyberSleuthSlotKind.PARTY, 0, cs),
            CyberSleuthFixtures.placed(1, CyberSleuthSlotKind.PARTY, 0, hm),
        ))
        val insertion = insert(image, CyberSleuthFixtures.record(speciesId = 11, name = "Airdramon", uniqueId = 0),
            SaveContainer.PARTY)
        // Tie within the container, tie overall: Cyber Sleuth (block 0) wins, id = max(7, 10) + 1.
        assertEquals("cs:party:1", insertion.recordKey)
        assertEquals("cs-uid:11", insertion.nativeIdentity)

        val hmOnly = CyberSleuthFixtures.switchImage(listOf(
            CyberSleuthFixtures.placed(1, CyberSleuthSlotKind.BANK, 0, hm),
        ))
        val hmInsertion = insert(hmOnly, CyberSleuthFixtures.record(speciesId = 11, name = "Airdramon", uniqueId = 0),
            SaveContainer.BANK)
        assertEquals("hm:bank:1", hmInsertion.recordKey)
        assertEquals("hm-uid:11", hmInsertion.nativeIdentity)
    }

    @Test fun unknownSpeciesSurvivesAnEditorRoundTrip() {
        val original = CyberSleuthFixtures.switchImage()
        val modded = CyberSleuthFixtures.record(speciesId = 900, name = "Moddedmon", uniqueId = 0)
        val insertion = insert(original, modded, SaveContainer.BANK)
        val readBack = editor.read(insertion.candidateBytes).records.single()
        assertEquals(900L, readBack.nativeSpeciesId)
        assertTrue(RecordIssue.IMPLAUSIBLE_VALUES in readBack.issues)
        val removal = editor.removeRecord(insertion.candidateBytes,
            CyberSleuthFixtures.revisionOf(insertion.candidateBytes), insertion.recordKey)
        assertArrayEquals(original, removal.candidateBytes)
    }

    @Test fun admitToPartyIsUnsupported() {
        val image = CyberSleuthFixtures.switchImage()
        try {
            editor.admitToParty(image, CyberSleuthFixtures.revisionOf(image), "cs:party:0")
            fail("Expected an unsupported operation")
        } catch (_: UnsupportedOperationException) {
            // expected
        }
    }

    @Test fun editingAChangedSourceIsRejected() {
        val image = CyberSleuthFixtures.switchImage()
        try {
            val insertion = insert(image, CyberSleuthFixtures.record(uniqueId = 0), SaveContainer.BANK)
            editor.removeRecord(insertion.candidateBytes, "0000000000000000000000000000000000000000000000000000000000000000",
                insertion.recordKey)
            fail("Expected a revision rejection")
        } catch (_: IllegalArgumentException) {
            // expected
        }
    }

    @Test fun restoreCannotBeAppliedToADifferentCandidate() {
        val original = CyberSleuthFixtures.switchImage()
        val insertion = insert(original, CyberSleuthFixtures.record(uniqueId = 0), SaveContainer.BANK)
        val removal = editor.removeRecord(insertion.candidateBytes,
            CyberSleuthFixtures.revisionOf(insertion.candidateBytes), insertion.recordKey)
        try {
            editor.restore(insertion.candidateBytes, removal)
            fail("Expected a changed-candidate rejection")
        } catch (_: IllegalArgumentException) {
            // expected
        }
    }

    @Test fun nativeSaveEditorsResolvesTheCyberSleuthEditor() {
        val observation = editor.read(CyberSleuthFixtures.switchImage(listOf(
            CyberSleuthFixtures.placed(0, CyberSleuthSlotKind.PARTY, 0, CyberSleuthFixtures.record(uniqueId = 7)),
        )))
        assertSame(CyberSleuthSaveEditor, NativeSaveEditors.forObservation(observation))
        assertSame(CyberSleuthSaveEditor, NativeSaveEditors.forGame("digimon_story_cyber_sleuth_ce"))
        assertSame(CyberSleuthSaveEditor, NativeSaveEditors.forTriple("digimon_story_cyber_sleuth_ce",
            "cyber-sleuth-ce-v1", 1))
        assertEquals(11, CyberSleuthSaveEditor.partyVisibleCap)
        assertEquals("digimon_story_cyber_sleuth_ce", CyberSleuthSaveEditor.gameId)
        assertEquals("cyber-sleuth-ce-v1", CyberSleuthSaveEditor.formatProfile)
        assertEquals(1, CyberSleuthSaveEditor.codecVersion)
    }

    @Test fun insertionIsDiscoverableAndReadableThroughTheRegistry() {
        assertTrue(SaveDiscoveryPolicy.isCandidate("0000.bin", 843568L))
        assertTrue(SaveDiscoveryPolicy.isCandidate("0000.bin", 843600L))
        assertTrue(SaveDiscoveryPolicy.isCandidate("0003.bin", null))
        // Both containers are known exact sizes, so discovery lists them under any name.
        assertTrue(SaveDiscoveryPolicy.isCandidate("Cyber Sleuth CE.bin", 843600L))
        assertTrue(SaveDiscoveryPolicy.isCandidate("backup", 843568L))
        val observation = SaveReaderRegistry().read(CyberSleuthFixtures.switchImage().inputStream())
        assertEquals(CyberSleuthSaveReader.GAME_ID, observation.gameId)
        assertNotNull(observation.contentRevision)
    }
}
