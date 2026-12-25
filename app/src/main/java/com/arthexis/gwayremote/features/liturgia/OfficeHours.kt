package com.arthexis.gwayremote.features.liturgia

import java.time.LocalDate
import org.json.JSONObject

internal val officeIds = listOf("invitatory", "office_of_readings", "lauds", "terce",
    "sext", "none", "vespers", "compline")

internal data class OfficeCoverage(val status: String, val dates: List<LocalDate>)
internal data class OfficeDay(val status: String, val date: LocalDate, val hours: List<OfficeHour>)
internal data class OfficeHour(val id: String, val variant: String?, val examples: List<String>)

private fun JSONObject.strings(key: String): List<String> {
    val array = getJSONArray(key)
    return (0 until array.length()).map { array.get(it) as String }
}

private fun JSONObject.statusFor(demo: Boolean): String {
    require(get("schema_version") == 1 && get("timezone") == "America/Monterrey")
    val status = getString("status")
    if (demo) {
        require(get("source") == "synthetic" && status in setOf("synthetic", "unavailable"))
    } else {
        require(has("source") && isNull("source") && status == "provider_disabled")
    }
    return status
}

internal fun decodeCoverage(data: JSONObject, demo: Boolean): OfficeCoverage {
    val status = data.statusFor(demo)
    require(data.strings("hour_ids") == officeIds)
    val dates = data.strings("dates").map { LocalDate.parse(it) }
    require(dates == dates.distinct().sorted() && (dates.isNotEmpty() == (status == "synthetic")))
    return OfficeCoverage(status, dates)
}

internal fun decodeOffice(data: JSONObject, day: LocalDate, hour: String?, demo: Boolean): OfficeDay {
    val status = data.statusFor(demo)
    require(data.get("date") == day.toString())
    require(data.has("requested_hour") && if (hour == null) data.isNull("requested_hour")
        else hour in officeIds && data.get("requested_hour") == hour)
    val available = status == "synthetic"
    require(data.strings("missing") == if (available) emptyList<String>() else officeIds)
    val expected = officeIds.filter { available && (hour == null || hour == it) }
    val rows = data.getJSONArray("hours")
    require(rows.length() == expected.size)
    return OfficeDay(status, day, expected.mapIndexed { i, id ->
        val row = rows.getJSONObject(i)
        require(row.get("date") == day.toString() && row.get("hour") == id)
        require(row.has("variant"))
        val variant = if (row.isNull("variant")) null else row.getString("variant")
        require(variant == null || (id == "vespers" && variant in setOf("I", "II")))
        val blocks = row.getJSONArray("blocks")
        require(blocks.length() > 0)
        OfficeHour(id, variant, (0 until blocks.length()).map { index ->
            val block = blocks.getJSONObject(index)
            require(block.get("kind") == "example")
            (block.get("text") as String).also { require(it.isNotBlank()) }
        })
    })
}
