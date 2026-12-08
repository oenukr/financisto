// SPDX-License-Identifier: GPL-2.0-only
package ru.orangesoftware.financisto.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PinCodecTest {

    @Test
    fun encodeProducesUniqueSaltedV2HashesAndVerifies() {
        val hashA = PinCodec.encode("1234")
        val hashB = PinCodec.encode("1234")

        assertTrue(hashA.startsWith("v2$"))
        assertTrue(hashB.startsWith("v2$"))
        assertNotEquals(hashA, hashB)
        assertTrue(PinCodec.verify("1234", hashA))
        assertTrue(PinCodec.verify("1234", hashB))
        assertFalse(PinCodec.verify("4321", hashA))
        assertFalse(PinCodec.needsMigration(hashA))
    }

    @Test
    fun legacySha1HashMatchesHistoricalFormatAndFlagsMigration() {
        // SHA-1("1234") base64-encoded via Base64Coder = "cRDtpNCeBiql5KOQsKVyrA0sAiA="
        val legacy = PinCodec.encodeLegacySha1("1234")
        assertEquals("cRDtpNCeBiql5KOQsKVyrA0sAiA=", legacy)
        assertTrue(PinCodec.verify("1234", legacy))
        assertFalse(PinCodec.verify("0000", legacy))
        assertTrue(PinCodec.needsMigration(legacy))
    }

    @Test
    fun verifyRejectsNullEmptyAndMalformedHashes() {
        assertFalse(PinCodec.verify("1234", null))
        assertFalse(PinCodec.verify("1234", ""))
        assertFalse(PinCodec.verify("1234", "v2$"))
        assertFalse(PinCodec.verify("1234", "v2\$0\$YWJj\$ZGVm"))
        assertFalse(PinCodec.verify("1234", "v2\$1000\$!invalid!\$ZGVm"))
        assertFalse(PinCodec.verify("1234", "v2\$1000\$\$"))
        assertFalse(PinCodec.needsMigration(null))
        assertFalse(PinCodec.needsMigration(""))
    }
}
