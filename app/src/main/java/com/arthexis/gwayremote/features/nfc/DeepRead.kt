package com.arthexis.gwayremote.features.nfc

import android.nfc.NdefRecord
import android.nfc.Tag
import android.nfc.tech.MifareClassic
import android.nfc.tech.MifareUltralight
import android.nfc.tech.Ndef
import java.io.IOException

// Called on the NFC reader callback thread. Never retain a Tag or dispatch a record as an intent.
internal fun inspectTag(tag: Tag): DeepReading {
    val technologies = tag.techList.joinToString(" · ") { it.substringAfterLast('.') }
    val unavailable = DeepReading("$technologies\nLectura incompleta. Retira la tarjeta y vuelve a acercarla.")
    return try {
        val classic = MifareClassic.get(tag)
        val ndef = Ndef.get(tag)
        if (classic?.size == MifareClassic.SIZE_1K && ndef == null) {
            val result = inspectClassic(classic)
            return result.copy(summary = "$technologies · 1 KiB\n${result.summary}")
        }
        if (ndef != null) inspectNdef(technologies, ndef)
        else {
            val ultra = MifareUltralight.get(tag)
                ?: return DeepReading("$technologies\nSin NDEF ni acceso compatible a bloques. Solo UID.")
            // Pages 4–15 are the common user area. Do not probe keys or configuration pages.
            val bytes = ultra.use {
                it.connect()
                it.readPages(4) + it.readPages(8) + it.readPages(12)
            }
            DeepReading("$technologies\nSin NDEF · Vista parcial", listOf(
                PayloadPreview("Páginas 4–15", null, hexPreview(bytes))
            ))
        }
    } catch (_: ClassicAccessDenied) {
        DeepReading("$technologies\nAcceso denegado con la clave A de fábrica.")
    } catch (_: IOException) {
        unavailable
    } catch (_: RuntimeException) {
        unavailable
    }
}

// Auto-launch uses only discovery data. Never connect to a Tag supplied by an intent.
internal fun cachedInspection(tag: Tag): DeepReading? = try {
    Ndef.get(tag)?.let { inspectNdef("NFC-A · NDEF", it) }
} catch (_: RuntimeException) {
    null
}

private fun inspectNdef(technologies: String, ndef: Ndef): DeepReading {
    val access = if (ndef.isWritable) "admite escritura" else "solo lectura"
    val header = "$technologies\nCapacidad NDEF: ${ndef.maxSize} bytes · $access"
    val records = ndef.cachedNdefMessage?.records ?: return DeepReading("$header\nSin mensaje NDEF.")
    var remaining = PREVIEW_BYTES
    val previews = mutableListOf<PayloadPreview>()
    for (record in records.take(PREVIEW_RECORDS)) {
        if (remaining == 0) break
        val payload = record.payload
        val size = minOf(payload.size, remaining)
        remaining -= size
        val truncated = size < payload.size
        val bytes = if (truncated) payload.copyOf(size) else payload
        val type = record.type
        val wellKnown = record.tnf == NdefRecord.TNF_WELL_KNOWN
        val mime = record.toMimeType()?.let { visibleText(it) }
        val text = when {
            truncated -> null
            wellKnown && type.contentEquals(NdefRecord.RTD_TEXT) ->
                decodeTextRecord(bytes) ?: "Texto NDEF inválido"
            wellKnown && type.contentEquals(NdefRecord.RTD_URI) ||
                record.tnf == NdefRecord.TNF_ABSOLUTE_URI ->
                record.toUri()?.toString()?.let { visibleText(it) } ?: "URI inválida"
            mime?.startsWith("text/") == true || mime in listOf("application/x-sh", "application/x-shellscript") ->
                visibleText(bytes.toString(Charsets.UTF_8))
            else -> null
        }
        val kind = when {
            truncated -> "Vista parcial"
            text != null && looksLikeShell(text) -> "Posible shell · Solo texto"
            mime != null -> mime
            text != null -> "URI"
            else -> "TNF ${record.tnf}"
        }
        previews += PayloadPreview("#${previews.size + 1} · $kind · ${payload.size} bytes", text, hexPreview(bytes))
    }
    return DeepReading("$header\nRegistros: ${previews.size} de ${records.size}", previews)
}

// Match the default Key A configuration of gway-rfid. Stop at the first denied sector.
private fun inspectClassic(card: MifareClassic): DeepReading {
    return card.use {
        card.connect()
        var currentSector = -1
        inspectGwy { block ->
            val sector = card.blockToSector(block)
            if (sector != currentSector) {
                if (!card.authenticateSectorWithKeyA(sector, MifareClassic.KEY_DEFAULT)) {
                    throw ClassicAccessDenied()
                }
                currentSector = sector
            }
            card.readBlock(block)
        }
    }
}

private class ClassicAccessDenied : IOException()
