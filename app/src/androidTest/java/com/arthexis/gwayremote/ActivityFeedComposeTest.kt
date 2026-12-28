package com.arthexis.gwayremote

import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.arthexis.gwayremote.features.feed.*
import com.arthexis.gwayremote.features.requests.OperatorRequest
import com.arthexis.gwayremote.features.requests.RequestReceipt
import com.arthexis.gwayremote.features.githubhealth.GitHubActivityAlert
import com.arthexis.gwayremote.features.githubhealth.GitHubReceipt
import com.arthexis.gwayremote.ui.components.ModulePage
import com.arthexis.gwayremote.ui.shell.ModuleHomePage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ActivityFeedComposeTest {
    @get:Rule val rule = createComposeRule()

    @Test fun pullRefreshUsesExistingScrollContainer() {
        var requests = 0L
        var checks = 0
        var available by mutableStateOf<AvailableUpdate?>(null)
        rule.setContent {
            MaterialTheme {
                FeedRefreshHost(onRefreshHome = {
                    checks++
                    available = AvailableUpdate("0.2.821", 821L, "https://example.invalid/test.apk", "a".repeat(64), 1L)
                }) { request, _ ->
                    SideEffect { requests = request }
                    ModulePage {
                        ModuleHomePage("0.2.820", available, "", false, {})
                    }
                }
            }
        }
        val notice = rule.onNodeWithText("Actualización disponible: 0.2.821")
        notice.assertDoesNotExist()
        rule.runOnIdle { assertEquals(0, checks) }
        rule.onNodeWithTag("rc-feed-pull-refresh").performTouchInput { swipeDown() }
        rule.waitUntil(5_000) { requests == 1L }
        notice.assertIsDisplayed()
        rule.runOnIdle { assertEquals(1, checks) }
        rule.onNodeWithText("Actualizar actividad").assertDoesNotExist()
    }

    @Test fun reachingEndLoadsEachCursorOnceAndStopsAtFinalPage() {
        var state by mutableStateOf(FeedState(next = 20, more = true))
        val loads = mutableListOf<Long>()
        rule.setContent {
            MaterialTheme {
                val scroll = rememberScrollState()
                ModulePage(scrollState = scroll) {
                    repeat(80) { androidx.compose.material3.Text("Entrada $it") }
                    FeedAutoPagination(scroll, 64, { state.prefetchCursor(false, false, null) }) { cursor ->
                        loads.add(cursor)
                        state = if (cursor == 20L) state.copy(next = 10) else state.copy(next = null, more = false)
                    }
                }
            }
        }
        rule.runOnIdle { assertEquals(emptyList<Long>(), loads) }
        rule.onNodeWithText("Entrada 79").performScrollTo()
        rule.runOnIdle { assertEquals(listOf(20L, 10L), loads) }
    }

    @Test fun filtersOfflineReadAndNavigation() {
        var state by mutableStateOf(FeedState(items = listOf(
            FeedItem(2, "Deploy completed", "Example", "deployment", "success", "2026-11-24T10:00:00Z", java.time.Instant.now().toString()),
            FeedItem(1, "Node connected", "Example", "fleet", "info", "2026-11-24T09:00:00Z", java.time.Instant.now().toString())
        ), next = 1, more = true))
        var category by mutableStateOf<String?>(null)
        var opened = ""
        rule.setContent {
            MaterialTheme {
                ModulePage {
                    FeedContent(state, category, false, true, null, { category = it },
                        { state = state.mark(it) }, { opened = it }, {})
                }
            }
        }
        rule.onNodeWithText("Historial offline").assertExists()
        rule.onNodeWithText("Actualizar actividad").assertDoesNotExist()
        rule.onNodeWithText("deployment", substring = false).performClick()
        rule.onNodeWithText("Deploy completed").assertExists()
        rule.onNodeWithText("Node connected").assertDoesNotExist()
        rule.onNodeWithText("fleet", substring = false).assertExists()
        rule.onNodeWithText("Marcar leído").assertDoesNotExist()
        rule.onNodeWithTag("feed-item-2").performScrollTo().performTouchInput { swipeLeft() }
        rule.waitUntil(5_000) { state.visible(category).none { it.seq == 2L } }
        rule.onNodeWithText("Sin leer").assertDoesNotExist()
        rule.onNodeWithTag("feed-item-2").assertDoesNotExist()
        rule.onNodeWithText("Deploy completed").assertDoesNotExist()
        rule.onNodeWithText("deployment", substring = false).assertDoesNotExist()
        rule.onNodeWithText("Todos").assertIsSelected()
        rule.runOnIdle { assertEquals(null, category) }
        rule.onNodeWithText("Node connected").assertExists()
        rule.onNodeWithContentDescription("Abrir módulo").assertExists()
        rule.onNodeWithText("Abrir módulo").assertDoesNotExist()
        rule.onNodeWithText("Cargar anteriores").assertDoesNotExist()
        rule.runOnIdle { assertEquals("", opened) }
        rule.onNodeWithContentDescription("Abrir módulo").performScrollTo().performClick()
        rule.runOnIdle { assertEquals("system", opened) }
    }
    @Test fun auxiliarySwipesAndSettingsSurviveReopeningWithoutCrossingAccounts() {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val token = java.util.UUID.randomUUID().toString()
        val endpoint = "https://feed.invalid"
        fun open() = FeedDismissals(context, endpoint, token)
        val marks = open()
        val old = System.currentTimeMillis() - 120000L
        val ids = listOf("github:repo:1", "request:2")
        val alert = GitHubActivityAlert("1", "repo", ids.first(), "Review", "https://github.com/arthexis/example")
        val request = OperatorRequest(2, "2", "task", ids.last(), "Question", emptyList(), false, true,
            java.time.Instant.ofEpochMilli(old + WEEK_MS).toString(), "pending",
            createdAt = java.time.Instant.ofEpochMilli(old).toString())
        marks.observe(ids, old)
        rule.setContent {
            MaterialTheme {
                ModulePage {
                    GitHubReceipt(alert, marks) { error("unexpected link") }
                    RequestReceipt(request, marks, false, { error("unexpected detail") }) { error("unexpected answer") }
                    AuxiliaryReceipt(marks, "expired", old - WEEK_MS, null) {
                        androidx.compose.material3.Text("expired")
                    }
                    com.arthexis.gwayremote.ui.shell.ModuleSettingsPage(
                        CompanionSettingsState(endpoint, token, true), AppearanceMode.entries.first(),
                        {}, {}, {}, {}, "", savedConnection = endpoint to token
                    )
                }
            }
        }
        rule.onNodeWithText("expired").assertDoesNotExist()
        for (id in ids) {
            rule.onNodeWithTag("feed-$id").performScrollTo().performTouchInput { swipeLeft() }
            rule.waitUntil(5000) { !marks.allows(id, old) }
            rule.onNodeWithText(id).assertDoesNotExist()
            assertEquals(false, open().allows(id, old))
        }
        rule.onNodeWithText("Limpiar todo el feed").performScrollTo().performClick()
        rule.onNodeWithText("Cancelar").performClick()
        assertEquals(true, open().allows("item:1", old))
        rule.onNodeWithText("Limpiar todo el feed").performClick()
        rule.onNodeWithText("Limpiar").performClick()
        rule.onNodeWithText("Feed limpio").assertExists()
        val restored = open()
        restored.observe(ids, old + 60000)
        ids.forEach { assertEquals(old, restored.first(it)) }
        assertEquals(false, restored.allows("item:1", old))
        assertEquals(true, restored.allows("item:3", System.currentTimeMillis() + 1000))
        assertEquals(true, FeedDismissals(context, endpoint, token + "b").allows("item:1", old))
    }

    @Test fun emptyFeedOmitsDecorativeHintAndFiltersButKeepsRequestStatus() {
        rule.setContent {
            MaterialTheme {
                ModulePage {
                    FeedContent(FeedState(), null, false, false, null, {}, {}, {}, {},
                        privateRequests = { show ->
                            if (show) androidx.compose.material3.Text("No hay solicitudes pendientes.")
                        },
                        githubAlerts = {})
                }
            }
        }
        rule.onNodeWithTag("rc-feed-ready").assertExists()
        rule.onNodeWithText("Actividad reciente").assertExists()
        rule.onNodeWithText("desliza hacia abajo", substring = true, ignoreCase = true).assertDoesNotExist()
        rule.onNodeWithText("No hay solicitudes pendientes.").assertExists()
        rule.onNodeWithText("Todos").assertDoesNotExist()
        rule.onNodeWithText("Operaciones").assertDoesNotExist()
        rule.onNodeWithText("github").assertDoesNotExist()
    }

}
