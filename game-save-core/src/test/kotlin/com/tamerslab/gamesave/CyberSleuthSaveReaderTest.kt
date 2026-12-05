package com.tamerslab.gamesave

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.Base64
import kotlin.random.Random

/** Structural reader tests on synthetic containers built at the SPEC §4/§5 offsets. */
class CyberSleuthSaveReaderTest {
    private val reader = CyberSleuthSaveReader()

    private fun fixtures(): CyberSleuthSaveReaderTestFixtures = CyberSleuthSaveReaderTestFixtures

    private object CyberSleuthSaveReaderTestFixtures {
        val csParty = CyberSleuthFixtures.record(speciesId = 50, name = "Agumon", level = 12,
            personalityId = 3, uniqueId = 7, totals = intArrayOf(1200, 300, 400, 350, 300, 280),
            abi = 25, cam = 55, exp = 12345)
        val csBank = CyberSleuthFixtures.record(speciesId = 400, name = "AeroVeedramon", level = 20,
            uniqueId = 8, totals = intArrayOf(2000, 500, 600, 550, 500, 480), exp = 54321)
        val csFarm = CyberSleuthFixtures.farmRecord(CyberSleuthFixtures.record(speciesId = 143,
            name = "Agumon (Blk)", level = 5, uniqueId = 9, totals = intArrayOf(800, 200, 200, 200, 200, 200)))
        val csGuest = CyberSleuthFixtures.record(speciesId = 11, name = "Airdramon", level = 15,
            uniqueId = 10)
        val hmParty = CyberSleuthFixtures.record(speciesId = 50, name = "Agumon", level = 30,
            uniqueId = 100)

        val placed = listOf(
            CyberSleuthFixtures.placed(0, CyberSleuthSlotKind.PARTY, 0, csParty),
            CyberSleuthFixtures.placed(0, CyberSleuthSlotKind.BANK, 2, csBank),
            CyberSleuthFixtures.placed(0, CyberSleuthSlotKind.FARM, 3, csFarm),
            CyberSleuthFixtures.placed(0, CyberSleuthSlotKind.GUEST, 0, csGuest),
            CyberSleuthFixtures.placed(1, CyberSleuthSlotKind.PARTY, 4, hmParty),
        )

        fun switchContainer(): ByteArray = CyberSleuthFixtures.switchImage(placed, mapOf(0 to 1))
        fun pcContainer(): ByteArray = CyberSleuthFixtures.pcImage(placed, mapOf(0 to 1))
    }

