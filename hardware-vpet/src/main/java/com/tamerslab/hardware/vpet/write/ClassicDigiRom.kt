package com.tamerslab.hardware.vpet.write

/*
 * Classic (16-bit words) DigiROM text format.
 *
 * Sources, both recorded in `analysis/vpet-rea/WRITE_PROTOCOL_SPEC.md` §2 and §3:
 * - the user's protocol research (`digimon_acom_btcom_wificom_pesquisa.md` §18), which documents
 *   the `V<t>-<word>-<word>...` syntax, the `@` checksum-digit marker and the `^` masked-copy
 *   marker;
 * - DMComm-Python `lib/dmcomm/protocol/digirom.py` (MIT), whose `ClassicCommandSegment` and
 *   `ClassicDigiROM._pre_send` are the reference implementation of the checksum rule ported here.
 *
 * The text form is `<signal><turn>-<word>-<word>-...`, where:
 * - `<signal>` is one character of the signal family (`V` for the 2-contact V-Pets, `X`/`Y` for
 *   the other classic families; DMComm `parse_command` also accepts the two-character `IC`,
 *   which cannot be represented by this single-character builder);
 * - `<turn>` is `1` when this side sends first and `2` when it answers first;
 * - each `<word>` is a 16-bit word printed as four uppercase hex digits.
 *
 * Checksum rule (`_pre_send`): the sum of the nibbles of every word sent so far is accumulated
 * modulo 16. A word marked with `@<target>` has its checksum nibble cleared before summing, and
 * afterwards that nibble is set to `(target - accumulatedSum) mod 16`, so the accumulated sum
 * becomes `target`. This builder receives the target directly (via [ClassicDigiRomSegment]) and
 * serializes the already-computed digit: no `@` marker is emitted, exactly like the read
 * DigiROMs this project already sends. The `^` masked-copy marker is part of the documented
 * grammar but is not used by the DM20 copy-send frame, so it is not generated here.
 */

/**
 * One 16-bit word of a classic DigiROM.
 *
 * @property word the 16-bit value (0..0xFFFF).
 * @property checksumTarget when not null, this word carries a checksum digit (the `@<digit>`
 *   marker in the text form) and the digit is computed so the accumulated nibble sum modulo 16
 *   reaches this target, which must be 0..15.
 * @property checkDigitBitOffset LSB position of the 4-bit checksum field inside [word]:
 *   `12` is the high nibble (`@` as the first of the four digits), `8`, `4` and `0` correspond
 *   to the other positions the `@` marker can take in a four-digit word.
 */
data class ClassicDigiRomSegment(
    val word: Int,
    val checksumTarget: Int? = null,
    val checkDigitBitOffset: Int = ClassicDigiRomBuilder.DEFAULT_CHECK_DIGIT_BIT_OFFSET,
) {
    init {
        require(word in 0..0xFFFF) { "word must be a 16-bit value: $word" }
        require(checksumTarget == null || checksumTarget in 0..0xF) {
            "checksumTarget must be 0..15: $checksumTarget"
        }
        require(checkDigitBitOffset in CHECK_DIGIT_OFFSETS) {
            "checkDigitBitOffset must be one of $CHECK_DIGIT_OFFSETS: $checkDigitBitOffset"
        }
    }

    internal companion object {
        /** Positions where a 4-bit checksum field fits inside a 16-bit word. */
        val CHECK_DIGIT_OFFSETS = listOf(12, 8, 4, 0)
    }
}

/**
 * Sequential builder for a classic DigiROM command.
 *
 * Build the DM20 copy-send frame through [Dm20CopyEncoder] rather than by hand; this class is
 * the documented, testable primitive under it.
 *
 * Every value is validated: an invalid word, checksum digit or digit position throws
 * [IllegalArgumentException] instead of producing a frame that could reach a device.
 */
class ClassicDigiRomBuilder(
    signalType: Char,
    private val turn: Int,
) {
    private val signalType: Char = signalType.uppercaseChar()
    private val segments = ArrayList<ClassicDigiRomSegment>()

    init {
        require(this.signalType in CLASSIC_SIGNAL_TYPES) {
            "signalType must be one of the classic 16-bit families $CLASSIC_SIGNAL_TYPES: $signalType"
        }
        require(turn in 1..2) { "turn must be 1 (sends first) or 2 (answers first): $turn" }
    }

    /** Appends one plain word, or a word carrying a checksum digit when [checksumTarget] is set. */
    fun addWord(word: Int, checksumTarget: Int? = null) {
        segments.add(ClassicDigiRomSegment(word = word, checksumTarget = checksumTarget))
    }

    /**
     * Appends a segment with an explicit checksum-digit position (see [ClassicDigiRomSegment]).
     * [addWord] is the shorthand for the usual high-nibble position.
     */
    fun addSegment(segment: ClassicDigiRomSegment) {
        segments.add(segment)
    }

    /**
     * Serializes the words and applies the accumulated nibble checksum.
     *
     * The builder itself is not mutated, so [build] may be called more than once.
     *
     * @throws IllegalArgumentException when no words were added.
     */
    fun build(): String {
        require(segments.isNotEmpty()) { "At least one word is required to build a DigiROM." }
        val text = StringBuilder()
        text.append(signalType).append(turn)
        var checksum = 0
        for (segment in segments) {
            var bits = segment.word and WORD_MASK
            val target = segment.checksumTarget
            if (target != null) {
                // The checksum nibble is cleared before summing, like DMComm `_pre_send`.
                bits = bits and (CHECK_DIGIT_MASK shl segment.checkDigitBitOffset).inv()
            }
            for (nibble in 0 until NIBBLES_PER_WORD) {
                checksum += (bits shr (4 * nibble)) and 0xF
            }
            checksum %= 16
            if (target != null) {
                val digit = Math.floorMod(target - checksum, 16)
                bits = bits or (digit shl segment.checkDigitBitOffset)
                checksum = target
            }
            text.append('-').append(formatWord(bits))
        }
        return text.toString()
    }

    companion object {
        /** LSB position of the high nibble, the default `@` position in the text form. */
        const val DEFAULT_CHECK_DIGIT_BIT_OFFSET = 12

        /**
         * Signal families that DMComm routes to `ClassicDigiROM` and that fit in one character.
         * `IC` is also a classic family in DMComm, but it needs two characters and therefore
         * cannot be selected through this builder.
         */
        val CLASSIC_SIGNAL_TYPES = setOf('V', 'X', 'Y')

        private const val WORD_MASK = 0xFFFF
        private const val CHECK_DIGIT_MASK = 0xF
        private const val NIBBLES_PER_WORD = 4

        /** Four uppercase hex digits, independent of the device locale. */
        private fun formatWord(word: Int): String =
            (word and WORD_MASK).toString(16).uppercase().padStart(4, '0')
    }
}
