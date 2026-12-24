package com.arthexis.gwayremote.features.nfc

import org.junit.Assert.*
import org.junit.Test

class NfcPreviewTest {
    @Test fun readsTextAndLeavesCommandsInert() {
        val script = "#!/bin/sh\necho hola"
        val result = decodeTextRecord(byteArrayOf(2) + "es$script".toByteArray())
        assertEquals(script, result)
        assertTrue(looksLikeShell(script))
        assertFalse(looksLikeShell("catalog"))
    }

    @Test fun supportsUtf16AndRejectsInvalidRecords() {
        assertEquals("Á", decodeTextRecord(byteArrayOf(0x82.toByte()) +
            "es".toByteArray() + "Á".toByteArray(Charsets.UTF_16)))
        assertNull(decodeTextRecord(byteArrayOf()))
        assertNull(decodeTextRecord(byteArrayOf(5, 1)))
        assertNull(decodeTextRecord(byteArrayOf(64)))
        assertNull(decodeTextRecord(byteArrayOf(0, -1)))
    }

    @Test fun showsControlsAndBinaryBytesWithoutInterpretingThem() {
        assertEquals("a\\u001b\\u202eb", visibleText("a\u001b\u202eb"))
        assertEquals("00 41 FF".padEnd(25) + ".A.", hexPreview(byteArrayOf(0, 65, -1)))
        assertEquals(2, hexPreview(ByteArray(9)).lines().size)
    }
}
