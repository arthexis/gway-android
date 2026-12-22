package com.arthexis.gwayremote.features.nfc

import android.content.Intent
import android.nfc.NfcAdapter
import android.nfc.NfcManager
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

class NfcDiagnosticActivity : ComponentActivity() {
    private var reader: NfcAdapter? = null
    private var session = 0
    private var status by mutableStateOf("")
    private var disabled by mutableStateOf(false)
    private var reading by mutableStateOf<NfcReading?>(null)
    private var count by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                Surface(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Text("Diagnóstico NFC", style = MaterialTheme.typography.headlineMedium)
                        Text(status)
                        if (disabled) {
                            val settings = Intent(Settings.ACTION_NFC_SETTINGS)
                            if (settings.resolveActivity(packageManager) != null) {
                                Button(onClick = { startActivity(settings) }) { Text("Abrir ajustes de NFC") }
                            }
                        }
                        reading?.let { scan ->
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Lectura #$count · NFC-A · ${scan.size} bytes")
                                    Text("UID", style = MaterialTheme.typography.labelLarge)
                                    Text(scan.uid.ifEmpty { "Sin identificador" },
                                        style = MaterialTheme.typography.headlineSmall, fontFamily = FontFamily.Monospace)
                                    Text(if (scan.idTag != null) "idTag OCPP candidato: ${scan.idTag}"
                                        else "Se esperaban 4 bytes. No se propone un idTag.")
                                }
                            }
                            Text("Retira la tarjeta antes de acercar la siguiente.")
                            OutlinedButton(onClick = { reading = null }) { Text("Limpiar lectura") }
                        }
                        Text("Solo lectura. El UID se borra al salir de esta pantalla. No se consulta ni modifica la autorización de carga.")
                        TextButton(onClick = { finish() }) { Text("Cerrar") }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val active = ++session
        disabled = false
        try {
            val adapter = getSystemService(NfcManager::class.java)?.defaultAdapter
            if (adapter == null) {
                status = "Este dispositivo no tiene lector NFC disponible."
                return
            }
            if (!adapter.isEnabled) {
                disabled = true
                status = "Activa NFC en los ajustes del teléfono y vuelve aquí."
                return
            }
            adapter.enableReaderMode(this, { tag ->
                val scan = readNfcA(tag.id ?: byteArrayOf())
                runOnUiThread {
                    if (active == session) {
                        reading = scan
                        count++
                    }
                }
            }, NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK, null)
            reader = adapter
            status = "Lector activo · Acerca una tarjeta a la parte posterior del teléfono."
        } catch (_: RuntimeException) {
            status = "No se pudo activar el lector NFC. Revisa los ajustes y vuelve a abrir el diagnóstico."
        }
    }

    override fun onPause() {
        session++
        reading = null
        count = 0
        try {
            reader?.disableReaderMode(this)
        } catch (_: RuntimeException) {
            // The NFC service may already be gone. Late callbacks are ignored.
        } finally {
            reader = null
            super.onPause()
        }
    }
}
