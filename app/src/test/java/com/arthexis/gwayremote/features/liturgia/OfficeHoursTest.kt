package com.arthexis.gwayremote.features.liturgia

import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class OfficeHoursTest {
    private val day = LocalDate.parse("2026-12-24")
    private fun sample() = JSONObject("""
        {"schema_version":1,"status":"synthetic","source":"synthetic","timezone":"America/Monterrey",
         "date":"2026-12-24","requested_hour":"vespers","missing":[],
         "hours":[{"date":"2026-12-24","hour":"vespers","variant":"I",
         "blocks":[{"kind":"example","text":"Ejemplo"}]}]}
    """.trimIndent())

    @Test fun explicitDemoOnly() {
        assertEquals("I", decodeOffice(sample(), day, "vespers", true).hours.single().variant)
        assertThrows(IllegalArgumentException::class.java) { decodeOffice(sample(), day, "vespers", false) }
        assertThrows(IllegalArgumentException::class.java) { decodeOffice(sample(), day.plusDays(1), "vespers", true) }
        assertThrows(IllegalArgumentException::class.java) { decodeOffice(sample(), day, "lauds", true) }
        assertThrows(IllegalArgumentException::class.java) {
            decodeOffice(sample().put("source", "live"), day, "vespers", true)
        }
    }

    @Test fun disabled() {
        val data = sample().put("status", "provider_disabled").put("source", JSONObject.NULL)
            .put("dates", JSONArray()).put("hour_ids", JSONArray(officeIds))
        assertTrue(decodeCoverage(data, false).dates.isEmpty())
        data.put("missing", JSONArray(officeIds))
        assertThrows(IllegalArgumentException::class.java) { decodeOffice(data, day, "vespers", false) }
        data.put("hours", JSONArray())
        assertTrue(decodeOffice(data, day, "vespers", false).hours.isEmpty())
    }

    @Test fun canticlesAreExactAndIndependentOfCalendar() {
        val prefix = "https://www.biblegateway.com/passage/?search=Lucas+1%3A"
        assertEquals(prefix + "68-79&version=DHH", canticleLink("lauds")?.second)
        assertEquals(prefix + "46-55&version=DHH", canticleLink("vespers")?.second)
        for (id in officeIds - setOf("lauds", "vespers")) assertNull(canticleLink(id))
    }

    @Test fun noticesDistinguishAbsenceAndHiddenPartials() {
        assertTrue(officeNotice("incomplete", true).contains("incompleto"))
        assertTrue(officeNotice("unavailable", true).contains("Sin datos"))
        assertTrue(officeNotice("provider_disabled", true).contains("desactivada"))
        assertTrue(officeNotice("synthetic", true).contains("Sin bloques"))
        assertTrue(officeNotice("synthetic", false).contains("sintético"))
    }

    @Test fun completeDayPreservesAllEightHoursAndSecondVespers() {
        val ids = listOf("invitatory", "office_of_readings", "lauds", "terce",
            "sext", "none", "vespers", "compline")
        val rows = JSONArray()
        for (id in ids) {
            val row = sample().getJSONArray("hours").getJSONObject(0)
            row.put("hour", id)
            if (id == "vespers") row.put("variant", "II") else row.put("variant", JSONObject.NULL)
            rows.put(row)
        }
        val data = sample().put("requested_hour", JSONObject.NULL).put("hours", rows)
        val decoded = decodeOffice(data, day, null, true)
        assertEquals(ids, decoded.hours.map { it.id })
        assertEquals("II", decoded.hours.single { it.id == "vespers" }.variant)
        rows.remove(7)
        assertThrows(IllegalArgumentException::class.java) { decodeOffice(data, day, null, true) }
    }
}
