package com.tamerslab.hardware.vpet.write

import com.tamerslab.hardware.vpet.VpetModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins the DM20 copy-send frame derived from DMComm-Python `dm20.py` (`BattleOrCopy`,
 * `MODE_SEND = 1`, `turn = 1`); see `analysis/vpet-rea/WRITE_PROTOCOL_SPEC.md` §3.
 *
 * These tests do not prove anything about a physical device: the frame is documented in
 * community code and was never observed on hardware.
 */
class Dm20CopyEncoderTest {

    private fun profile(
        index: Int = 4,
        version: Int = 3,
        modelKey: String = "dm20",
        modelLabel: String = "Digital Monster Ver.20th",
        name: String? = "Greymon",
        attribute: Int? = 0,
        payloadHex: String = "0301 0D0F 030E 010E 000E 640E 000E 000E 000E 0000",
    ): VpetTransferProfile = VpetTransferProfile(
        sourceModelKey = modelKey,
        sourceModelLabel = modelLabel,
        sourceVersion = version,
        sourceIndex = index,
        name = name,
        stage = 2,
        attribute = attribute,
        power = 100,
        payloadHex = payloadHex,
        readAtMillis = 1_700_000_000_000L,
    )

    private fun nibbleSum(word: Int): Int =
        ((word shr 12) and 0xF) + ((word shr 8) and 0xF) + ((word shr 4) and 0xF) + (word and 0xF)

    private fun hex4(word: Int): String = (word and 0xFFFF).toString(16).uppercase().padStart(4, '0')

    private fun wordsOf(frame: String): List<Int> = frame.substringAfter('-').split('-').map { it.toInt(16) }

    @Test
    fun documentedConstantsMatchDmcomm() {
        assertEquals(1, Dm20CopyEncoder.MODE_SEND)
        assertEquals(1, Dm20CopyEncoder.TURN_SEND)
        assertEquals(134, Dm20CopyEncoder.ROSTER_SIZE)
        assertEquals(133, Dm20CopyEncoder.MAX_SEND_INDEX)
        assertEquals(1, Dm20CopyEncoder.MIN_SEND_INDEX)
    }

    @Test
    fun canonicalFrameForIndexFourVersionThreeIsDerivedAndPinned() {
        val encoded = Dm20CopyEncoder.encode(profile(index = 4, version = 3), VpetModel.DM20)

        assertEquals("a copy-send is one DigiROM command", 1, encoded.size)
        val frame = encoded.single()
        val prefixWords = "0101-0101-813E-010E-000E-000E-000E-000E-000E"
        val prefix = "V1-$prefixWords-"
        assertTrue("unexpected frame: $frame", frame.startsWith(prefix))

        // Derive w10 from the nibble sum of the other nine words plus the 0x000E payload of w10
        // itself (the checksum digit is zeroed before summing, DMComm `_pre_send`).
        val prefixChecksum = prefixWords.split('-').fold(0) { sum, word -> sum + nibbleSum(word.toInt(16)) }
        val lastWordPayload = 0x000E
        val checksum = (prefixChecksum + nibbleSum(lastWordPayload)) % 16
        val expectedDigit = (16 - checksum) % 16
        val expectedLastWord = lastWordPayload or (expectedDigit shl 12)
        assertEquals(
            "the checksum digit is the high nibble of w10; the 0x000E payload must stay intact",
            hex4(expectedLastWord),
            frame.removePrefix(prefix),
        )
        assertTrue("the last word must be 0x000E with a checksum digit", frame.endsWith(hex4(expectedLastWord)))

        // Derived frame for index 4 / version 3: 115 + 14 nibbles -> digit (0 - 1) mod 16 = 0xF.
        assertEquals(
            "V1-0101-0101-813E-010E-000E-000E-000E-000E-000E-F00E",
            frame,
        )
        assertEquals("checksum target 0: nibble sum must be 0 modulo 16", 0, wordsOf(frame).sumOf { nibbleSum(it) } % 16)
    }

    @Test
    fun wordsFollowTheDocumentedBattleOrCopyLayout() {
        val frame = Dm20CopyEncoder.encode(profile(index = 4, version = 3), VpetModel.DM20).single()
        val words = wordsOf(frame)
        assertEquals("the copy-send frame has 10 words", 10, words.size)

        assertEquals(0x0101, words[0]) // w1: default Tamer name
        assertEquals(0x0101, words[1]) // w2: default Tamer name
        assertEquals( // w3: turn bit | mode | version | 0xE marker
            (1 shl 15) or (Dm20CopyEncoder.MODE_SEND shl 8) or (3 shl 4) or 0xE,
            words[2],
        )
        assertEquals((4 shl 6) or 0xE, words[3]) // w4: index only, attribute inactive
        for (index in 4..8) {
            assertEquals("w${index + 1} must be the 0x000E filler", 0x000E, words[index])
        }
        assertEquals(0x000E, words[9] and 0x0FFF) // w10: payload intact, digit in the high nibble
    }

    @Test
    fun versionIsEncodedInTheLowNibbleOfTheVersionField() {
        for (version in 0..15) {
            val words = wordsOf(Dm20CopyEncoder.encode(profile(version = version), VpetModel.DM20).single())
            assertEquals("version $version", version, (words[2] shr 4) and 0xF)
            assertEquals("version $version must keep the mode bits", Dm20CopyEncoder.MODE_SEND, (words[2] shr 8) and 0x3)
            assertEquals("version $version must keep the turn bit", 1, (words[2] shr 15) and 0x1)
        }
    }

