package com.arthexis.gwayremote.features.operations

import org.json.JSONObject
import java.time.Instant

internal enum class AgentNodeAvailability { USABLE, BLOCKED, UNKNOWN }
internal data class AgentNodeHealth(
    val availability: AgentNodeAvailability,
    val label: String,
    val running: Boolean = false,
)

/** A live status response and a current session quota are not, on their own, admission proofs. */
internal fun agentNodeHealth(
    status: JSONObject?,
    mayExecute: Boolean?,
    now: Instant,
    offline: Boolean = false,
    stale: Boolean = false,
): AgentNodeHealth {
    fun unknown(label: String, running: Boolean = false) =
        AgentNodeHealth(AgentNodeAvailability.UNKNOWN, label, running)
    if (stale) return unknown("Estado desactualizado")
    if (offline) return AgentNodeHealth(AgentNodeAvailability.BLOCKED, "Fuera de línea")
    val data = status ?: return unknown("Estado sin verificar")
    val admission = data.optJSONObject("admission") ?: return unknown("Estado sin verificar")
    val state = admission.optString("state")
    val running = state == "running"
    if (mayExecute == false) return unknown("Solo lectura", running)
    if (admission.opt("available") == false)
        return AgentNodeHealth(AgentNodeAvailability.BLOCKED, "Sin capacidad de admisión", running)
    val quota = data.optJSONObject("budget")
    val keys = quotaKeys(data) ?: return unknown("Cuota sin verificar", running)
    val windows = keys.map { currentQuota(quota?.optJSONObject(it), now) }
    if (windows.any { it == null }) return unknown("Cuota sin verificar", running)
    if (mayExecute != true || admission.opt("available") != true ||
        state !in setOf("idle", "running", "reserved"))
        return unknown("Admisión sin verificar", running)
    // Historical session quota currently lacks this evidence; do not read
    // pickup/coordination membership or manufacture it from an account token.
    val authority = data.optJSONObject("quota_authority") ?: return unknown("Identidad de cuota sin verificar", running)
    if ((data.has("quota") && data.optJSONObject("quota")?.opt("informational") != false) ||
        authority.opt("account_match") != true)
        return unknown("Identidad de cuota sin verificar", running)
    if (authority.opt("ordinary_usage_allowed") == false)
        return AgentNodeHealth(AgentNodeAvailability.BLOCKED, "Cuenta sin uso disponible", running)
    if (authority.opt("ordinary_usage_allowed") != true)
        return unknown("Identidad de cuota sin verificar", running)
    if (windows.any { it == 0.0 })
        return AgentNodeHealth(AgentNodeAvailability.BLOCKED, "Cuota agotada", running)
    return AgentNodeHealth(AgentNodeAvailability.USABLE, "Disponible", running)
}

private fun currentQuota(window: JSONObject?, now: Instant): Double? {
    if (window == null || window.opt("available") != true ||
        (window.opt("source") as? String).isNullOrBlank()) return null
    val value = (window.opt("remaining_percent") as? Number)?.toDouble()
        ?.takeIf { it in 0.0..100.0 } ?: return null
    val observed = runCatching { Instant.parse(window.optString("observed_at")) }.getOrNull()
        ?: return null
    if (observed.isAfter(now) || observed.isBefore(now.minusSeconds(3600))) return null
    val reset = (window.opt("resets_at") as? String)?.let {
        runCatching { Instant.parse(it) }.getOrNull() ?: return null
    }
    return value.takeIf { reset == null || reset.isAfter(now) }
}

private fun quotaKeys(data: JSONObject): List<String>? {
    val both = listOf("five_hour", "weekly")
    if (!data.has("quota")) return both // legacy status
    val meta = data.optJSONObject("quota") ?: return null
    val names = meta.optJSONArray("applicable_windows") ?: return null
    val expected = when (meta.opt("plan")) {
        "pro", "prolite" -> listOf("weekly")
        "plus" -> both
        else -> return null
    }
    if (names.length() != expected.size || expected.indices.any { names.opt(it) != expected[it] }) return null
    val budget = data.optJSONObject("budget") ?: return null
    val short = budget.optJSONObject("five_hour") ?: return null
    if (expected.size == 1 && (short.opt("available") != false || short.opt("applicable") != false ||
            !short.isNull("remaining_percent") || !short.isNull("resets_at"))) return null
    for (key in both) {
        val window = budget.optJSONObject(key) ?: return null
        if (window.has("plan") && window.opt("plan") != meta.opt("plan")) return null
        if (key in expected && window.opt("applicable") != true) return null
    }
    return expected
}

/** Display-only. WLE is expected usage at the observation, never headroom. */
internal fun quotaSummary(data: JSONObject?, now: Instant): String? {
    if (data == null || !data.has("quota")) return null
    val keys = quotaKeys(data) ?: return null
    val budget = data.optJSONObject("budget") ?: return null
    fun value(key: String): Double? {
        val window = budget.optJSONObject(key) ?: return null
        val observed = runCatching { Instant.parse(window.optString("observed_at")) }.getOrNull() ?: return null
        if (observed.isBefore(now.minusSeconds(900)) || window.opt("resets_at") !is String) return null
        return currentQuota(window, now)
    }
    fun percent(n: Double?) = n?.let { it.toString().removeSuffix(".0") + "%" } ?: "?"
    val short = if ("five_hour" in keys) percent(value("five_hour")) else "N/A"
    val weekly = value("weekly")
    val pace = data.optJSONObject("budget_pacing")?.optJSONObject("weekly")
    val used = (pace?.opt("actual_used_percent") as? Number)?.toDouble()
    val wle = (pace?.opt("working_linear_expected_used_percent") as? Number)?.toDouble()
        ?.takeIf { weekly != null && it in 0.0..100.0 && used != null &&
            kotlin.math.abs(used + weekly - 100.0) <= 0.01 }
    return "5H $short · Semanal ${percent(weekly)} · WLE ${percent(wle)}"
}
