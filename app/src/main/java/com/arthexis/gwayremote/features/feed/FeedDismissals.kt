package com.arthexis.gwayremote.features.feed

import android.content.Context
import android.util.AtomicFile
import androidx.compose.runtime.*
import androidx.compose.material3.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import java.io.File
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import org.json.JSONObject

private fun digest(value: String) = MessageDigest.getInstance("SHA-256")
    .digest(value.toByteArray()).let { java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(it) }

// Independent of the disposable 24h page cache. Never store tokens or card content.
// Home and Settings use this on the main thread, keyed to the saved connection.
internal class FeedDismissals(context: Context, endpoint: String, token: String) {
    private val scope = digest(FeedTransport(context, endpoint).cacheIdentity() + "\n" + token)
    private val file = AtomicFile(File(context.noBackupFilesDir, "feed-marks-$scope.json"))
    private fun load() = try {
        JSONObject(file.readFully().decodeToString())
    } catch (_: java.io.FileNotFoundException) { JSONObject() }

    private var state by mutableStateOf(runCatching { load() }.getOrNull())
    var failed by mutableStateOf(state == null)
        private set

    private fun edit(change: (JSONObject) -> Unit): Boolean {
        val result = runCatching {
            val next = load()
            change(next)
            val now = System.currentTimeMillis()
            next.keys().asSequence().filter { it.startsWith("hide:") && next.getLong(it) <= now }
                .toList().forEach { next.remove(it) }
            val bytes = next.toString().toByteArray()
            val stream = file.startWrite()
            try {
                stream.write(bytes)
                file.finishWrite(stream)
            } catch (e: Exception) {
                file.failWrite(stream)
                throw e
            }
            state = next
        }
        failed = result.isFailure
        return result.isSuccess
    }

    fun clear(now: Long) = edit { it.put("through", maxOf(it.optLong("through"), now)) }

    fun dismiss(id: String, received: Long) = edit {
        it.put("hide:" + digest(id), received + WEEK_MS)
    }

    fun allows(id: String, received: Long): Boolean {
        val current = state ?: return false
        return received > current.optLong("through") && !current.has("hide:" + digest(id))
    }

    // Remote timestamps the authenticated snapshot, not each alert. Pin its
    // first observed timestamp so hourly snapshots cannot renew the same ID.
    fun observe(ids: List<String>, stamp: Long) {
        val missing = ids.map { "seen:" + digest(it) }.filter { state?.has(it) != true }
        if (missing.isNotEmpty()) edit { doc ->
            missing.forEach { if (!doc.has(it)) doc.put(it, stamp) }
        }
    }

    fun first(id: String) = state?.optLong("seen:" + digest(id)) ?: 0L
}

@Composable
internal fun ClearFeedButton(endpoint: String, token: String) {
    val context = LocalContext.current
    var confirm by remember(endpoint, token) { mutableStateOf(false) }
    var result by remember(endpoint, token) { mutableStateOf<String?>(null) }
    OutlinedButton(onClick = { confirm = true }) { Text("Limpiar todo el feed") }
    result?.let { Text(it) }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("¿Limpiar todo el feed?") },
        text = { Text("Oculta las tarjetas actuales de esta cuenta en este dispositivo. No responde solicitudes ni borra el historial de operaciones.") },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } },
        confirmButton = {
            TextButton(onClick = {
                confirm = false
                result = if (runCatching {
                    FeedDismissals(context, endpoint, token).clear(System.currentTimeMillis())
                }.getOrDefault(false)) "Feed limpio" else "No se pudo limpiar el feed"
            }) { Text("Limpiar") }
        }
    )
}

internal fun receiptLabel(received: Long, now: Long, zone: ZoneId): String {
    val local = Instant.ofEpochMilli(received).atZone(zone)
        .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
    return "$local · ${ageLabel(received, now)}"
}

@Composable
internal fun ReceiptLine(received: Long, now: Long, modifier: Modifier = Modifier) {
    Text(receiptLabel(received, now, ZoneId.systemDefault()), modifier, style = MaterialTheme.typography.bodySmall)
}
