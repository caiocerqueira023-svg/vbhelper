package com.tamerslab.gamesave

import java.math.BigInteger
import java.security.MessageDigest

/**
 * Byte-exact port of the PC (Steam) Cyber Sleuth Complete Edition "save encryption".
 *
 * This is the game's own `dscs::encryptSaveFile` routine (exported by the executable and called by
 * DSCSModLoader), re-implemented in DSCSTools `MVGLTools/SaveFile.cpp`; this port follows the
 * reference implementation in `analysis/cs-sleuth/tools/cipher.py` (SPEC §3) line for line:
 *
 *  * one rotate pass over 16-byte blocks and one XOR/add pass over bytes;
 *  * decrypt = rotate then XOR, encrypt = XOR then rotate (the exact inverse);
 *  * all `uint32` arithmetic wraps at 32 bits;
 *  * the two 64x64→128-bit magic multiplies are computed with [BigInteger]
 *    (never with wrapping `Long`);
 *  * the size must be a multiple of 16 (the game's routine assumes it, SPEC §3.5).
 *
 * PC save files (`000N.bin`, 843 568 bytes) are obfuscated with [KEY_GAME] (`@Lilimon`); the
 * Switch save is plaintext and must never be passed through here. There is no checksum layer.
 */
object CyberSleuthCrypto {
    private const val MASK32 = 0xFFFF_FFFFL
    private const val MASK32_BIG = 0xFFFF_FFFFL

    /** Constant the per-file password is XORed with (SPEC §3.2). */
    const val STATIC_KEY = 0x1415_9265_3589_7932L

    /** uint64 little-endian read of `@Lilimon`, the key of `000N.bin` (the save itself). */
    const val KEY_GAME = 0x6E6F_6D69_6C69_4C40L

    /** uint64 little-endian read of `@Tokomon`, the key of `slot_000N.bin` (not edited here). */
    const val KEY_SLOT = 0x6E6F_6D6F_6B6F_5440L

    /** uint64 little-endian read of `@Dagomon`, the key of `system_data.bin` (not edited here). */
    const val KEY_SYSTEM = 0x6E6F_6D6F_6761_4440L

    const val PASSWORD_GAME = "@Lilimon"
    const val PASSWORD_SLOT = "@Tokomon"
    const val PASSWORD_SYSTEM = "@Dagomon"

    // Constants of the two passes (SPEC §3.3).
    private val MAGIC_ROT = BigInteger("801302D26B3BEAE5", 16)
    private val MAGIC_INIT = BigInteger("3B2153E7529FE1FF", 16)
    private const val MUL_SUM = 0x72C6_2A25L
    private const val MOD_7FFF = 0x7FFF_7FFFL
    private const val MUL_7FFF = 0x4000_4001L
    private const val MUL_DIV7 = 0x2492_4925L
    private const val MUL_SUM2 = 0xAB8F_69E3L
    private const val MUL_INIT = 0x0010_DCDL
    private const val STEP_INIT = 0x0DL
    private const val KEY_SLOTS = 11

    private val SHIFTS = intArrayOf(8, 0x30, 0x18, 0, 0x10, 3, 0x28, 0x15, 0x20, 0x2F, 0x38)

    /** Decrypts a whole PC save container in place-copy semantics (input bytes are never mutated). */
    @JvmStatic
    fun decrypt(bytes: ByteArray, dynamicKey: Long = KEY_GAME): ByteArray {
        requireMultipleOf16(bytes)
        val (key1, value) = fileKey(dynamicKey)
        val buffer = bytes.copyOf()
        rotate(buffer, value, encrypt = false)
        xorMath(buffer, key1, value, encrypt = false)
        return buffer
    }

    /** Encrypts a decrypted PC save image into the on-disk container (inverse of [decrypt]). */
    @JvmStatic
    fun encrypt(bytes: ByteArray, dynamicKey: Long = KEY_GAME): ByteArray {
        requireMultipleOf16(bytes)
        val (key1, value) = fileKey(dynamicKey)
        val buffer = bytes.copyOf()
        xorMath(buffer, key1, value, encrypt = true)
        rotate(buffer, value, encrypt = true)
        return buffer
    }

    fun decryptSaveFile(bytes: ByteArray): ByteArray = decrypt(bytes, KEY_GAME)

    fun encryptSaveFile(bytes: ByteArray): ByteArray = encrypt(bytes, KEY_GAME)

    /** Derives the dynamic key from an eight-character ASCII password (`@Lilimon`, `@Tokomon`, `@Dagomon`). */
    fun keyForPassword(password: String): Long {
        val raw = password.toByteArray(Charsets.US_ASCII)
        require(raw.size == 8) { "A Cyber Sleuth file key is exactly eight ASCII characters" }
        var value = 0L
        for (index in 0 until 8) value = value or ((raw[index].toLong() and 0xFF) shl (index * 8))
        return value
    }

    internal fun fileKey(dynamicKey: Long): Pair<IntArray, Long> {
        val value = dynamicKey xor STATIC_KEY
        val key1 = IntArray(KEY_SLOTS) { index -> ((value ushr SHIFTS[index]) and 0xFF).toInt() }
        return key1 to value
    }