    @Test
    fun firstAndLastRosterIndicesAreAccepted() {
        val first = wordsOf(Dm20CopyEncoder.encode(profile(index = 1, version = 0), VpetModel.DM20).single())
        assertEquals((1 shl 6) or 0xE, first[3])
        assertEquals(0x810E, first[2]) // version 0

        val last = wordsOf(Dm20CopyEncoder.encode(profile(index = 133, version = 15), VpetModel.DM20).single())
        assertEquals((133 shl 6) or 0xE, last[3])
        assertEquals(0x81FE, last[2]) // version 15
    }

    @Test
    fun otherTargetModelsProduceNoCommands() {
        for (model in VpetModel.entries) {
            if (model == VpetModel.DM20) continue
            assertEquals(
                "no documented write protocol exists for ${model.displayName}",
                emptyList<String>(),
                Dm20CopyEncoder.encode(profile(), model),
            )
        }
    }

    @Test
    fun hiddenSpeciesProducesNoCommands() {
        assertEquals(emptyList<String>(), Dm20CopyEncoder.encode(profile(index = 0), VpetModel.DM20))
    }

    @Test
    fun indicesOutsideTheRosterProduceNoCommands() {
        assertEquals(emptyList<String>(), Dm20CopyEncoder.encode(profile(index = 134), VpetModel.DM20))
        assertEquals(emptyList<String>(), Dm20CopyEncoder.encode(profile(index = 255), VpetModel.DM20))
        assertEquals(emptyList<String>(), Dm20CopyEncoder.encode(profile(index = -1), VpetModel.DM20))
    }

    @Test
    fun versionsOutsideTheFourBitFieldProduceNoCommands() {
        assertEquals(emptyList<String>(), Dm20CopyEncoder.encode(profile(version = 16), VpetModel.DM20))
        assertEquals(emptyList<String>(), Dm20CopyEncoder.encode(profile(version = -1), VpetModel.DM20))
    }

    @Test
    fun readPayloadAndNameAreNeverReplayed() {
        val withPayload = Dm20CopyEncoder.encode(profile(name = "Greymon", payloadHex = "DEAD BEEF 0000"), VpetModel.DM20)
        val withoutPayload = Dm20CopyEncoder.encode(profile(name = null, payloadHex = ""), VpetModel.DM20)

        assertEquals("a read payload is provenance, not a command", withPayload, withoutPayload)
        assertTrue("the stop command is not a write frame", withPayload.none { it == "0" })
    }

    @Test
    fun everyAcceptedFrameCarriesAZeroNibbleChecksum() {
        for (index in listOf(1, 2, 4, 64, 132, 133)) {
            for (version in listOf(0, 3, 5, 9, 15)) {
                val words = wordsOf(Dm20CopyEncoder.encode(profile(index = index, version = version), VpetModel.DM20).single())
                assertEquals(0, words.sumOf { nibbleSum(it) } % 16)
            }
        }
    }

    @Test
    fun attributeFromTheReadIsEncodedInTheIndexWord() {
        // Published copy frames carry the attribute next to the index (e.g. Blitz Greymon
        // "V1-...-810E-03AE-..." = index 14, attribute 2/Virus).
        val virus = wordsOf(Dm20CopyEncoder.encode(profile(index = 4, version = 3, attribute = 2), VpetModel.DM20).single())
        assertEquals((4 shl 6) or (2 shl 4) or 0xE, virus[3])

        val unknown = wordsOf(Dm20CopyEncoder.encode(profile(index = 4, version = 3, attribute = null), VpetModel.DM20).single())
        assertEquals((4 shl 6) or 0xE, unknown[3])

        for (attribute in 0..3) {
            val words = wordsOf(
                Dm20CopyEncoder.encode(profile(index = 7, version = 1, attribute = attribute), VpetModel.DM20).single(),
            )
            assertEquals("attribute $attribute", attribute, (words[3] shr 4) and 0x3)
        }
    }

    @Test
    fun publishedCopyGetFramesShareOurLayoutExceptTheTamerName() {
        // Real DM20 "Copy Get" DigiROMs published by Humulos (used with NacaSerial to inject a
        // copymon, e.g. for jogress). They are the strongest available evidence for this frame.
        val published = listOf(
            "V1-0C02-1207-810E-03AE-000E-000E-000E-000E-000E-@000E", // Blitz Greymon, version A
            "V1-1203-0107-811E-07DE-000E-000E-000E-000E-000E-@000E", // Cres Garurumon, version B
            "V1-0501-0907-812E-0F8E-000E-000E-000E-000E-000E-@000E", // Aegisdramon, version C
        )
        for (text in published) {
            val publishedWords = wordsOf(text.replace("@", ""))
            assertEquals("published frame must have 10 words", 10, publishedWords.size)

            // w3: turn 1 + MODE_SEND + version; w4: index + attribute.
            val version = (publishedWords[2] shr 4) and 0xF
            val index = publishedWords[3] shr 6
            val attribute = (publishedWords[3] shr 4) and 0x3
            val ours = wordsOf(
                Dm20CopyEncoder.encode(
                    profile(index = index, version = version, attribute = attribute),
                    VpetModel.DM20,
                ).single(),
            )

            assertEquals("version from $text", publishedWords[2], ours[2])
            assertEquals("index+attribute from $text", publishedWords[3], ours[3])
            for (word in 4..8) {
                assertEquals("filler w${word + 1} from $text", publishedWords[word], ours[word])
            }
            // Only the Tamer-name words (w1/w2) and the computed checksum digit differ.
            assertEquals(0x000E, ours[9] and 0x0FFF)
            assertEquals(0, ours.sumOf { nibbleSum(it) } % 16)
        }
    }
}
