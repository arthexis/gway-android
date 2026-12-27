package com.arthexis.gwayremote.features.operations

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class AgentNodeHealthTest {
    private val now = Instant.parse("2026-12-04T17:00:00Z")

    private fun fixture(state: String = "idle", available: Boolean = true, percent: Int = 50,
                        observed: Instant = now.minusSeconds(30)) =
        JSONObject().put("active", false)
            .put("admission", JSONObject().put("state", state).put("available", available)
                .put("active_count", 3))
            .put("budget", JSONObject().apply {
                for (window in listOf("five_hour", "weekly")) put(window,
                    JSONObject().put("available", true).put("remaining_percent", percent)
                        .put("source", "fixture").put("observed_at", observed.toString())
                        .put("resets_at", now.plusSeconds(300).toString()))
            })

    private fun authorized(status: JSONObject) = status.put("quota_authority",
        JSONObject().put("account_match", true).put("ordinary_usage_allowed", true))

    @Test fun onlyCurrentMatchingQuotaAndAdmissionShowUsable() {
        val status = fixture()
        assertEquals("Identidad de cuota sin verificar", agentNodeHealth(status, true, now).label)
        assertEquals(AgentNodeAvailability.USABLE, agentNodeHealth(authorized(status), true, now).availability)
        assertEquals("Solo lectura", agentNodeHealth(status, false, now).label)
        assertEquals(AgentNodeAvailability.UNKNOWN, agentNodeHealth(status, null, now).availability)
        assertEquals("Estado desactualizado", agentNodeHealth(status, true, now, stale = true).label)
        assertEquals("Cuota sin verificar",
            agentNodeHealth(authorized(fixture(observed = now.minusSeconds(3601))), true, now).label)
        val noBudget = authorized(fixture()).apply { remove("budget") }
        assertEquals("Cuota sin verificar", agentNodeHealth(noBudget, true, now).label)
    }

    @Test fun onlyExplicitOfflineCapacityOrFreshExhaustionAreBlocked() {
        assertEquals(AgentNodeAvailability.UNKNOWN, agentNodeHealth(null, true, now).availability)
        assertEquals(AgentNodeAvailability.BLOCKED, agentNodeHealth(null, true, now, offline = true).availability)
        assertEquals(AgentNodeAvailability.BLOCKED, agentNodeHealth(fixture(available = false), true, now).availability)
        assertEquals("Cuota agotada", agentNodeHealth(authorized(fixture(percent = 0)), true, now).label)
        assertEquals(AgentNodeAvailability.UNKNOWN,
            agentNodeHealth(fixture(percent = 0), true, now).availability)
        val stale = fixture(percent = 0, observed = now.minusSeconds(4000))
        assertEquals(AgentNodeAvailability.UNKNOWN, agentNodeHealth(stale, true, now).availability)
    }

    @Test fun aReservationOrCountIsNotAnExecution() {
        assertFalse(agentNodeHealth(fixture(state = "reserved"), true, now).running)
        assertFalse(agentNodeHealth(fixture(state = "uncertain"), true, now).running)
        assertTrue(agentNodeHealth(fixture(state = "running"), true, now).running)
        assertFalse(agentNodeHealth(fixture(state = "running"), true, now, stale = true).running)
    }

    @Test fun mobileStatusSupportsExplicitNullsWithoutExecutionAuthority() {
        // Matches the read-only agent-status response in gway-remote #1278.
        for (plan in listOf("plus", "pro", "prolite")) {
            val plus = plan == "plus"
            val data = fixture(observed = now)
            val budget = data.getJSONObject("budget")
            for (key in listOf("five_hour", "weekly")) {
                val applicable = plus || key == "weekly"
                val window = budget.getJSONObject(key)
                window.put("plan", plan).put("applicable", applicable).put("available", applicable)
                if (applicable) {
                    window.put("source", "codex_app_server_rate_limits")
                        .put("resets_at", "2026-12-04T20:00:00Z")
                } else {
                    window.put("remaining_percent", JSONObject.NULL).put("resets_at", JSONObject.NULL)
                    window.remove("source")
                    window.remove("observed_at")
                }
            }
            val names = org.json.JSONArray()
            if (plus) names.put("five_hour")
            val meta = JSONObject().put("plan", plan).put("informational", true)
                .put("applicable_windows", names.put("weekly"))
            data.put("quota", meta)
            data.put("budget_pacing", JSONObject().put("weekly", JSONObject()
                .put("actual_used_percent", 50).put("working_linear_expected_used_percent", 6.14)))
            val short = if (plus) "50%" else "N/A"
            assertEquals("5H $short · Semanal 50% · WLE 6.14%", quotaSummary(data, now))
            assertEquals(AgentNodeAvailability.UNKNOWN, agentNodeHealth(data, true, now).availability)
            authorized(data)
            meta.remove("informational")
            assertEquals(AgentNodeAvailability.UNKNOWN, agentNodeHealth(data, true, now).availability)
            meta.put("informational", "false")
            assertEquals(AgentNodeAvailability.UNKNOWN, agentNodeHealth(data, true, now).availability)
            budget.getJSONObject("weekly").put("plan", "conflict")
            assertNull(quotaSummary(data, now))
        }
    }

    @Test fun planAwareDisplayNeverAuthorizesWork() {
        for (plan in listOf("plus", "pro", "prolite")) {
            val plus = plan == "plus"
            val data = authorized(fixture())
            val budget = data.getJSONObject("budget")
            val short = budget.getJSONObject("five_hour")
            short.put("applicable", plus)
            if (!plus) {
                short.put("available", false)
                short.remove("remaining_percent")
                short.remove("resets_at")
            }
            budget.getJSONObject("weekly").put("applicable", true)
            val names = org.json.JSONArray()
            if (plus) names.put("five_hour")
            data.put("quota", JSONObject().put("plan", plan).put("informational", true)
                .put("applicable_windows", names.put("weekly")))
            val pacing = JSONObject().put("actual_used_percent", 50)
                .put("working_linear_expected_used_percent", 6.14)
            data.put("budget_pacing", JSONObject().put("weekly", pacing))
            val expected = if (plus) "50%" else "N/A"
            assertEquals("5H $expected · Semanal 50% · WLE 6.14%", quotaSummary(data, now))
            assertEquals(AgentNodeAvailability.UNKNOWN, agentNodeHealth(data, true, now).availability)
            assertTrue(quotaSummary(data, now.plusSeconds(901))!!.endsWith("Semanal ? · WLE ?"))
            pacing.remove("working_linear_expected_used_percent")
            pacing.put("linear_expected_used_percent", 25)
            assertTrue(quotaSummary(data, now)!!.endsWith("WLE ?"))
            if (plus) {
                short.put("available", false)
                assertTrue(quotaSummary(data, now)!!.startsWith("5H ?"))
            } else {
                short.put("remaining_percent", 88)
                assertNull(quotaSummary(data, now))
            }
        }
    }
}
