package com.arthexis.gwayremote.features.nfc

import org.junit.Assert.*
import org.junit.Test

class CsmsListTest {
    private val scan = readNfcA(byteArrayOf(0, 1, 2, -1))

    @Test fun checksOnlyTheSelectedByteOrder() {
        val list = parseCsmsList("\uFEFF# site\r\nenabled,name,rfid\r\n0,\"A,B\",000102FF\nyes,B,FF020100")
        assertTrue(csmsVerdict(scan, list, false).startsWith("Bloqueada"))
        assertTrue(csmsVerdict(scan, list, true).startsWith("Habilitada"))
        assertTrue(csmsVerdict(scan, null, false).startsWith("Sin verificar"))
        assertTrue(csmsVerdict(scan, parseCsmsList("000102ff"), false).startsWith("No registrada"))
        assertTrue(csmsVerdict(readNfcA(ByteArray(7)), list, true).startsWith("Formato incompatible"))
    }

    @Test fun acceptsHeaderlessAndQuotedNames() {
        assertEquals(mapOf("A" to true, "B" to false), parseCsmsList("A\nB,\"a\"\"b\nc\",no"))
    }

    @Test fun invalidListsNeverProducePartialMatches() {
        for (csv in listOf("A\nA", "A\nB,,maybe", "rfid,rfid", "rfid,unknown", "A\nB,\"x", "A\n,B")) {
            assertThrows(IllegalArgumentException::class.java) { parseCsmsList(csv) }
        }
    }
}
