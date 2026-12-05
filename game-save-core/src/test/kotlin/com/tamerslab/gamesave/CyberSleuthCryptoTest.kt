package com.tamerslab.gamesave

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest

/**
 * PC obfuscation port tests against the published vectors in
 * `analysis/cs-sleuth/tools/cipher_test_vectors.json` (SPEC §3.4).
 */
class CyberSleuthCryptoTest {
    @Test fun keyPasswordsDeriveThePublishedDynamicKeys() {
        assertEquals(CyberSleuthCrypto.KEY_GAME, CyberSleuthCrypto.keyForPassword("@Lilimon"))
        assertEquals(CyberSleuthCrypto.KEY_SLOT, CyberSleuthCrypto.keyForPassword("@Tokomon"))
        assertEquals(CyberSleuthCrypto.KEY_SYSTEM, CyberSleuthCrypto.keyForPassword("@Dagomon"))
        assertEquals(0x6E6F6D696C694C40L, CyberSleuthCrypto.KEY_GAME)
        assertEquals(0x6E6F6D6F6B6F5440L, CyberSleuthCrypto.KEY_SLOT)
        assertEquals(0x6E6F6D6F67614440L, CyberSleuthCrypto.KEY_SYSTEM)
    }

    @Test fun gameKeyVectorMatchesCipherTestVectors() {
        assertVector(
            name = "game_0x1000",
            dynamicKey = CyberSleuthCrypto.KEY_GAME,
            plain = ByteArray(0x1000) { ((it * 7 + 3) and 0xFF).toByte() },
            expectedPlainSha256 = "7486da8f1e13943fae21a0b043f1e99640d7d8ebafb25266478b5cddae1272b5",
            expectedCipherSha256 = "0ebf04d3df82625365eb5ea8a0421e44f3ebb446d7000594ece809e6277e739d",
            expectedFirst16 = "edd418fae7444d3aa57e88853f2d7f44",
            expectedLast16 = "339dcad06fe1d9c44398ebe6167375df",
        )
    }

    @Test fun slotKeyVectorMatchesCipherTestVectors() {
        assertVector(
            name = "slot_0x310",
            dynamicKey = CyberSleuthCrypto.KEY_SLOT,
            plain = ByteArray(0x310) { ((it * 13 + 11) and 0xFF).toByte() },
            expectedPlainSha256 = "a89991c616d4977aaea4e2575cf9f01e27a41a3cc0d2d8e5a7c53aa36e242dbe",
            expectedCipherSha256 = "eb6adf33db933cac008b83025a214bf05c6ffd634c8ed3d4605a807f7eb5ae69",
            expectedFirst16 = "3eb984533a2cdbd3b671c364fa9b4b0b",
            expectedLast16 = "a1876b86e10b3faefc7f2f0b7cfb0249",
        )
    }

    @Test fun systemKeyVectorMatchesCipherTestVectors() {
        assertVector(
            name = "system_0x100",
            dynamicKey = CyberSleuthCrypto.KEY_SYSTEM,
            plain = ByteArray(0x100) { ((255 - it) and 0xFF).toByte() },
            expectedPlainSha256 = "cd6816b77f68d70001fc3eaa4d42bdd67cb5973b3151cc5292ecc02a3daac6ab",
            expectedCipherSha256 = "1ba73c6ca78be04fed95de012531721f94ee91b71c5ed4f42d96d20e9791a517",
            expectedFirst16 = "7240f1db1b24310b8cb33d395a3cb3c6",
            expectedLast16 = "a3720e40716be04d12c268d49077b8d7",
        )
    }

    @Test fun realSizeVectorMatchesCipherTestVectors() {
        assertVector(
            name = "game_real_size",
            dynamicKey = CyberSleuthCrypto.KEY_GAME,
            plain = ByteArray(843600) { ((it * 31 + 7) and 0xFF).toByte() },
            expectedPlainSha256 = "7b7fea850084fb5332fb6ff28b2d8514d2a4c633bb5bc16aa94064a95fadd622",
            expectedCipherSha256 = "56ce777b333cf988e53752faf97c653f5ad02c9cb756b89e664593e2ab5a4273",
            expectedFirst16 = "efc8528e0ea838cb458c21b39f0fdb9a",
            expectedLast16 = "9a289bc3dfdae33193835013326f5893",
        )
    }

    @Test fun encryptAndDecryptAreExactInversesAtThePcSaveSize() {
        // Both real containers are multiples of 16 (SPEC §3.5): PC 843 568, Switch 843 600.
        for (size in listOf(843568, 843600)) {
            val plain = ByteArray(size) { ((it * 17 + 5) and 0xFF).toByte() }
            val encrypted = CyberSleuthCrypto.encryptSaveFile(plain)
            assertArrayEquals(plain, CyberSleuthCrypto.decryptSaveFile(encrypted))
            assertArrayEquals(plain, CyberSleuthCrypto.decrypt(encrypted, CyberSleuthCrypto.KEY_GAME))
            assertArrayEquals(encrypted, CyberSleuthCrypto.encrypt(plain, CyberSleuthCrypto.KEY_GAME))
            assertFalse(plain.contentEquals(encrypted))
        }
    }

    @Test fun decryptDoesNotMutateTheCallerBytes() {
        val plain = ByteArray(0x400) { (it and 0xFF).toByte() }
        val snapshot = plain.copyOf()
        val encrypted = CyberSleuthCrypto.encryptSaveFile(plain)
        assertArrayEquals(snapshot, plain)
        val decrypted = CyberSleuthCrypto.decryptSaveFile(encrypted)
        assertArrayEquals(snapshot, decrypted)
        encrypted.fill(0)
        assertArrayEquals(snapshot, plain)
    }

    @Test fun nonMultipleOf16IsRejectedLikeTheGameRoutine() {
        for (bad in listOf(1, 15, 17)) {
            try {
                CyberSleuthCrypto.decryptSaveFile(ByteArray(bad))
                throw AssertionError("Expected a length rejection for $bad bytes")
            } catch (_: IllegalArgumentException) {
                // expected
            }
        }
    }

    @Test fun selfTestPasses() {
        assertTrue(CyberSleuthCrypto.selfTest())
    }

    private fun assertVector(name: String, dynamicKey: Long, plain: ByteArray,
        expectedPlainSha256: String, expectedCipherSha256: String,
        expectedFirst16: String, expectedLast16: String) {
        assertEquals("plaintext pattern of $name", expectedPlainSha256, sha256Hex(plain))
        val cipher = CyberSleuthCrypto.encrypt(plain, dynamicKey)
        assertEquals("ciphertext digest of $name", expectedCipherSha256, sha256Hex(cipher))
        assertEquals("first 16 bytes of $name", expectedFirst16, hex(cipher.copyOfRange(0, 16)))
        assertEquals("last 16 bytes of $name", expectedLast16, hex(cipher.copyOfRange(cipher.size - 16, cipher.size)))
        assertArrayEquals("decrypt round trip of $name", plain, CyberSleuthCrypto.decrypt(cipher, dynamicKey))
    }

    private fun sha256Hex(bytes: ByteArray): String = hex(MessageDigest.getInstance("SHA-256").digest(bytes))

    private fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }
}
