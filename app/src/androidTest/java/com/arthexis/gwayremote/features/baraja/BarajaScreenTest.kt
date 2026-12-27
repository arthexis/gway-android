package com.arthexis.gwayremote.features.baraja

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class BarajaScreenTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    // The platform dialog owns the input window until dismissal has completed.
    private fun awaitPanel() {
        rule.waitUntil(5_000) {
            rule.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() &&
                rule.activity.hasWindowFocus()
        }
    }

    @Test fun twoTapsReviewResetAndUndo() {
        val state = mutableStateOf(Library())
        val previous = mutableStateOf<Library?>(null)
        rule.setContent {
            BarajaScreen(state.value, previous.value != null, {
                previous.value = state.value
                state.value = it
            }, { state.value = requireNotNull(previous.value) })
        }
        rule.onNodeWithContentDescription("Corazones").performScrollTo().performClick()
        fun six() = rule.onNodeWithContentDescription("6 de Corazones").performScrollTo().performClick()
        six()
        six()
        rule.onNodeWithText("51 ocultas de 52").assertExists()
        rule.onNodeWithText("Revisar").performScrollTo().performClick()
        six()
        rule.onNodeWithText("Reveladas 1 · Revisadas 1").assertExists()
        rule.onNodeWithText("Revolver").performScrollTo().performClick()
        rule.onNodeWithText("Cancelar").performClick()
        awaitPanel()
        rule.onNodeWithText("51 ocultas de 52").assertExists()
        rule.onNodeWithText("Revolver").performScrollTo().performClick()
        rule.onNodeWithText("Confirmar").performClick()
        awaitPanel()
        rule.onNodeWithText("52 ocultas de 52").assertExists()
        rule.onNodeWithText("Deshacer").performScrollTo().performClick()
        rule.runOnIdle { assertEquals(listOf(18), state.value.current.shown) }
    }

    @Test fun independentJokersAt360dp() {
        val deck = Deck(name = "Avon Ross", jokers = 4).annotate(55, "Garantía ".repeat(100))
        val state = mutableStateOf(Library(listOf(deck, Deck(name = "Mesa"))))
        rule.setContent {
            Box(Modifier.width(360.dp)) {
                BarajaScreen(state.value, false, { state.value = it }, {})
            }
        }
        rule.onNodeWithText("Mesa").assertIsDisplayed().performClick()
        rule.onNodeWithContentDescription("Joker 1").assertDoesNotExist()
        rule.onNodeWithText("Avon Ross").performClick()
        fun tap(name: String) = rule.onNodeWithContentDescription(name).performScrollTo().performClick()
        tap("Joker 4")
        tap("Joker 4")
        rule.runOnIdle { assertTrue(state.value.current.shown.isEmpty()) }
        tap("Joker 4")
        tap("Joker 1")
        rule.runOnIdle { assertEquals(listOf(55, 52), state.value.current.shown) }
        for (action in listOf("Nota de", "Quitar")) {
            fun left(i: Int) = rule.onNodeWithContentDescription("$action Joker $i").getUnclippedBoundsInRoot().left
            assertEquals(left(1), left(4))
        }
        tap("Nota de Joker 4")
        rule.onNodeWithText("Garantía ".repeat(100)).assertExists()
        rule.onNodeWithText("Cancelar").performClick()
        awaitPanel()
        rule.onNodeWithContentDescription("Quitar Joker 4").performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick)
        rule.runOnIdle { assertEquals("after removal", listOf(52), state.value.current.shown) }
        rule.onNodeWithText("Revisar").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        rule.onNodeWithText("Revisadas en orden").assertExists()
        tap("Joker 4")
        rule.runOnIdle {
            assertEquals(listOf(52), state.value.current.shown)
            assertEquals(listOf(55), state.value.current.reviewed)
        }
        rule.onNodeWithText("Mesa").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        rule.runOnIdle { assertEquals("Mesa", state.value.current.name) }
        rule.onNodeWithContentDescription("Joker 1").assertDoesNotExist()
    }

    @Test fun migrateAndRecoverTwoJokersAfterReopeningPanel() {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("baraja-test", 0)
        val legacy = """{"decks":[{"id":"fixture","name":"Viaje","jokers":2,"shown":[53]}]}"""
        prefs.edit().putString("library", legacy).commit()
        val generation = mutableStateOf(0)
        try {
            rule.setContent { androidx.compose.runtime.key(generation.value) { StoredBaraja(prefs) } }
            rule.onNodeWithContentDescription("Joker 3").assertDoesNotExist()
            rule.onNodeWithText("Notas").performScrollTo().performClick()
            rule.onNodeWithContentDescription("Joker 2").performScrollTo().performClick()
            rule.onNode(hasSetTextAction()).performTextInput("Garantia")
            rule.onNodeWithText("Guardar").performClick()
            awaitPanel()
            rule.runOnIdle { assertEquals("Garantia", Library.decode(prefs.getString("library", null)).current.notes[53]) }
            rule.onNodeWithText("Revolver").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            rule.onNodeWithText("Confirmar").performClick()
            awaitPanel()
            rule.runOnIdle { generation.value++ }
            rule.onNodeWithText("54 ocultas de 54").assertExists()
            rule.onNodeWithContentDescription("Joker 2").performScrollTo().performClick()
            rule.onNodeWithContentDescription("Nota de Joker 2").performScrollTo().performClick()
            rule.onNodeWithText("Garantia").assertExists()
            rule.runOnIdle {
                val restored = Library.decode(prefs.getString("library", null)).current
                assertEquals("fixture", restored.id)
                assertEquals(listOf(53), restored.shown)
                assertEquals("Garantia", restored.notes[53])
            }
        } finally {
            prefs.edit().remove("library").commit()
        }
    }
}
