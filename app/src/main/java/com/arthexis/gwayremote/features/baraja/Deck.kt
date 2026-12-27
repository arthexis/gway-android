package com.arthexis.gwayremote.features.baraja

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

internal val ranks = listOf("A") + (2..10).map { it.toString() } + listOf("J", "Q", "K")
internal val suits = listOf("♠", "♥", "♦", "♣")
internal val suitNames = listOf("Picas", "Corazones", "Diamantes", "Tréboles")

internal data class Deck(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Mi mazo",
    val jokers: Int = 0,
    val reviewed: List<Int> = emptyList(),
    val shown: List<Int> = emptyList(),
    val notes: Map<Int, String> = emptyMap()
) {
    val size get() = 52 + jokers
    init {
        require(name.isNotBlank() && id.isNotBlank() && jokers in 0..12)
        require((reviewed + shown + notes.keys).all { it in 0 until size })
        require(shown.distinct() == shown && reviewed.distinct() == reviewed)
    }

    val minimumJokers get() = ((reviewed + shown + notes.keys).maxOrNull()?.minus(51) ?: 0).coerceAtLeast(0)
    fun label(card: Int) = if (card >= 52) "Joker ${card - 51}"
        else "${ranks[card % 13]} ${suits[card / 13]}"
    fun mark(card: Int, reveal: Boolean): Deck = when {
        reveal -> copy(shown = (shown + card).distinct())
        else -> copy(reviewed = (reviewed + card).distinct())
    }
    fun remove(card: Int, reveal: Boolean) =
        if (reveal) copy(shown = shown - card) else copy(reviewed = reviewed - card)
    fun reset() = copy(shown = emptyList(), reviewed = emptyList())
    fun annotate(card: Int, text: String) =
        copy(notes = if (text.isEmpty()) notes - card else notes + (card to text))

    // An eventual speech consumer can receive just this note after a new flip.
    fun noteAfterFlip(previous: Deck, card: Int): String? =
        notes[card]?.takeIf { previous.id == id && card in shown && card !in previous.shown }
}

internal data class Library(val decks: List<Deck> = listOf(Deck()), val active: Int = 0) {
    init {
        require(active in decks.indices && decks.distinctBy { it.id }.size == decks.size)
    }
    val current get() = decks[active]
    fun replace(deck: Deck): Library {
        require(deck.id == current.id)
        return copy(decks = decks.mapIndexed { i, old -> if (i == active) deck else old })
    }
    fun add(deck: Deck) = Library(decks + deck, decks.size)

    fun encode(): String = JSONObject().apply {
        put("version", 1)
        put("active", active)
        put("decks", JSONArray().apply {
            decks.forEach { d ->
                put(JSONObject().apply {
                    put("id", d.id)
                    put("name", d.name)
                    put("jokers", d.jokers)
                    put("reviewed", JSONArray(d.reviewed))
                    put("shown", JSONArray(d.shown))
                    put("notes", JSONObject().apply {
                        d.notes.forEach { (key, text) -> put(key.toString(), text) }
                    })
                })
            }
        })
    }.toString()

    companion object {
        fun decode(raw: String?): Library {
            if (raw == null) return Library()
            val root = JSONObject(raw)
            require(root.optInt("version", 0) in 0..1)
            val decks = root.getJSONArray("decks")
            return Library(List(decks.length()) { index ->
                val d = decks.getJSONObject(index)
                fun ids(key: String): List<Int> {
                    val values = d.optJSONArray(key) ?: return emptyList()
                    return List(values.length()) { values.getInt(it) }.distinct()
                }
                val notes = d.optJSONObject("notes") ?: JSONObject()
                Deck(d.getString("id"), d.getString("name"), d.optInt("jokers", 0),
                    ids("reviewed"), ids("shown"),
                    notes.keys().asSequence().associate { it.toInt() to notes.getString(it) })
            }, root.optInt("active", 0))
        }
    }
}