    @Test fun exposesBothStoryBlocksAndAllContainersOnSwitch() {
        val observation = reader.read(fixtures().switchContainer())
        assertEquals(CyberSleuthSaveReader.GAME_ID, observation.gameId)
        assertEquals("cyber-sleuth-ce-v1", observation.formatProfile)
        assertEquals(1, observation.codecVersion)
        assertEquals(5, observation.records.size)
        assertEquals(listOf("cs:party:0", "cs:bank:2", "cs:farm:3", "cs:guest:0", "hm:party:4"),
            observation.records.map { it.recordKey })

        val party = observation.records.single { it.recordKey == "cs:party:0" }
        assertEquals(SaveContainer.PARTY, party.container)
        assertEquals(1, party.position)
        assertEquals(50L, party.nativeSpeciesId)
        assertEquals("Agumon", party.storedName)
        assertEquals(12, party.level)
        assertEquals(3, party.personalityId)
        assertEquals(12345L, party.totalExp)
        assertEquals(listOf(12345L), party.nativeParameters?.expCounters)
        assertEquals(7L, party.identityCandidate)
        assertEquals("cs-uid:7", party.nativeIdentity)
        assertEquals(1200, party.nativeParameters?.hp)
        assertEquals(1200, party.nativeParameters?.maxHp) // displayed HP = stored baseHP x 10
        assertEquals(300, party.nativeParameters?.mp)
        assertEquals(300, party.nativeParameters?.maxMp)
        assertEquals(400, party.nativeParameters?.attack)
        assertEquals(350, party.nativeParameters?.defense)
        assertEquals(300, party.nativeParameters?.spirit)
        assertEquals(280, party.nativeParameters?.speed)
        assertEquals(25, party.nativeParameters?.aptitude)
        assertEquals(55f, party.bondRaw)
        assertEquals(1, party.nativeParameters?.saveBlock)
        assertArrayEquals(fixtures().csParty, Base64.getDecoder().decode(party.nativeRecordBase64))

        val bank = observation.records.single { it.recordKey == "cs:bank:2" }
        assertEquals(SaveContainer.BANK, bank.container)
        assertEquals(3, bank.position)
        assertEquals(8L, bank.identityCandidate)
        assertArrayEquals(fixtures().csBank, Base64.getDecoder().decode(bank.nativeRecordBase64))

        val farm = observation.records.single { it.recordKey == "cs:farm:3" }
        assertEquals(SaveContainer.FARM, farm.container)
        assertEquals(4, farm.position)
        assertEquals(0x244, Base64.getDecoder().decode(farm.nativeRecordBase64).size)
        assertTrue(RecordIssue.FARM_OWNERSHIP_UNVERIFIED in farm.issues)

        val guest = observation.records.single { it.recordKey == "cs:guest:0" }
        assertEquals(SaveContainer.UNASSIGNED, guest.container)
        assertEquals(1, guest.position)
        assertTrue(RecordIssue.GUEST_RECORD in guest.issues)

        val hm = observation.records.single { it.recordKey == "hm:party:4" }
        assertEquals(100L, hm.identityCandidate)
        assertEquals("hm-uid:100", hm.nativeIdentity)
        assertEquals(30, hm.level)

        // The HM record must live at 0xB010 + 0x617A0 + party offset + 4 slots on Switch.
        assertEquals(0x9E23C + 4 * 0x240, CyberSleuthFixtures.CS_BLOCK_BASE + CyberSleuthFixtures.SWITCH_STRIDE +
            CyberSleuthFixtures.PARTY_STORY_OFFSET + 4 * 0x240)
    }

    @Test fun pcContainerDecryptsToTheSameRoster() {
        val fromSwitch = reader.read(fixtures().switchContainer())
        val fromPc = reader.read(fixtures().pcContainer())
        assertEquals(CyberSleuthSaveReader.GAME_ID, fromPc.gameId)
        assertEquals(fromSwitch.records.size, fromPc.records.size)
        assertEquals(fromSwitch.records.map { it.recordKey }, fromPc.records.map { it.recordKey })
        assertEquals(fromSwitch.records.map { it.storedName to it.level }, fromPc.records.map { it.storedName to it.level })
        assertEquals(fromSwitch.records.map { it.nativeIdentity }, fromPc.records.map { it.nativeIdentity })
        assertEquals(fromSwitch.records.map { it.nativeRecordBase64 }, fromPc.records.map { it.nativeRecordBase64 })
        assertEquals(843568, fixtures().pcContainer().size)
        assertEquals(843600, fixtures().switchContainer().size)
    }

    @Test fun onlyFilledRecordsAreReported() {
        val emptyRecord = CyberSleuthFixtures.record(uniqueId = 3).also { it[0] = 0 }
        val image = CyberSleuthFixtures.switchImage(listOf(
            CyberSleuthFixtures.placed(0, CyberSleuthSlotKind.PARTY, 0, emptyRecord),
            CyberSleuthFixtures.placed(0, CyberSleuthSlotKind.BANK, 0, ByteArray(0x240)),
        ))
        assertTrue(reader.read(image).records.isEmpty())
    }

    @Test fun unknownSpeciesIsReadAndFlaggedNotRejected() {
        assertFalse(CyberSleuthGameData.isKnownSpecies(900))
        val modded = CyberSleuthFixtures.record(speciesId = 900, name = "Moddedmon", uniqueId = 3,
            totals = intArrayOf(100, 10, 10, 10, 10, 10))
        val observation = reader.read(CyberSleuthFixtures.switchImage(listOf(
            CyberSleuthFixtures.placed(0, CyberSleuthSlotKind.BANK, 0, modded),
        )))
        val record = observation.records.single()
        assertEquals(900L, record.nativeSpeciesId)
        assertEquals("Moddedmon", record.storedName)
        assertTrue(RecordIssue.IMPLAUSIBLE_VALUES in record.issues)
        assertArrayEquals(modded, Base64.getDecoder().decode(record.nativeRecordBase64))
    }