    /**
     * Encrypts the SPEC §3 test-vector pattern (`plaintext[i] = (i * 7 + 3) & 0xFF`, 4 096 bytes,
     * `@Lilimon`) and checks the published ciphertext digest plus the decrypt round trip.
     */
    fun selfTest(): Boolean {
        val plain = ByteArray(TEST_VECTOR_BYTES) { ((it * 7 + 3) and 0xFF).toByte() }
        val encrypted = encrypt(plain, KEY_GAME)
        return sha256Hex(encrypted) == TEST_VECTOR_SHA256 &&
            decrypt(encrypted, KEY_GAME).contentEquals(plain)
    }

    private fun requireMultipleOf16(bytes: ByteArray) {
        require(bytes.size % 16 == 0) {
            "Cyber Sleuth saves are a multiple of 16 bytes (got ${bytes.size}); the game's routine assumes it"
        }
    }

    /** `decryptSaveFile` pass 2 / `encryptSaveFile` pass 1 (SPEC §3.3). */
    private fun xorMath(data: ByteArray, key1: IntArray, value: Long, encrypt: Boolean) {
        var init = initValue(value)
        var charSum = 0L
        for (index in data.indices) {
            var byte = data[index].toInt() and 0xFF
            // In the reference implementation the key offset is i - ((i / 11) + corr) * 11 == i % 11.
            val keyOffset = index % KEY_SLOTS
            val penalty = (((MUL_SUM2 * charSum) ushr 39) * 0x41).toInt() and 0xFF
            if (encrypt) {
                byte = byte xor (init.toInt() and 0xFF)
                byte = byte xor key1[keyOffset]
                byte = (byte + (charSum.toInt() and 0xFF)) and 0xFF
                byte = (byte + penalty) and 0xFF
                charSum = (charSum + (data[index].toInt() and 0xFF)) and MASK32
            } else {
                byte = (byte - penalty) and 0xFF
                byte = (byte - (charSum.toInt() and 0xFF)) and 0xFF
                byte = byte xor key1[keyOffset]
                byte = byte xor (init.toInt() and 0xFF)
                charSum = (charSum + byte) and MASK32
            }
            data[index] = byte.toByte()
            val tmp2 = (init * MUL_INIT + STEP_INIT) and MASK32
            init = (tmp2 - (((MUL_7FFF * tmp2) ushr 61) * MOD_7FFF)) and MASK32
        }
    }

    /** `decryptSaveFile` pass 1 / `encryptSaveFile` pass 2: per-block bit rotation (SPEC §3.3). */
    private fun rotate(data: ByteArray, value: Long, encrypt: Boolean) {
        val initialVector = MAGIC_ROT.multiply(unsigned(value)).shiftRight(78).toLong()
        var rotateParameter = ((value and MASK32) - initialVector * 0x7FEDL) and MASK32
        var offset = 0
        while (offset < data.size) {
            val tmp2 = (rotateParameter * MUL_DIV7) ushr 32
            val rotateCount = ((((rotateParameter - tmp2) ushr 1) + tmp2) ushr 2) * 7 - rotateParameter - 1
            val rotations = (-rotateCount).toInt()
            var valueSum = 0
            for (index in 0 until 16) {
                var byte = data[offset + index].toInt() and 0xFF
                if (encrypt) valueSum += byte
                repeat(rotations) {
                    byte = if (encrypt) ((byte shl 1) or (byte ushr 7)) and 0xFF
                    else ((byte ushr 1) or (byte shl 7)) and 0xFF
                }
                if (!encrypt) valueSum += byte
                data[offset + index] = byte.toByte()
            }
            val sumDivisor = (MUL_SUM * valueSum.toLong()) ushr 40
            var next = ((rotateParameter * MUL_INIT + 1) and MASK32) + (valueSum - sumDivisor * 0x23B) * 2
            next = next and MASK32
            rotateParameter = (next - (((MUL_7FFF * next) ushr 61) * MOD_7FFF)) and MASK32
            offset += 16
        }
    }

    /** `val % 0xCFF7` computed through the reference routine's 128-bit magic (SPEC §3.3). */
    private fun initValue(value: Long): Long {
        val big = unsigned(value)
        // Reference: tmp = (val * MAGIC_INIT) >> 64; then val - ((((val - tmp) >> 1) + tmp) >> 15) * 0xCFF7.
        val tmp = big.multiply(MAGIC_INIT).shiftRight(64)
        val scaled = big.subtract(tmp).shiftRight(1).add(tmp).shiftRight(15)
        val reduced = big.subtract(scaled.multiply(BigInteger.valueOf(0xCFF7)))
        return reduced.and(BigInteger.valueOf(MASK32_BIG)).toLong()
    }

    private fun unsigned(value: Long): BigInteger =
        if (value >= 0) BigInteger.valueOf(value)
        else BigInteger.valueOf(value and Long.MAX_VALUE).setBit(63)

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val digits = "0123456789abcdef"
        return String(CharArray(digest.size * 2) { index ->
            val byte = digest[index / 2].toInt() and 255
            digits[if (index % 2 == 0) byte ushr 4 else byte and 15]
        })
    }

    private const val TEST_VECTOR_BYTES = 0x1000
    private const val TEST_VECTOR_SHA256 = "0ebf04d3df82625365eb5ea8a0421e44f3ebb446d7000594ece809e6277e739d"
}
