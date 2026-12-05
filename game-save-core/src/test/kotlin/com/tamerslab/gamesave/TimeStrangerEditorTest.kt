package com.tamerslab.gamesave

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

/** Structural tests for the Time Stranger PC/Switch containers and the native record editor. */
class TimeStrangerEditorTest {
    private val header = "5, 3097152, 176, 1, Tester, 100.0".toByteArray()
    private val mainStride = 0x150
    private val partySlot = 0x1000 + 2 * mainStride
    private val boxSlot = 0x1000 + 8 * mainStride

    private fun plain(records: List<Pair<Int, ByteArray>> = emptyList()): ByteArray =
        ByteArray(TimeStrangerSaveReader.FILE_BYTES).also { bytes ->
            header.copyInto(bytes)
            records.forEach { (offset, record) -> record.copyInto(bytes, offset) }
        }

    private fun withFlags(record: ByteArray, party: Boolean): ByteArray = record.copyOf().also {
        it.put32(0x120, if (party) 1 else 0)
        it.put32(0x144, 1)
    }

    private fun ByteArray.put32(offset: Int, value: Long) {
        repeat(4) { this[offset + it] = (value ushr (it * 8)).toByte() }
    }

    private fun record(species: Long, name: String, level: Int, party: Boolean,
        random: Random = Random(7)): ByteArray =
        withFlags(TimeStrangerRecordFactory.create(species, name, level, 5, random = random), party)

    private fun pc(image: ByteArray): ByteArray = TimeStrangerContainer.encode(image, TimeStrangerContainerType.PC_AES_ECB)
    private fun switch(image: ByteArray): ByteArray = TimeStrangerContainer.encode(image, TimeStrangerContainerType.SWITCH_LZ4)

    @Test fun lz4BlockRoundTripsRepetitiveAndRandomPayloads() {
        val repetitive = ByteArray(256 * 1024) { (it % 13).toByte() }
        for (payload in listOf(repetitive, Random(1).nextBytes(192 * 1024), ByteArray(0))) {
            val compressed = Lz4Block.encode(payload)
            val decoded = ByteArray(payload.size)
            assertEquals(payload.size, Lz4Block.decode(compressed, 0, compressed.size, decoded))
            assertArrayEquals(payload, decoded)
        }
    }

    @Test fun pcAndSwitchContainersExposeTheSameRoster() {
        val image = plain(listOf(partySlot to record(2, "Lunamon", 20, party = true)))
        val pcBytes = pc(image)
        val switchBytes = switch(image)
        assertEquals(TimeStrangerSaveReader.FILE_BYTES, pcBytes.size)
        assertTrue(switchBytes.size > 1024)
        assertEquals(TimeStrangerContainerType.PC_AES_ECB, TimeStrangerContainer.typeOf(pcBytes))
        assertEquals(TimeStrangerContainerType.SWITCH_LZ4, TimeStrangerContainer.typeOf(switchBytes))
        val fromPc = TimeStrangerSaveReader().read(pcBytes)
        val fromSwitch = TimeStrangerSaveReader().read(switchBytes)
        assertEquals(fromPc.records.map { it.storedName to it.level }, fromSwitch.records.map { it.storedName to it.level })
        val record = fromPc.records.single { it.storedName == "Lunamon" }
        assertEquals(2L, record.nativeSpeciesId)
        assertEquals(20, record.level)
        assertEquals(SaveContainer.PARTY, record.container)
        assertNotNull(record.nativeIdentity)
        // Lunamon level 20: base HP 489 + growing HP 399.
        assertEquals(888, record.nativeParameters?.maxHp)
        assertEquals(888, record.nativeParameters?.hp)
    }

    @Test fun generatedRecordCarriesTheSaveIdentityStampBlock() {
        val image = plain(listOf(partySlot to record(2, "Lunamon", 20, party = true)))
        val container = pc(image)
        val generated = TimeStrangerRecordFactory.create(2, "Lunamon", 20, 5, random = Random(11))
        val insertion = TimeStrangerSaveEditor.insertGenerated(container, revisionOf(container),
            java.util.Base64.getEncoder().encodeToString(generated), SaveContainer.BANK)
        val offset = insertion.recordKey.substringAfter(':').toInt()
        val plain = TimeStrangerContainer.decode(insertion.candidateBytes)
        assertEquals(0x41, plain[offset + 0x24].toInt()) // 'A'
        assertEquals(0x4E, plain[offset + 0x25].toInt()) // 'N'
        assertEquals(0x01, plain[offset + 0x26].toInt())
        // The per-Digimon middle is randomised and the shared save-wide tail is no longer blank.
        assertTrue((0 until 64).any { plain[offset + 0x24 + it].toInt() != 0 })
    }

