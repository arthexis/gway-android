package com.arthexis.gwayremote.features.nfc

import java.nio.ByteBuffer
import java.security.MessageDigest
import org.junit.Assert.*
import org.junit.Test

class GwyCardTest {
    // Canonical CBOR for a shell envelope with a deliberately untrusted signature.
    private val body = ("a7617601637369675840" + "00".repeat(64) +
        "646b696e64657368656c6c656c6162656c624f4b66697373756572636c6162" +
        "6673637269707466757074696d656774696d656f7574181e")
        .chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private fun header(payload: ByteArray, flags: Int = 1) = ByteBuffer.allocate(16)
        .put("GWY1".toByteArray()).put(1.toByte()).put(flags.toByte()).putShort(payload.size.toShort())
        .put(MessageDigest.getInstance("SHA-256").digest(payload), 0, 8).array()

    private fun read(payload: ByteArray, first: ByteArray = header(payload)): DeepReading {
        var next = 0
        return inspectGwy { block ->
            assertTrue(block in 1..62 && block % 4 != 3)
            if (block == 1) first else payload.copyOf(payload.size + 16)
                .copyOfRange(next, next + 16).also { next += 16 }
        }
    }

    @Test fun displaysUnverifiedScriptAndMetadata() {
        val result = read(body)
        assertTrue(result.summary.contains("Firma NO verificada"))
        assertTrue(result.summary.contains("lab"))
        assertTrue(result.summary.contains("30 s"))
        assertEquals("uptime", result.previews.single().content)
    }

    @Test fun neverReadsBeyondHeaderForEncryptedOrOversizedCards() {
        for (first in listOf(header(body, 3), header(ByteArray(737)))) {
            val result = inspectGwy { assertEquals(1, it); first }
            assertTrue(result.previews.isEmpty())
        }
    }

    @Test fun rejectsCorruptionTruncationAndTrailingData() {
        assertTrue(read(body, header(ByteArray(body.size))).previews.isEmpty())
        for (size in 1 until body.size) assertTrue(read(body.copyOf(size)).previews.isEmpty())
        assertTrue(read(body + byteArrayOf(0)).previews.isEmpty())
    }

    @Test fun fillsOnlyDataBlocksAtMaximumCapacity() {
        val data = ByteArray(736)
        assertTrue(read(data, header(data, 0)).previews.isNotEmpty())
    }
}
