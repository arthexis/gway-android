package com.arthexis.gwayremote.features.baraja

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class BarajaScreenTest {
    @get:Rule val rule = createComposeRule()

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
        rule.onNodeWithText("51 ocultas de 52").assertExists()
        rule.onNodeWithText("Revolver").performScrollTo().performClick()
        rule.onNodeWithText("Confirmar").performClick()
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
        fun tap(name: String) = rule.onNodeWithContentDescription(name).performScrollTo().performClick()
        tap("Joker 4")
        tap("Joker 1")
        for (action in listOf("Nota de", "Quitar")) {
            fun left(i: Int) = rule.onNodeWithContentDescription("$action Joker $i").getUnclippedBoundsInRoot().left
            assertEquals(left(1), left(4))
        }
        tap("Nota de Joker 4")
        rule.onNodeWithText("Garantía ".repeat(100)).assertExists()
        rule.onNodeWithText("Cancelar").performClick()
        tap("Joker 4")
        rule.onNodeWithText("Revisar").performScrollTo().performClick()
        tap("Joker 4")
        rule.runOnIdle {
            assertEquals(listOf(52), state.value.current.shown)
            assertEquals(listOf(55), state.value.current.reviewed)
        }
        rule.onNodeWithText("Mesa").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Joker 1").assertDoesNotExist()
    }
}
