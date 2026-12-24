package com.arthexis.gwayremote.features.nfc

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException

internal const val PREVIEW_BYTES = 2048
internal const val PREVIEW_RECORDS = 16

internal fun visibleText(value: String): String = buildString {
    for (c in value) {
        when {
            c == '\n' -> append(c)
            c.isISOControl() || c.category == CharCategory.FORMAT ->
                append("\\u" + c.code.toString(16).padStart(4, '0'))
            else -> append(c)
        }
    }
}

internal fun decodeTextRecord(bytes: ByteArray): String? {
    val status = bytes.firstOrNull()?.toInt() ?: return null
    val start = 1 + (status and 63)
    if (status and 64 != 0 || start > bytes.size) return null
    val encoding = if (status and 128 == 0) Charsets.UTF_8 else Charsets.UTF_16
    return try {
        visibleText(encoding.newDecoder().decode(ByteBuffer.wrap(bytes, start, bytes.size - start)).toString())
    } catch (_: CharacterCodingException) {
        null
    }
}

internal fun hexPreview(bytes: ByteArray): String = buildString {
    for (offset in bytes.indices step 8) {
        if (offset > 0) append('\n')
        val row = bytes.slice(offset until minOf(offset + 8, bytes.size))
        append(row.joinToString(" ") { (it.toInt() and 255).toString(16).padStart(2, '0') }
            .uppercase().padEnd(23))
        append("  ")
        row.forEach { append(if (it in 32..126) it.toInt().toChar() else '.') }
    }
}

internal fun looksLikeShell(text: String): Boolean =
    Regex("""^(?:#!\s*\S*/(?:ba|da|z|k|mk)?sh\b|(?:sudo|sh|bash|echo|systemctl|uptime|gway|ls|cat|df|pwd)(?:\s|$))""")
        .containsMatchIn(text.trimStart())

internal data class PayloadPreview(val title: String, val content: String?, val hex: String)
internal data class DeepReading(val summary: String, val previews: List<PayloadPreview> = emptyList())