    @Test fun recordWithoutIdentityStaysReadable() {
        val anonymous = CyberSleuthFixtures.record(uniqueId = 0)
        val record = reader.read(CyberSleuthFixtures.switchImage(listOf(
            CyberSleuthFixtures.placed(0, CyberSleuthSlotKind.PARTY, 0, anonymous),
        ))).records.single()
        assertNull(record.nativeIdentity)
        assertEquals(0L, record.identityCandidate)
        assertTrue(RecordIssue.MISSING_IDENTITY in record.issues)
    }

    @Test fun emptyImageReadsAsAnEmptyRoster() {
        val observation = reader.read(CyberSleuthFixtures.switchImage())
        assertTrue(observation.records.isEmpty())
        assertEquals(CyberSleuthSaveReader.GAME_ID, observation.gameId)
        val pcObservation = reader.read(CyberSleuthFixtures.pcImage())
        assertTrue(pcObservation.records.isEmpty())
    }

    @Test fun registryDetectsBothCyberSleuthContainers() {
        val registry = SaveReaderRegistry()
        val switchObservation = registry.read(fixtures().switchContainer().inputStream())
        assertEquals(CyberSleuthSaveReader.GAME_ID, switchObservation.gameId)
        val pcObservation = registry.read(fixtures().pcContainer().inputStream())
        assertEquals(CyberSleuthSaveReader.GAME_ID, pcObservation.gameId)
        assertEquals(5, pcObservation.records.size)
    }

    @Test fun unexpectedLengthIsRejected() {
        for (length in listOf(720, 843567, 843601, 0)) {
            try {
                reader.read(ByteArray(length))
                fail("Expected a rejection for $length bytes")
            } catch (expected: SaveReadException) {
                assertEquals(SaveReadFailure.UNSUPPORTED_FORMAT, expected.reason)
            }
        }
    }

    @Test fun pcContainerThatDoesNotDecryptSanelyIsRejected() {
        val random = ByteArray(843568)
        Random(42).nextBytes(random)
        try {
            reader.read(random)
            fail("Expected a container rejection")
        } catch (expected: SaveReadException) {
            assertEquals(SaveReadFailure.INVALID_CONTAINER, expected.reason)
        }
    }

    @Test fun inputBytesAreNotMutatedByReading() {
        val container = fixtures().pcContainer()
        val snapshot = container.copyOf()
        reader.read(container)
        assertArrayEquals(snapshot, container)
    }

    @Test fun shippedSpeciesAndSkillDataLoads() {
        assertEquals("Agumon", CyberSleuthGameData.name(50))
        assertEquals("(None)", CyberSleuthGameData.name(0))
        assertEquals("(Empty)", CyberSleuthGameData.name(65535))
        assertTrue(CyberSleuthGameData.isKnownSpecies(50))
        assertTrue(CyberSleuthGameData.isKnownSpeciesId(0))
        assertTrue(CyberSleuthGameData.isKnownSpeciesId(65535))
        assertFalse(CyberSleuthGameData.isKnownSpecies(900))
        assertEquals("Attack (1)", CyberSleuthGameData.skillName(1))
        assertNull(CyberSleuthGameData.name(999999))
    }

    @Test fun profileConstantsAreStable() {
        assertEquals("digimon_story_cyber_sleuth_ce", CyberSleuthSaveReader.GAME_ID)
        assertEquals("cyber-sleuth-ce-v1", CyberSleuthSaveReader.PROFILE)
        assertEquals(1, CyberSleuthSaveReader.CODEC_VERSION)
        assertEquals(11, CyberSleuthSaveReader.PARTY_COUNT)
        assertEquals(300, CyberSleuthSaveReader.BANK_COUNT)
        assertEquals(50, CyberSleuthSaveReader.FARM_COUNT)
        assertEquals(2, CyberSleuthSaveReader.GUEST_COUNT)
    }
}
