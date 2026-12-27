package com.arthexis.gwayremote.features.baraja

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
        rule.onNodeWithText("1 reveladas · 1 revisadas").assertExists()
        rule.onNodeWithText("Revolver").performScrollTo().performClick()
        rule.onNodeWithText("Cancelar").performClick()
        rule.onNodeWithText("51 ocultas de 52").assertExists()
        rule.onNodeWithText("Revolver").performScrollTo().performClick()
        rule.onNodeWithText("Confirmar").performClick()
        rule.onNodeWithText("52 ocultas de 52").assertExists()
        rule.onNodeWithText("Deshacer").performScrollTo().performClick()
        rule.runOnIdle { assertEquals(listOf(18), state.value.current.shown) }
    }
}
