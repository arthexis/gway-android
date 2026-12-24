package com.arthexis.gwayremote.features.nfc

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.security.MessageDigest

// gway-rfid/card.py and storage.py: block 1 commits the payload; never read trailers.
internal fun inspectGwy(readBlock: (Int) -> ByteArray): DeepReading {
    val header = readBlock(1)
    if (header.size != 16 || header.decodeToString(0, 4) != "GWY1") {
        return DeepReading("Sin cabecera GWY1.")
    }
    val flags = header[5].toInt()
    val length = ByteBuffer.wrap(header).getShort(6).toInt()
    if (header[4].toInt() != 1 || flags !in listOf(0, 1, 3) || length !in 1..736) {
        return DeepReading("GWY1 · Versión, formato o longitud no compatible.")
    }
    if (flags == 3) return DeepReading("GWY1 · Shell cifrado · $length bytes · Solo cabecera")
    val payload = ByteArray(length)
    var block = 2
    for (offset in payload.indices step 16) {
        if (block % 4 == 3) block++
        val bytes = readBlock(block++)
        if (bytes.size != 16) throw IOException("Incomplete block")
        bytes.copyInto(payload, offset, 0, minOf(16, length - offset))
    }
    val digest = MessageDigest.getInstance("SHA-256").digest(payload)
    if (!header.copyOfRange(8, 16).contentEquals(digest.copyOf(8))) {
        return DeepReading("GWY1 · El contenido no coincide con la cabecera. Vuelve a leer.")
    }
    val hex = hexPreview(payload)
    if (flags == 0) return DeepReading("GWY1 · argv", listOf(PayloadPreview("CBOR", null, hex)))
    return try {
        ShellEnvelope(payload).preview(hex)
    } catch (_: IllegalArgumentException) {
        DeepReading("GWY1 · Formato shell inválido.")
    } catch (_: CharacterCodingException) {
        DeepReading("GWY1 · Texto UTF-8 inválido.")
    }
}

// Only the fixed, canonical map emitted by gway-rfid/shell_cards.py. No nested values.
private class ShellEnvelope(private val bytes: ByteArray) {
    private var offset = 0

    private fun octet(): Int {
        require(offset < bytes.size)
        return bytes[offset++].toInt() and 255
    }

    private fun number(major: Int): Int {
        val first = octet()
        require(first ushr 5 == major)
        return when (val size = first and 31) {
            in 0..23 -> size
            24 -> octet().also { require(it >= 24) }
            25 -> (octet() * 256 + octet()).also { require(it >= 256) }
            else -> throw IllegalArgumentException()
        }
    }

    private fun string(): String {
        val size = number(3)
        require(offset + size <= bytes.size)
        val value = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes, offset, size))
        offset += size
        return value.toString()
    }

    fun preview(hex: String): DeepReading {
        require(number(5) == 7 && string() == "v" && number(0) == 1)
        require(string() == "sig" && number(2) == 64)
        offset += 64
        require(string() == "kind" && string() == "shell")
        require(string() == "label")
        val label = string()
        require(label.codePointCount(0, label.length) <= 64 && label.none { it.code < 32 })
        require(string() == "issuer")
        val issuer = string()
        require(issuer.matches(Regex("[A-Za-z0-9][A-Za-z0-9_-]{0,31}")))
        require(string() == "script")
        val script = string()
        require(script.isNotBlank() && '\u0000' !in script)
        require(string() == "timeout")
        val timeout = number(0)
        require(timeout in 1..300 && offset == bytes.size)
        return DeepReading(
            "GWY1 · Shell · Firma NO verificada\nEmisor declarado: $issuer\nEtiqueta: ${visibleText(label)}\nTiempo límite: $timeout s",
            listOf(PayloadPreview("Script · Solo texto", visibleText(script), hex))
        )
    }
}
