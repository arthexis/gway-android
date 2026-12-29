package com.arthexis.gwayremote.features.baraja

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp

@Composable
internal fun BarajaPanel() {
    val prefs = LocalContext.current.getSharedPreferences("baraja", Context.MODE_PRIVATE)
    StoredBaraja(prefs)
}

@Composable
internal fun StoredBaraja(prefs: android.content.SharedPreferences) {
    val initial = remember { runCatching { Library.decode(prefs.getString("library", null)) }.getOrNull() }
    if (initial == null) {
        Text("No se pudo leer Baraja. Los datos se conservaron.", Modifier.padding(20.dp))
        return
    }
    var library by remember { mutableStateOf(initial) }
    var previous by remember { mutableStateOf<Library?>(null) }
    fun save(next: Library, undo: Boolean = false) {
        if (library == next) return
        previous = if (undo) null else library
        library = next
        prefs.edit().putString("library", next.encode()).apply()
    }
    BarajaScreen(library, previous != null, { save(it) }, { previous?.let { save(it, true) } })
}

@Composable
internal fun BarajaScreen(library: Library, canUndo: Boolean, save: (Library) -> Unit, undo: () -> Unit) {
    val deck = library.current
    var suit by rememberSaveable(deck.id) { mutableIntStateOf(0) }
    var mode by rememberSaveable { mutableIntStateOf(0) }
    var dialog by rememberSaveable { mutableStateOf("") }
    var card by rememberSaveable { mutableIntStateOf(0) }
    var input by rememberSaveable { mutableStateOf("") }
    var jokers by rememberSaveable { mutableIntStateOf(0) }
    fun update(next: Deck) = save(library.replace(next))
    fun edit(id: Int) {
        card = id
        input = deck.notes[id].orEmpty()
        dialog = "Nota"
    }
    val reveal = mode == 0
    val history = if (reveal) deck.shown else deck.reviewed
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            library.decks.forEachIndexed { i, d ->
                FilterChip(selected = i == library.active, onClick = { save(library.copy(active = i)) },
                    label = { Text(d.name) })
            }
            TextButton(onClick = { input = ""; jokers = 0; dialog = "Nuevo mazo" }) { Text("+ Mazo") }
        }
        Surface(shape = MaterialTheme.shapes.large, color = colors.primaryContainer) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Text("${deck.size - deck.shown.size} ocultas de ${deck.size}", style = MaterialTheme.typography.headlineSmall)
                Text("Reveladas ${deck.shown.size} · Revisadas ${deck.reviewed.size}",
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Revelar", "Revisar", "Notas").forEachIndexed { i, label ->
                FilterChip(selected = mode == i, onClick = { mode = i }, label = { Text(label) })
            }
        }
        Text(when (mode) {
            0 -> "Toca una carta para revelarla."
            1 -> "Revisar no cambia la visibilidad."
            else -> "Toca una carta para editar su nota."
        }, style = MaterialTheme.typography.bodyMedium)
        if (deck.jokers > 0) {
            Text("Jokers · ${deck.jokers - deck.shown.count { it >= 52 }} ocultos de ${deck.jokers}",
                style = MaterialTheme.typography.titleMedium)
            (52 until deck.size).chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    pair.forEach { id ->
                        val shown = id in deck.shown
                        val checked = id in deck.reviewed
                        val noted = id in deck.notes
                        Surface(Modifier.weight(1f).heightIn(min = 52.dp).semantics {
                            contentDescription = deck.label(id)
                            stateDescription = listOfNotNull(if (shown) "Revelado" else "Oculto",
                                if (checked) "Revisado" else null, if (noted) "Con nota" else null).joinToString()
                        }.clickable(onClickLabel = when {
                            mode == 2 -> "Editar nota"
                            reveal -> if (shown) "Ocultar" else "Revelar"
                            else -> if (checked) "Quitar revisión" else "Revisar"
                        }) {
                            if (mode == 2) edit(id)
                            else update(if (id in history) deck.remove(id, reveal) else deck.mark(id, reveal))
                        }, shape = MaterialTheme.shapes.medium,
                            color = if (shown) colors.primary else colors.surfaceVariant) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(deck.label(id) + (if (checked) " ✓" else "") + (if (noted) " •" else ""))
                            }
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            suits.forEachIndexed { i, symbol ->
                Surface(Modifier.weight(1f).heightIn(min = 52.dp).semantics {
                    contentDescription = suitNames[i]
                    selected = suit == i
                }.clickable { suit = i }, shape = MaterialTheme.shapes.medium,
                    color = if (i == suit) colors.primary else colors.surfaceVariant) {
                    Box(contentAlignment = Alignment.Center) { Text(symbol, style = MaterialTheme.typography.headlineSmall) }
                }
            }
        }
        Text("${suitNames[suit]} · ${13 - deck.shown.count { it / 13 == suit }} ocultas")
        val ids = (0..12).map { suit * 13 + it }
        ids.chunked(5).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                row.forEach { id ->
                    val shown = id in deck.shown
                    val reviewed = id in deck.reviewed
                    val note = id in deck.notes
                    val title = "${ranks[id % 13]} de ${suitNames[suit]}"
                    val marks = (if (reviewed) "✓" else "") + (if (note) " •" else "")
                    Surface(Modifier.weight(1f).heightIn(min = 54.dp).semantics {
                        contentDescription = title
                        stateDescription = listOfNotNull(if (shown) "Revelada" else "Oculta",
                            if (reviewed) "Revisada" else null, if (note) "Con nota" else null).joinToString()
                    }.clickable { if (mode == 2) edit(id) else update(deck.mark(id, reveal)) },
                        shape = MaterialTheme.shapes.small,
                        color = if (shown) colors.primary else colors.surfaceVariant) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Text(ranks[id % 13], style = MaterialTheme.typography.titleMedium)
                            if (marks.isNotEmpty()) Text(marks, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                repeat(5 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Text("Relleno: revelada · ✓ revisada · • nota", style = MaterialTheme.typography.bodySmall)
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            TextButton(enabled = canUndo, onClick = undo) { Text("Deshacer") }
            TextButton(onClick = { dialog = "Revolver" }) { Text("Revolver") }
            TextButton(onClick = { input = deck.name; jokers = deck.jokers; dialog = "Editar mazo" }) { Text("Editar mazo") }
        }
        if (mode != 2) {
            Text(if (reveal) "Reveladas en orden" else "Revisadas en orden", style = MaterialTheme.typography.titleMedium)
            history.forEachIndexed { i, id ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}.  ${deck.label(id)}", Modifier.weight(1f))
                    Row(Modifier.width(168.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { edit(id) }, modifier = Modifier.weight(1f).semantics {
                            contentDescription = "Nota de ${deck.label(id)}"
                        }) { Text(if (id in deck.notes) "Nota •" else "Nota") }
                        TextButton(onClick = { update(deck.remove(id, reveal)) }, modifier = Modifier.weight(1f).semantics {
                            contentDescription = "Quitar ${deck.label(id)}"
                        }) { Text("Quitar") }
                    }
                }
            }
        }
        Text("Ocultas por palo", style = MaterialTheme.typography.titleMedium)
        for (i in suits.indices) {
            val pending = ranks.indices.filter { i * 13 + it !in deck.shown }
            Text(suits[i] + "   " + pending.joinToString("  ") { ranks[it] }.ifEmpty { "—" })
        }
        if (deck.jokers > 0) Text((52 until deck.size).filterNot { it in deck.shown }
            .joinToString { deck.label(it) }.ifEmpty { "Sin comodines ocultos" })
        if (library.decks.size > 1) TextButton(onClick = { dialog = "Eliminar mazo" }) { Text("Eliminar mazo") }
    }
    if (dialog.isEmpty()) return
    val reset = dialog == "Revolver"
    val delete = dialog == "Eliminar mazo"
    val note = dialog == "Nota"
    val valid = reset || delete || note || (input.isNotBlank() && library.decks.none {
        (dialog == "Nuevo mazo" || it.id != deck.id) && it.name.equals(input.trim(), ignoreCase = true)
    })
    AlertDialog(onDismissRequest = { dialog = "" },
        title = { Text(if (note) "Nota · ${deck.label(card)}" else dialog) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                when {
                    reset -> Text("¿Vaciar ambas listas de «${deck.name}»? Se conservan las notas y los comodines.")
                    delete -> Text("¿Eliminar «${deck.name}» y todas sus notas?")
                    else -> {
                        OutlinedTextField(value = input, onValueChange = { input = it },
                            singleLine = !note, label = { Text(if (note) "Nota local" else "Nombre único") })
                        if (!note) {
                            val minimum = if (dialog == "Nuevo mazo") 0 else deck.minimumJokers
                            Text("Jokers · ${52 + jokers} cartas")
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(enabled = jokers > minimum, onClick = { jokers-- }) { Text("Menos") }
                                Text(jokers.toString())
                                TextButton(enabled = jokers < 12, onClick = { jokers++ }) { Text("Más") }
                            }
                            if (minimum > 0) Text("Se conservan los Jokers con notas o marcas.")
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = {
                when {
                    reset -> update(deck.reset())
                    delete -> save(Library(library.decks.filterNot { it.id == deck.id }))
                    note -> update(deck.annotate(card, input))
                    dialog == "Nuevo mazo" -> save(library.add(Deck(name = input.trim(), jokers = jokers)))
                    else -> update(deck.copy(name = input.trim(), jokers = jokers))
                }
                dialog = ""
            }) { Text(when {
                reset -> "Confirmar"
                delete -> "Eliminar"
                note && input.isEmpty() && card in deck.notes -> "Borrar nota"
                else -> "Guardar"
            }) }
        },
        dismissButton = { TextButton(onClick = { dialog = "" }) { Text("Cancelar") } })
}
