package com.arthexis.gwayremote.features.nfc

// Match ocpp_csms/rfid/authorization.py. Keep only exact identifiers and enabled flags.
internal fun parseCsmsList(csv: String): Map<String, Boolean> {
    val entries = mutableMapOf<String, Boolean>()
    var columns: List<String>? = null
    var first = true
    for (row in csvRows(csv.removePrefix("\uFEFF"))) {
        if (row.all { it.isBlank() } || row.first().startsWith("#")) continue
        if (first) {
            first = false
            val names = row.map { it.lowercase() }
            if ("rfid" in names) {
                require(names.distinct() == names && names.all { it in listOf("rfid", "name", "enabled") })
                columns = names
                continue
            }
        }
        val layout = columns ?: listOf("rfid", "name", "enabled")
        require(row.size <= layout.size)
        val id = row.getOrNull(layout.indexOf("rfid")).orEmpty()
        require(id.isNotEmpty() && id !in entries)
        entries[id] = when (row.getOrNull(layout.indexOf("enabled")).orEmpty().lowercase()) {
            "", "true", "1", "yes" -> true
            "false", "0", "no" -> false
            else -> throw IllegalArgumentException()
        }
    }
    return entries
}

private fun csvRows(input: String) = sequence<List<String>> {
    var pos = 0
    while (pos < input.length) {
        val row = mutableListOf<String>()
        while (true) {
            require(row.size < 3 || row.first().startsWith("#"))
            val field = StringBuilder()
            if (input.getOrNull(pos) == '"') {
                pos++
                while (true) {
                    require(pos < input.length)
                    val c = input[pos++]
                    if (c != '"') field.append(c)
                    else if (input.getOrNull(pos) == '"') {
                        field.append('"')
                        pos++
                    } else break
                }
            } else {
                while (pos < input.length && input[pos] !in ",\r\n") field.append(input[pos++])
            }
            row.add(field.toString().trim())
            if (input.getOrNull(pos) != ',') break
            pos++
        }
        if (pos < input.length) {
            require(input[pos] == '\r' || input[pos] == '\n')
            if (input[pos++] == '\r' && input.getOrNull(pos) == '\n') pos++
        }
        yield(row)
    }
}

internal fun csmsVerdict(scan: NfcReading, entries: Map<String, Boolean>?, reverse: Boolean): String {
    val uid = scan.idTag ?: return "Formato incompatible con el perfil de 4 bytes."
    val id = if (reverse) uid.chunked(2).reversed().joinToString("") else uid
    val result = when {
        entries == null -> "Sin verificar · Carga la lista de la instalación."
        entries[id] == true -> "Habilitada en la lista"
        entries[id] == false -> "Bloqueada en la lista"
        else -> "No registrada en la lista"
    }
    return "$result\nidTag: $id"
}
