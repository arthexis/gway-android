package com.arthexis.gwayremote.features.baraja

import org.junit.Assert.*
import org.junit.Test

class DeckTest {
    @Test fun hiddenNotesSurviveFlipsRemovalResetRenameAndReload() {
        val card = 18 // six of hearts
        val original = Deck().annotate(card, "Copa ☕ · línea\n二")
        val checked = original.mark(card, false)
        assertTrue(checked.shown.isEmpty())
        assertNull(checked.noteAfterFlip(original, card))
        val shown = checked.mark(card, true)
        assertEquals(original.notes[card], shown.noteAfterFlip(checked, card))
        assertNull(shown.noteAfterFlip(shown, card))
        assertEquals(shown, shown.mark(card, true))
        assertEquals(checked, shown.remove(card, true))
        val again = shown.remove(card, true).mark(card, true).reset()
        assertEquals(original, again)
        val other = Deck(name = "Otro", jokers = 3).annotate(card, "Otra").mark(card, true)
        val lib = Library(listOf(shown, other))
        val updated = lib.replace(again.copy(name = "Mesa"))
        val loaded = Library.decode(updated.encode())
        assertEquals(updated, loaded)
        assertEquals(other, loaded.decks.last())
        assertEquals(original.notes, loaded.current.mark(card, true).notes)
        assertTrue(loaded.current.annotate(card, "").notes.isEmpty())
        assertEquals(shown, lib.current)
    }

    @Test fun jokersAreDistinctAndPreserveOrder() {
        val d = Deck(jokers = 3).mark(54, true).mark(52, true).mark(53, true)
        assertEquals(55, d.size)
        assertEquals(listOf(54, 52, 53), d.shown)
        assertEquals(3, d.shown.map { d.label(it) }.distinct().size)
        assertEquals(d, Library.decode(Library().add(d).encode()).current)
        assertTrue(runCatching { Deck().mark(52, true) }.isFailure)
    }

    @Test fun olderLocalRecordDefaultsToEmptyNotesAndReviews() {
        val old = Library.decode("""{"decks":[{"id":"one","name":"Mesa","shown":[5,5]}]}""")
        assertEquals(Deck(id = "one", name = "Mesa", shown = listOf(5)), old.current)
        assertTrue(runCatching { Library.decode("""{"version":2}""") }.isFailure)
    }

    @Test fun independentJokersAcrossDecksAndFlips() {
        for (count in listOf(0, 2, 4, 12)) {
            var deck = Deck(jokers = count)
            assertTrue(runCatching { deck.mark(52 + count, true) }.isFailure)
            for (id in 52 until deck.size) deck = deck.annotate(id, "Nota $id")
            assertEquals(count, deck.minimumJokers)
            for (id in 52 until deck.size) {
                val checked = deck.mark(id, false)
                assertNull(checked.noteAfterFlip(deck, id))
                val shown = checked.mark(id, true)
                assertEquals("Nota $id", shown.noteAfterFlip(checked, id))
                assertNull(shown.noteAfterFlip(Deck(jokers = count), id))
                assertEquals(checked, shown.remove(id, true))
                assertEquals(deck, Library.decode(Library(listOf(shown.reset())).encode()).current)
                assertTrue(runCatching { deck.copy(jokers = count - 1) }.isFailure)
            }
        }
    }
}