    @Test fun moddedGeneratedRecordInsertsWithUnknownSpecies() {
        val image = plain(listOf(partySlot to record(2, "Lunamon", 20, party = true)))
        val container = pc(image)
        val generated = TimeStrangerRecordFactory.createModded(94221, "HeavyLeomon", 50, 5,
            totals = intArrayOf(5000, 900, 1200, 1000, 800, 900, 700), random = Random(21))
        val insertion = TimeStrangerSaveEditor.insertGenerated(container, revisionOf(container),
            java.util.Base64.getEncoder().encodeToString(generated), SaveContainer.BANK)
        val inserted = TimeStrangerSaveReader().read(insertion.candidateBytes)
            .records.single { it.nativeSpeciesId == 94221L }
        assertEquals("HeavyLeomon", inserted.storedName)
        assertEquals(50, inserted.level)
        assertEquals(SaveContainer.BANK, inserted.container)
        val offset = insertion.recordKey.substringAfter(':').toInt()
        val plain = TimeStrangerContainer.decode(insertion.candidateBytes)
        assertEquals(0x41, plain[offset + 0x24].toInt()) // 'A'
        assertEquals(0x4E, plain[offset + 0x25].toInt()) // 'N'
    }

    @Test fun generatedInsertIntoBankReadsBackAndRemovalRestoresExactly() {
        val empty = pc(plain())
        val generated = TimeStrangerRecordFactory.create(2, "Lunamon", 20, 5, random = Random(9))
        assertNull(TimeStrangerSaveReader().read(empty).records.singleOrNull())
        val insertion = TimeStrangerSaveEditor.insertGenerated(empty, revisionOf(empty),
            java.util.Base64.getEncoder().encodeToString(generated), SaveContainer.BANK)
        val afterInsert = TimeStrangerSaveReader().read(insertion.candidateBytes)
        val inserted = afterInsert.records.single()
        assertEquals("Lunamon", inserted.storedName)
        assertEquals(SaveContainer.BANK, inserted.container)
        assertEquals(insertion.nativeIdentity, inserted.nativeIdentity)
        val removal = TimeStrangerSaveEditor.removeRecord(insertion.candidateBytes,
            revisionOf(insertion.candidateBytes), inserted.recordKey)
        val afterRemoval = TimeStrangerSaveReader().read(removal.candidateBytes)
        assertTrue(afterRemoval.records.isEmpty())
        assertArrayEquals(empty, removal.candidateBytes)
        assertArrayEquals(insertion.candidateBytes, TimeStrangerSaveEditor.restore(removal.candidateBytes, removal))
    }

    @Test fun partyInsertUsesTheVisiblePartyWindow() {
        val image = pc(plain(listOf(partySlot to record(2, "Lunamon", 10, party = true))))
        val generated = TimeStrangerRecordFactory.create(1, "ExTyrannomon", 12, 3, random = Random(11))
        val insertion = TimeStrangerSaveEditor.insertGenerated(image, revisionOf(image),
            java.util.Base64.getEncoder().encodeToString(generated), SaveContainer.PARTY)
        val after = TimeStrangerSaveReader().read(insertion.candidateBytes)
        val inserted = after.records.single { it.storedName == "ExTyrannomon" }
        assertEquals(SaveContainer.PARTY, inserted.container)
        assertTrue(inserted.position in 1..6)
        assertEquals(2, after.records.count { it.container == SaveContainer.PARTY })
    }

    @Test fun removalCompactsTheBankPrefix() {
        val first = record(2, "Lunamon", 10, party = false, random = Random(21))
        val second = record(1, "ExTyrannomon", 12, party = false, random = Random(22))
        val image = pc(plain(listOf(boxSlot to first, boxSlot + mainStride to second)))
        val observation = TimeStrangerSaveReader().read(image)
        assertEquals(listOf("Lunamon", "ExTyrannomon"), observation.records.map { it.storedName })
        val removal = TimeStrangerSaveEditor.removeRecord(image, revisionOf(image), observation.records.first().recordKey)
        val after = TimeStrangerSaveReader().read(removal.candidateBytes)
        assertEquals(listOf("ExTyrannomon"), after.records.map { it.storedName })
        assertArrayEquals(image, TimeStrangerSaveEditor.restore(removal.candidateBytes, removal))
    }

    @Test fun editsOnASwitchSaveStayInTheSwitchContainer() {
        val image = plain(listOf(partySlot to record(2, "Lunamon", 10, party = true)))
        val switchBytes = switch(image)
        val generated = TimeStrangerRecordFactory.create(1, "ExTyrannomon", 12, 3, random = Random(31))
        val insertion = TimeStrangerSaveEditor.insertGenerated(switchBytes, revisionOf(switchBytes),
            java.util.Base64.getEncoder().encodeToString(generated), SaveContainer.BANK)
        assertEquals(TimeStrangerContainerType.SWITCH_LZ4,
            TimeStrangerContainer.typeOf(insertion.candidateBytes))
        val after = TimeStrangerSaveReader().read(insertion.candidateBytes)
        assertEquals(setOf("Lunamon", "ExTyrannomon"), after.records.map { it.storedName }.toSet())
    }

    private fun revisionOf(bytes: ByteArray): String =
        java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
