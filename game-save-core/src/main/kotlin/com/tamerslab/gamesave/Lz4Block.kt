package com.tamerslab.gamesave

/**
 * Raw LZ4 block format (not the framed format): token/literals/match sequences with 2-byte
 * little-endian match offsets and no checksums. The Switch Time Stranger save stores the
 * 3,097,152-byte payload as one raw block; the PC save stores the same bytes encrypted instead.
 */
object Lz4Block {
    private const val MIN_MATCH = 4
    private const val LAST_LITERALS = 5
    private const val HASH_BITS = 16
    private const val MAX_OFFSET = 65535

    /** Decodes one raw LZ4 block into [destination]; returns the decoded length. */
    fun decode(src: ByteArray, srcOffset: Int, srcLength: Int, destination: ByteArray): Int {
        require(srcLength >= 0 && srcOffset >= 0 && srcOffset + srcLength <= src.size) { "LZ4 source window is out of range" }
        var ip = srcOffset
        val end = srcOffset + srcLength
        var op = 0
        while (ip < end) {
            val token = src[ip++].toInt() and 0xFF
            var literalLength = token ushr 4
            if (literalLength == 15) {
                while (true) {
                    require(ip < end) { "Truncated LZ4 literal length" }
                    val next = src[ip++].toInt() and 0xFF
                    literalLength += next
                    if (next != 255) break
                }
            }
            require(ip + literalLength <= end) { "Truncated LZ4 literals" }
            require(op + literalLength <= destination.size) { "LZ4 block does not fit the destination" }
            src.copyInto(destination, op, ip, ip + literalLength)
            ip += literalLength
            op += literalLength
            if (ip >= end) break
            var matchLength = token and 0x0F
            if (matchLength == 15) {
                while (true) {
                    require(ip < end) { "Truncated LZ4 match length" }
                    val next = src[ip++].toInt() and 0xFF
                    matchLength += next
                    if (next != 255) break
                }
            }
            matchLength += MIN_MATCH
            require(ip + 1 < end) { "Truncated LZ4 match offset" }
            val offset = (src[ip].toInt() and 0xFF) or ((src[ip + 1].toInt() and 0xFF) shl 8)
            ip += 2
            require(offset != 0 && offset <= op) { "Invalid LZ4 match offset" }
            require(op + matchLength <= destination.size) { "LZ4 match exceeds the destination" }
            var from = op - offset
            repeat(matchLength) { destination[op++] = destination[from++] }
        }
        return op
    }

    /** Encodes one raw LZ4 block with a greedy hash-table compressor. */
    fun encode(src: ByteArray, srcOffset: Int = 0, srcLength: Int = src.size - srcOffset): ByteArray {
        require(srcLength >= 0 && srcOffset + srcLength <= src.size) { "LZ4 source window is out of range" }
        val out = ByteArray(encodeBound(srcLength))
        var op = 0
        val end = srcOffset + srcLength
        var anchor = srcOffset
        var ip = srcOffset
        val matchLimit = end - LAST_LITERALS
        if (srcLength < MIN_MATCH) {
            op = writeLastLiterals(out, op, src, anchor, end)
            return out.copyOf(op)
        }
        val hashTable = IntArray(1 shl HASH_BITS) { -1 }
        fun hash(at: Int): Int {
            val value = (src[at].toInt() and 0xFF) or ((src[at + 1].toInt() and 0xFF) shl 8) or
                ((src[at + 2].toInt() and 0xFF) shl 16) or ((src[at + 3].toInt() and 0xFF) shl 24)
            return ((value * -1640531535) ushr (32 - HASH_BITS)) and ((1 shl HASH_BITS) - 1)
        }
        while (ip < matchLimit) {
            val h = hash(ip)
            val candidate = hashTable[h]
            hashTable[h] = ip
            if (candidate >= srcOffset && ip - candidate in 1..MAX_OFFSET &&
                src[candidate].toInt() == src[ip].toInt()) {
                var length = 1
                while (ip + length < matchLimit && src[candidate + length] == src[ip + length]) length++
                if (length >= MIN_MATCH) {
                    val literalLength = ip - anchor
                    val matchCode = length - MIN_MATCH
                    out[op++] = (((if (literalLength >= 15) 15 else literalLength) shl 4) or
                        (if (matchCode >= 15) 15 else matchCode)).toByte()
                    if (literalLength >= 15) op = writeLengthExtension(out, op, literalLength - 15)
                    src.copyInto(out, op, anchor, ip)
                    op += literalLength
                    if (matchCode >= 15) op = writeLengthExtension(out, op, matchCode - 15)
                    val offset = ip - candidate
                    out[op++] = (offset and 0xFF).toByte()
                    out[op++] = ((offset ushr 8) and 0xFF).toByte()
                    ip += length
                    anchor = ip
                    continue
                }
            }
            ip++
        }
        op = writeLastLiterals(out, op, src, anchor, end)
        return out.copyOf(op)
    }

    fun encodeBound(length: Int): Int = length + length / 255 + 16

    private fun writeLastLiterals(out: ByteArray, at: Int, src: ByteArray, from: Int, to: Int): Int {
        var op = at
        val literalLength = to - from
        out[op++] = ((if (literalLength >= 15) 15 else literalLength) shl 4).toByte()
        if (literalLength >= 15) op = writeLengthExtension(out, op, literalLength - 15)
        src.copyInto(out, op, from, to)
        return op + literalLength
    }

    private fun writeLengthExtension(out: ByteArray, at: Int, remainingValue: Int): Int {
        var op = at
        var remaining = remainingValue
        while (remaining >= 255) { out[op++] = 255.toByte(); remaining -= 255 }
        out[op++] = remaining.toByte()
        return op
    }

    /** Ensures a compressed block decodes to exactly [expectedLength]. */
    fun requireDecodesTo(compressed: ByteArray, expectedLength: Int) {
        val scratch = ByteArray(expectedLength)
        val decoded = decode(compressed, 0, compressed.size, scratch)
        scratch.fill(0)
        require(decoded == expectedLength) { "LZ4 block decoded to $decoded bytes, expected $expectedLength" }
    }
}
