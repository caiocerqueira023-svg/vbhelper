package com.tamerslab.hardware.vpet.write

import com.tamerslab.hardware.vpet.VpetModel

/**
 * Encoder for the **DM20 copy-send** frame (Digital Monster Ver.20th).
 *
 * Evidence: the frame is derived from DMComm-Python `lib/dmcomm/protocol/dm20.py` (MIT), class
 * `BattleOrCopy` with `mode = MODE_SEND = 1` and `turn = 1`, and cross-checked against published
 * real "Copy Get" DigiROMs for the DM20 (Humulos DM20 DigiROMs page, e.g.
 * `V1-0C02-1207-810E-03AE-000E-000E-000E-000E-000E-@000E` = Blitz Greymon copymon, tamer BLGR).
 * Those published frames have the same 10-word shape and the same turn/mode/version word, and
 * they **carry the Digimon attribute** in w4 (`03AE` = index 14 + attribute 2), which the
 * DMComm high-level `MODE_SEND` model zeroes. This encoder follows the published frames: the
 * attribute from the read profile is sent when known (0 when null).
 *
 * The derivation is recorded word by word in `analysis/vpet-rea/WRITE_PROTOCOL_SPEC.md` §3 and was
 * **never validated on a physical device**; that is why the compatibility checker answers
 * [VpetCompatibility.Experimental] and the write session only sends after an explicit
 * `allowExperimental = true`.
 *
 * Frame (10 words, checksum digit on the high nibble of the last word):
 * - w1, w2: Tamer name words, `0x0101` when no name is sent (the copy frame does not carry the
 *   Digimon name);
 * - w3: `(turn == 1 ? 1 shl 15 : 0) | (pattern 0 shl 10) | (MODE_SEND 1 shl 8) |
 *   ((version and 0xF) shl 4) | 0xE`;
 * - w4: `(index shl 6) | (attribute shl 4) | 0xE`, attribute 0 when the read did not decode one;
 * - w5..w9: `0x000E` (sprites, power and rear fields are inactive in a copy);
 * - w10: `0x000E` with checksum target 0, i.e. the checksum nibble is chosen so the sum of all
 *   nibbles modulo 16 is 0.
 *
 * **A read payload is not a command.** Only the provenance fields [VpetTransferProfile.sourceVersion],
 * [VpetTransferProfile.sourceIndex] and [VpetTransferProfile.attribute] are used; `payloadHex` is
 * never inspected, patched or replayed.
 *
 * Every other model returns no commands: there is no documented builder for them, and this
 * frame must not be extrapolated.
 */
object Dm20CopyEncoder : VpetWriteEncoder {

    /** DMComm `MODE_SEND`: copy send. */
    const val MODE_SEND = 1

    /** DMComm turn 1: this side speaks first. */
    const val TURN_SEND = 1

    /** DMComm `ROSTER_SIZE`: the DM20 species table has 134 slots (0..133). */
    const val ROSTER_SIZE = 134

    /** Lowest sendable species index: index 0 means "the device hides its species". */
    const val MIN_SEND_INDEX = 1

    /** Highest sendable species index (inclusive); matches `ROSTER_SIZE - 1`. */
    const val MAX_SEND_INDEX = ROSTER_SIZE - 1

    /** Default Tamer-name word used by DMComm when no name is sent. */
    private const val DEFAULT_NAME_WORD = 0x0101

    /** Low-nibble marker DMComm writes into every word of `BattleOrCopy`. */
    private const val MARKER = 0xE

    /** Checksum target of the copy-send frame: the nibble sum must be 0 modulo 16. */
    private const val CHECKSUM_TARGET = 0

    /** w3 bit 15: turn 1 (this side sends first). */
    private const val TURN_FIRST_BIT = 1 shl 15

    /** Number of `0x000E` filler words (w5..w9) between the index word and the checksum word. */
    private const val FILLER_WORDS = 5

    override fun encode(profile: VpetTransferProfile, targetModel: VpetModel): List<String> {
        if (targetModel != VpetModel.DM20) return emptyList()
        if (profile.sourceIndex !in MIN_SEND_INDEX..MAX_SEND_INDEX) return emptyList()
        if (profile.sourceVersion !in 0..0xF) return emptyList()
        // A decoded attribute is always 0..3; anything else is treated as "unknown" (0).
        val attribute = profile.attribute?.takeIf { it in 0..3 } ?: 0
        return listOf(buildCopySend(profile.sourceVersion, profile.sourceIndex, attribute))
    }

    /**
     * Builds the single DigiROM text for a read profile.
     *
     * Callers are expected to have validated the model; [ClassicDigiRomBuilder] still validates
     * every word and digit. [attribute] is the decoded attribute (0..3), matching the published
     * DM20 copy frames; it defaults to 0 when the read did not decode one.
     */
    internal fun buildCopySend(version: Int, index: Int, attribute: Int = 0): String {
        require(index in MIN_SEND_INDEX..MAX_SEND_INDEX) { "index out of the DM20 roster: $index" }
        require(version in 0..0xF) { "version must be 0..15: $version" }
        require(attribute in 0..3) { "attribute must be 0..3: $attribute" }
        val builder = ClassicDigiRomBuilder(signalType = 'V', turn = TURN_SEND)
        builder.addWord(DEFAULT_NAME_WORD) // w1
        builder.addWord(DEFAULT_NAME_WORD) // w2
        val orderBit = if (TURN_SEND == 1) TURN_FIRST_BIT else 0
        builder.addWord(
            orderBit or (MODE_SEND shl 8) or ((version and 0xF) shl 4) or MARKER, // w3
        )
        builder.addWord((index shl 6) or (attribute shl 4) or MARKER) // w4: index + attribute
        repeat(FILLER_WORDS) {
            builder.addWord(MARKER) // w5..w9
        }
        builder.addWord(MARKER, checksumTarget = CHECKSUM_TARGET) // w10
        return builder.build()
    }
}
