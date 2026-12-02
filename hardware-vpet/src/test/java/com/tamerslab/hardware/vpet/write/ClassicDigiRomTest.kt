package com.tamerslab.hardware.vpet.write

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * Pins the classic DigiROM builder against DMComm-Python's reference algorithm
 * (`ClassicDigiROM._pre_send`) and against the syntax documented in
 * `analysis/vpet-rea/WRITE_PROTOCOL_SPEC.md` §2.
 */
class ClassicDigiRomTest {

    private fun nibbleSum(word: Int): Int =
        ((word shr 12) and 0xF) + ((word shr 8) and 0xF) + ((word shr 4) and 0xF) + (word and 0xF)

    private fun nibbleSum(words: List<Int>): Int = words.sumOf { nibbleSum(it) }

    private fun hex4(word: Int): String = (word and 0xFFFF).toString(16).uppercase().padStart(4, '0')

    private fun wordsOf(frame: String): List<Int> {
        assertTrue("frame must carry at least one word: $frame", frame.contains('-'))
        return frame.substringAfter('-').split('-').map { it.toInt(16) }
    }

    @Test
    fun buildsTheDocumentedSimpleCodeLiterally() {
        val builder = ClassicDigiRomBuilder(signalType = 'V', turn = 1)
        builder.addWord(0xFC03)
        builder.addWord(0xFD02)

        assertEquals("V1-FC03-FD02", builder.build())
    }

    @Test
    fun signalIsSerializedUppercaseAndTurnIsKept() {
        val sender = ClassicDigiRomBuilder(signalType = 'v', turn = 1)
        sender.addWord(0xFC03)
        assertEquals("V1-FC03", sender.build())

        val responder = ClassicDigiRomBuilder(signalType = 'V', turn = 2)
        responder.addWord(0xFC03)
        assertEquals("V2-FC03", responder.build())
    }

    @Test
    fun dm20CopySendFrameReachesChecksumTargetZero() {
        val words = listOf(0x0101, 0x0101, 0x813E, 0x010E, 0x000E, 0x000E, 0x000E, 0x000E, 0x000E)
        val builder = ClassicDigiRomBuilder(signalType = 'V', turn = 1)
        for (word in words) builder.addWord(word)
        builder.addWord(0x000E, checksumTarget = 0)

        val frame = builder.build()

        // Derived with DMComm `_pre_send`: w1..w9 sum to 115 (3 mod 16); w10 contributes the
        // nibbles of its 0x000E payload (14) after clearing the digit, so the accumulated sum is
        // 1 mod 16 and the digit is (0 - 1) mod 16 = 0xF. The total nibble sum is 144 = 9 * 16.
        assertEquals("V1-0101-0101-813E-010E-000E-000E-000E-000E-000E-F00E", frame)
        val built = wordsOf(frame)
        assertEquals(0, nibbleSum(built) % 16)
        assertEquals(0xF, (built.last() shr 12) and 0xF)
    }

    @Test
    fun checksumDigitOnlyChangesTheDesignatedNibble() {
        val builder = ClassicDigiRomBuilder(signalType = 'V', turn = 1)
        builder.addWord(0x123E, checksumTarget = 0)

        val frame = builder.build()
        val built = wordsOf(frame).single()

        // The checksum digit is cleared before summing: 0x123E -> 0x023E. Nibbles 0+2+3+E = 19,
        // i.e. 3 mod 16, so digit = (0 - 3) mod 16 = 0xD -> 0xD23E (total 32 = 2 * 16).
        assertEquals("V1-D23E", frame)
        assertEquals("the low three nibbles must be preserved", 0x23E, built and 0x0FFF)
        assertEquals(0, nibbleSum(built) % 16)
    }

    @Test
    fun customChecksumOffsetPreservesEveryOtherNibble() {
        val builder = ClassicDigiRomBuilder(signalType = 'V', turn = 1)
        builder.addSegment(
            ClassicDigiRomSegment(word = 0x123E, checksumTarget = 0, checkDigitBitOffset = 8),
        )

        val frame = builder.build()
        val built = wordsOf(frame).single()

        // Bits 8..11 are the checksum field: 0x123E -> 0x103E before summing (1+0+3+E = 18).
        // digit = (0 - 2) mod 16 = 0xE -> 0x1E3E.
        assertEquals("V1-1E3E", frame)
        assertEquals("only bits 8..11 may change", 0x103E, built and 0xF0FF)
        assertEquals(0, nibbleSum(built) % 16)
    }

    @Test
    fun buildDoesNotChangeTheBuilderSoItCanBeRepeated() {
        val builder = ClassicDigiRomBuilder(signalType = 'V', turn = 1)
        builder.addWord(0x0101)
        builder.addWord(0x000E, checksumTarget = 0)

        assertEquals(builder.build(), builder.build())
    }

    @Test
    fun rejectsInvalidTurn() {
        assertThrows(IllegalArgumentException::class.java) { ClassicDigiRomBuilder('V', 0) }
        assertThrows(IllegalArgumentException::class.java) { ClassicDigiRomBuilder('V', 3) }
    }

    @Test
    fun rejectsUnknownSignalTypes() {
        assertThrows(IllegalArgumentException::class.java) { ClassicDigiRomBuilder('Z', 1) }
        // "C" belongs to the words/DigiROM protocol in DMComm, not to the classic 16-bit one.
        assertThrows(IllegalArgumentException::class.java) { ClassicDigiRomBuilder('C', 1) }
    }

    @Test
    fun rejectsInvalidWordsAndChecksumValues() {
        val builder = ClassicDigiRomBuilder(signalType = 'V', turn = 1)
        assertThrows(IllegalArgumentException::class.java) { builder.addWord(0x10000) }
        assertThrows(IllegalArgumentException::class.java) { builder.addWord(-1) }
        assertThrows(IllegalArgumentException::class.java) { builder.addWord(0x000E, checksumTarget = 16) }
        assertThrows(IllegalArgumentException::class.java) { builder.addWord(0x000E, checksumTarget = -1) }
    }

    @Test
    fun rejectsInvalidSegmentDigitPositions() {
        assertThrows(IllegalArgumentException::class.java) {
            ClassicDigiRomSegment(word = 0x000E, checksumTarget = 0, checkDigitBitOffset = 11)
        }
    }

    @Test
    fun rejectsAnEmptyFrame() {
        val builder = ClassicDigiRomBuilder(signalType = 'V', turn = 1)
        assertThrows(IllegalArgumentException::class.java) { builder.build() }
    }

    @Test
    fun formatsEveryWordWithFourUppercaseHexDigits() {
        val builder = ClassicDigiRomBuilder(signalType = 'X', turn = 2)
        builder.addWord(0x0000)
        builder.addWord(0x000E)

        assertEquals("X2-0000-000E", builder.build())
    }

    @Test
    fun segmentKeepsTheDefaultHighNibbleOffset() {
        val segment = ClassicDigiRomSegment(word = 0x000E, checksumTarget = 0)
        assertEquals(12, segment.checkDigitBitOffset)
        assertEquals(hex4(0x000E), hex4(segment.word))
    }
}
