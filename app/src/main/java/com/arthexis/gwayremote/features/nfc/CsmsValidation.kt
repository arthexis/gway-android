package com.arthexis.gwayremote.features.nfc

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer

@Composable
internal fun CsmsValidation(scan: NfcReading?) {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    var entries by remember { mutableStateOf<Map<String, Boolean>?>(null) }
    var reverse by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            entries = null
            failed = false
            loading = true
            scope.launch {
                try {
                    entries = withContext(Dispatchers.IO) {
                        val buffer = ByteArray(512 * 1024 + 1)
                        var used = 0
                        requireNotNull(resolver.openInputStream(uri)).use { source ->
                            while (true) {
                                val count = source.read(buffer, used, buffer.size - used)
                                if (count < 0) break
                                require(count > 0)
                                used += count
                                require(used < buffer.size)
                            }
                        }
                        parseCsmsList(Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(buffer, 0, used)).toString())
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    failed = true
                } finally {
                    loading = false
                }
            }
        }
    }
    Text("Validación OCPP", style = MaterialTheme.typography.titleMedium)
    Text("Compara con una copia de rfid.csv de la instalación. No confirma el estado actual del cargador.")
    OutlinedButton(enabled = !loading, onClick = { picker.launch(arrayOf("*/*")) }) {
        Text(if (loading) "Leyendo…" else "Cargar rfid.csv")
    }
    if (failed) Text("Lista inválida o ilegible. Usa CSV UTF-8 de hasta 512 KiB.", color = MaterialTheme.colorScheme.error)
    entries?.let { list ->
        TextButton(onClick = { entries = null }) { Text("Quitar lista · ${list.size} registros") }
    }
    FilterChip(selected = reverse, onClick = { reverse = !reverse },
        label = { Text("Invertir bytes del UID") })
    if (scan != null && !loading) {
        Text(csmsVerdict(scan, entries, reverse), style = MaterialTheme.typography.titleMedium)
    }
}
