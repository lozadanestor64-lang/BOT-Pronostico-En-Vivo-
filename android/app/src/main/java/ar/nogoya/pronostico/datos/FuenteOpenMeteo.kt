package ar.nogoya.pronostico.datos

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Respaldo: si latest.txt de GitHub está vencido (el bot no corrió), la app consulta Open-Meteo
 * directamente y arma el mismo texto que genera el motor Python. Así "Actualizar" siempre trae
 * datos nuevos. Si algo no es confiable lanza IOException (nunca inventa datos).
 */
class FuenteOpenMeteo(
    private val reloj: () -> ZonedDateTime = { ZonedDateTime.now(ZONA_NOGOYA) },
) : FuenteTexto {

    override fun descargar(): String {
        val ahora = reloj()
        try {
            val crudo = JSONObject(pedir(URL_PRINCIPAL))
            val modelos: JSONObject? = try {
                JSONObject(pedir(URL_MODELOS))
            } catch (e: Exception) {
                null
            }
            return ConstructorTexto.construir(crudo, modelos, ahora)
        } catch (e: JSONException) {
            throw IOException("Open-Meteo devolvió datos ilegibles")
        }
    }

    private fun pedir(direccion: String): String {
        val conexion = URL(direccion).openConnection() as HttpURLConnection
        try {
            conexion.connectTimeout = 10_000
            conexion.readTimeout = 15_000
            conexion.requestMethod = "GET"
            conexion.setRequestProperty("User-Agent", "PronosticoNogoya-Android/1.0")
            val codigo = conexion.responseCode
            if (codigo != 200) throw IOException("Open-Meteo respondió HTTP $codigo")
            val salida = ByteArrayOutputStream()
            conexion.inputStream.use { entrada ->
                val buffer = ByteArray(4096)
                while (true) {
                    val leidos = entrada.read(buffer)
                    if (leidos < 0) break
                    salida.write(buffer, 0, leidos)
                    if (salida.size() > 2_000_000) throw IOException("respuesta demasiado grande")
                }
            }
            return String(salida.toByteArray(), Charsets.UTF_8)
        } finally {
            conexion.disconnect()
        }
    }

    private companion object {
        const val BASE = "https://api.open-meteo.com/v1/forecast?latitude=-32.39&longitude=-59.79" +
            "&timezone=America%2FArgentina%2FCordoba&timeformat=iso8601"
        const val URL_PRINCIPAL = BASE + "&forecast_days=7&temperature_unit=celsius" +
            "&wind_speed_unit=kmh&precipitation_unit=mm" +
            "&current=temperature_2m,relative_humidity_2m,apparent_temperature,is_day," +
            "precipitation,rain,showers,weather_code,pressure_msl,wind_speed_10m," +
            "wind_direction_10m,wind_gusts_10m" +
            "&hourly=temperature_2m,dew_point_2m,precipitation_probability,precipitation," +
            "rain,showers,weather_code,visibility,wind_speed_10m,wind_gusts_10m,uv_index" +
            "&daily=temperature_2m_max,temperature_2m_min,sunrise,sunset,uv_index_max," +
            "precipitation_sum,precipitation_probability_max,weather_code"
        const val URL_MODELOS = BASE + "&forecast_days=2&precipitation_unit=mm&hourly=precipitation" +
            "&models=ecmwf_ifs025,gfs_seamless,icon_seamless,gem_seamless"
    }
}

/** Arma el texto con el mismo formato que el motor Python (lo lee ParserLatest). */
internal object ConstructorTexto {

    private const val SEPARADOR = "━━━━━━━━━━━━━━━━"
    private val DIAS = listOf("Lun", "Mar", "Mié", "Jue", "Vie", "Sáb", "Dom")
    private val PUNTOS = listOf(
        "N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE",
        "S", "SSO", "SO", "OSO", "O", "ONO", "NO", "NNO",
    )
    private val MODELOS = listOf(
        "ecmwf_ifs025" to "ECMWF",
        "gfs_seamless" to "GFS",
        "icon_seamless" to "ICON",
        "gem_seamless" to "GEM",
    )
    private val CODIGOS_TORMENTA = setOf(95, 96, 99)
    private val CODIGOS_CHAPARRON = setOf(80, 81, 82)

    private val CLIMA: Map<Int, Pair<String, String>> = mapOf(
        1 to ("🌤️" to "Mayormente despejado"),
        2 to ("⛅" to "Parcialmente nublado"),
        3 to ("☁️" to "Nublado"),
        45 to ("🌫️" to "Niebla"),
        48 to ("🌫️" to "Niebla con escarcha"),
        51 to ("🌦️" to "Llovizna débil"),
        53 to ("🌦️" to "Llovizna"),
        55 to ("🌧️" to "Llovizna intensa"),
        56 to ("🌧️" to "Llovizna helada"),
        57 to ("🌧️" to "Llovizna helada intensa"),
        61 to ("🌧️" to "Lluvia débil"),
        63 to ("🌧️" to "Lluvia"),
        65 to ("🌧️" to "Lluvia intensa"),
        66 to ("🌧️" to "Lluvia helada"),
        67 to ("🌧️" to "Lluvia helada intensa"),
        71 to ("🌨️" to "Nevada débil"),
        73 to ("🌨️" to "Nevada"),
        75 to ("🌨️" to "Nevada intensa"),
        77 to ("🌨️" to "Granos de nieve"),
        80 to ("🌦️" to "Chaparrones débiles"),
        81 to ("🌧️" to "Chaparrones"),
        82 to ("🌧️" to "Chaparrones fuertes"),
        85 to ("🌨️" to "Chubascos de nieve"),
        86 to ("🌨️" to "Chubascos de nieve fuertes"),
        95 to ("⛈️" to "Tormenta"),
        96 to ("⛈️" to "Tormenta con granizo"),
        99 to ("⛈️" to "Tormenta con granizo fuerte"),
    )

    private class Hora(
        val hora: LocalDateTime,
        val temp: Double?,
        val prob: Double?,
        val prec: Double?,
        val chap: Double?,
        val codigo: Int?,
        val esDia: Boolean,
    )

    // ---------- utilidades ----------

    private fun clima(codigo: Int?, esDia: Boolean): Pair<String, String> {
        if (codigo == null) return "❔" to "Sin datos"
        if (codigo == 0) return if (esDia) "☀️" to "Despejado" else "🌙" to "Despejado"
        if (codigo == 1 && !esDia) return "🌙" to "Mayormente despejado"
        if (codigo == 2 && !esDia) return "☁️" to "Parcialmente nublado"
        return CLIMA[codigo] ?: ("❔" to "Condición desconocida")
    }

    private fun nivelUv(uv: Double): Pair<String, String> = when {
        uv < 3 -> "🟢" to "Bajo"
        uv < 6 -> "🟡" to "Moderado"
        uv < 8 -> "🟠" to "Alto"
        uv < 11 -> "🔴" to "Muy alto"
        else -> "🟣" to "Extremo"
    }

    private fun cardinal(grados: Double?): String? {
        if (grados == null) return null
        val g = ((grados % 360.0) + 360.0) % 360.0
        return PUNTOS[((g / 22.5) + 0.5).toInt() % 16]
    }

    private fun red(x: Double): Int = Math.floor(x + 0.5).toInt()
    private fun grados(x: Double?): String = if (x == null) "s/d" else "${red(x)}°"
    private fun dec(x: Double): String = String.format(Locale.US, "%.1f", x).replace('.', ',')
    private fun dos(n: Int): String = n.toString().padStart(2, '0')
    private fun hh(h: LocalDateTime): String = dos(h.hour)
    private fun hhmm(h: LocalDateTime): String = "${dos(h.hour)}:${dos(h.minute)}"
    private fun ddmm(d: LocalDate): String = "${dos(d.dayOfMonth)}/${dos(d.monthValue)}"
    private fun diaSemana(d: LocalDate): String = DIAS[d.dayOfWeek.value - 1]
    private fun unir(partes: List<String?>, sep: String = " · "): String =
        partes.filterNotNull().joinToString(sep)

    private fun numero(o: JSONObject, clave: String): Double? {
        if (!o.has(clave) || o.isNull(clave)) return null
        val v = o.optDouble(clave, Double.NaN)
        return if (v.isNaN() || v.isInfinite()) null else v
    }

    private fun serie(o: JSONObject, clave: String): JSONArray? = o.optJSONArray(clave)

    private fun valor(a: JSONArray?, i: Int): Double? {
        if (a == null || i < 0 || i >= a.length() || a.isNull(i)) return null
        val v = a.optDouble(i, Double.NaN)
        return if (v.isNaN() || v.isInfinite()) null else v
    }

    private fun etiquetaDia(f: LocalDate, hoy: LocalDate): String = when (f) {
        hoy -> "hoy"
        hoy.plusDays(1) -> "mañana"
        else -> ddmm(f)
    }

    private fun tituloDia(f: LocalDate, hoy: LocalDate): String {
        val base = "${diaSemana(f)} ${ddmm(f)}"
        return when (f) {
            hoy -> "Hoy · $base"
            hoy.plusDays(1) -> "Mañana · $base"
            else -> base
        }
    }

    private fun rangos(horas: List<LocalDateTime>, hoy: LocalDate): String {
        if (horas.isEmpty()) return ""
        val tramos = mutableListOf(mutableListOf(horas[0], horas[0]))
        for (k in 1 until horas.size) {
            val h = horas[k]
            val ultimo = tramos.last()[1]
            if (Duration.between(ultimo, h) == Duration.ofHours(1) &&
                h.toLocalDate() == ultimo.toLocalDate()
            ) {
                tramos.last()[1] = h
            } else {
                tramos.add(mutableListOf(h, h))
            }
        }
        val partes = mutableListOf<String>()
        var previa: String? = null
        for (t in tramos) {
            val etiqueta = etiquetaDia(t[0].toLocalDate(), hoy)
            val rango = if (t[0] == t[1]) "${hh(t[0])}h" else "${hh(t[0])}h–${hh(t[1])}h"
            partes.add(if (etiqueta == previa) rango else "$etiqueta $rango")
            previa = etiqueta
        }
        return partes.joinToString(", ")
    }

    private fun fail(motivo: String): Nothing = throw IOException(motivo)

    // ---------- construcción ----------

    fun construir(crudo: JSONObject, modelos: JSONObject?, ahora: ZonedDateTime): String {
        val cur = crudo.optJSONObject("current") ?: fail("Open-Meteo no trajo datos actuales")
        val hourly = crudo.optJSONObject("hourly") ?: fail("Open-Meteo no trajo datos horarios")
        val daily = crudo.optJSONObject("daily") ?: fail("Open-Meteo no trajo datos diarios")

        val horaDatos = LocalDateTime.parse(cur.getString("time"))
        val edad = Duration.between(horaDatos.atZone(ZONA_NOGOYA), ahora).toMinutes()
        if (edad > 90 || edad < -15) fail("los datos actuales de Open-Meteo no son recientes")
        val temperatura = numero(cur, "temperature_2m") ?: fail("falta la temperatura actual")

        val tiempos = hourly.getJSONArray("time")
        val horas = List(tiempos.length()) { LocalDateTime.parse(tiempos.getString(it)) }
        val n = horas.size
        val tempH = serie(hourly, "temperature_2m")
        val rocioH = serie(hourly, "dew_point_2m")
        val probH = serie(hourly, "precipitation_probability")
        val precH = serie(hourly, "precipitation")
        val chapH = serie(hourly, "showers")
        val codH = serie(hourly, "weather_code")
        val visH = serie(hourly, "visibility")
        val uvH = serie(hourly, "uv_index")

        val tdias = daily.getJSONArray("time")
        val fechas = List(tdias.length()) { LocalDate.parse(tdias.getString(it).substring(0, 10)) }
        val nd = fechas.size
        val amaneceres = serie(daily, "sunrise")
        val atardeceres = serie(daily, "sunset")
        fun solDe(a: JSONArray?, k: Int): LocalDateTime? = try {
            if (a == null || k < 0 || k >= a.length() || a.isNull(k)) null
            else LocalDateTime.parse(a.getString(k))
        } catch (e: Exception) {
            null
        }
        fun esDia(dt: LocalDateTime): Boolean {
            val k = fechas.indexOf(dt.toLocalDate())
            val am = solDe(amaneceres, k)
            val at = solDe(atardeceres, k)
            return if (am != null && at != null) !dt.isBefore(am) && dt.isBefore(at)
            else dt.hour in 6..19
        }
        val maxD = serie(daily, "temperature_2m_max")
        val minD = serie(daily, "temperature_2m_min")
        val precD = serie(daily, "precipitation_sum")
        val probD = serie(daily, "precipitation_probability_max")
        val codD = serie(daily, "weather_code")

        val hoyFecha = ahora.toLocalDate()
        val iHoy = fechas.indexOf(hoyFecha)

        val iDato = horas.indexOf(horaDatos.truncatedTo(ChronoUnit.HOURS))
        if (iDato < 0) fail("el bloque horario actual no está en la respuesta")
        val iAhora = horas.indexOf(ahora.toLocalDateTime().truncatedTo(ChronoUnit.HOURS))
        if (iAhora < 0) fail("la hora actual no está en el pronóstico recibido")

        val esDiaActual = when (cur.optInt("is_day", -1)) {
            1 -> true
            0 -> false
            else -> esDia(horaDatos)
        }
        val proximas = (iAhora + 1 until minOf(iAhora + 25, n)).map { i ->
            Hora(
                hora = horas[i],
                temp = valor(tempH, i),
                prob = valor(probH, i),
                prec = valor(precH, i),
                chap = valor(chapH, i),
                codigo = valor(codH, i)?.toInt(),
                esDia = esDia(horas[i]),
            )
        }
        if (proximas.isEmpty()) fail("no hay horas futuras en el pronóstico")

        val bloques = mutableListOf<List<String>>()

        // Encabezado
        bloques.add(
            listOf(
                "🌦️ *PRONÓSTICO NOGOYÁ EN VIVO*",
                "📅 ${diaSemana(hoyFecha)} ${ddmm(hoyFecha)} · 🕒 ${hhmm(ahora.toLocalDateTime())} hs",
            )
        )

        // Ahora
        val codigoActual = numero(cur, "weather_code")?.toInt()
        val (emoji, texto) = clima(codigoActual, esDiaActual)
        val maxHoy = if (iHoy >= 0) valor(maxD, iHoy) else null
        val minHoy = if (iHoy >= 0) valor(minD, iHoy) else null
        val sens = numero(cur, "apparent_temperature")
        val hum = numero(cur, "relative_humidity_2m")
        val rocio = valor(rocioH, iDato)
        val presion = numero(cur, "pressure_msl")
        val uv = valor(uvH, iDato)
        val visKm = valor(visH, iDato)?.let { it / 1000.0 }
        val vientoKmh = numero(cur, "wind_speed_10m")
        val dirViento = cardinal(numero(cur, "wind_direction_10m"))
        val rafagas = numero(cur, "wind_gusts_10m")

        val maxmin = unir(
            listOf(
                maxHoy?.let { "🔺${grados(it)}" },
                minHoy?.let { "🔻${grados(it)}" },
            ),
            " ",
        )
        val ahoraLineas = mutableListOf("$emoji *AHORA: $texto*")
        ahoraLineas.add(
            unir(
                listOf(
                    "🌡️ *${grados(temperatura)}*",
                    sens?.let { "ST ${grados(it)}" },
                    maxmin.ifEmpty { null },
                )
            )
        )
        ahoraLineas.add(
            unir(listOf(hum?.let { "💧 ${red(it)}%" }, rocio?.let { "🌫️ Rocío ${grados(it)}" }))
        )
        ahoraLineas.add(
            unir(
                listOf(
                    presion?.let { "📊 ${red(it)} hPa" },
                    uv?.let { val nv = nivelUv(it); "${nv.first} UV ${dec(it)} (${nv.second})" },
                )
            )
        )
        val vis = visKm?.let { "👁️ ${if (it >= 10) red(it).toString() else dec(it)} km" }
        val viento = vientoKmh?.let { "💨 ${red(it)} km/h" + (dirViento?.let { d -> " $d" } ?: "") }
        ahoraLineas.add(unir(listOf(vis, viento, rafagas?.let { "🌬️ ráf. ${red(it)}" })))
        bloques.add(ahoraLineas.filter { it.isNotEmpty() })

        // Lluvia
        val probs = proximas.mapNotNull { it.prob }
        val cantidades = proximas.mapNotNull { it.prec }
        val probMax = probs.maxOrNull()
        val total = if (cantidades.isEmpty()) null else cantidades.sum()
        val chaparrones = proximas.filter { (it.chap ?: 0.0) > 0.0 || it.codigo in CODIGOS_CHAPARRON }
        val tormentas = proximas.filter { it.codigo in CODIGOS_TORMENTA }
        if (!(probMax == null && total == null && chaparrones.isEmpty() && tormentas.isEmpty())) {
            val lluvia = mutableListOf("🌧️ *LLUVIA (24 h)*")
            val hayLluvia = (probMax ?: 0.0) > 0.0 || (total ?: 0.0) > 0.0 ||
                chaparrones.isNotEmpty() || tormentas.isNotEmpty()
            if (!hayLluvia) {
                lluvia.add("☀️ Sin lluvia prevista")
            } else {
                lluvia.add(
                    unir(
                        listOf(
                            probMax?.let { "☔ Prob. máx. ${red(it)}%" },
                            total?.let { "💦 ${dec(it)} mm" },
                        )
                    )
                )
                if (chaparrones.isNotEmpty()) {
                    val mm = chaparrones.sumOf { it.chap ?: 0.0 }
                    val detalle = if (mm > 0.0) " (${dec(mm)} mm)" else ""
                    lluvia.add("🌦️ Chaparrones: ${rangos(chaparrones.map { it.hora }, hoyFecha)}$detalle")
                }
                if (tormentas.isNotEmpty()) {
                    lluvia.add("⛈️ Tormentas: ${rangos(tormentas.map { it.hora }, hoyFecha)}")
                }
            }
            bloques.add(lluvia)
        }

        // Modelos
        bloques.add(bloqueModelos(modelos, proximas.map { it.hora }, hoyFecha))

        // Sol
        if (iHoy >= 0) {
            val sol = unir(
                listOf(
                    solDe(amaneceres, iHoy)?.let { "🌅 ${hhmm(it)}" },
                    solDe(atardeceres, iHoy)?.let { "🌇 ${hhmm(it)}" },
                )
            )
            if (sol.isNotEmpty()) bloques.add(listOf(sol))
        }

        // Próximas 24 h
        val filas = mutableListOf("⏱️ *PRÓXIMAS 24 H*")
        for ((fecha, grupo) in proximas.groupBy { it.hora.toLocalDate() }) {
            filas.add("*${tituloDia(fecha, hoyFecha)}*")
            val celdas = grupo.map { h ->
                val e = clima(h.codigo, h.esDia).first
                val p = h.prob?.let { "${red(it)}%" } ?: "–"
                "${hh(h.hora)}h $e${grados(h.temp)} $p"
            }
            celdas.chunked(3).forEach { filas.add(it.joinToString(" · ")) }
        }
        filas.add("_hora · clima · °C · % lluvia_")
        bloques.add(filas)

        // Próximos días
        if (iHoy >= 0) {
            val dias = mutableListOf<String>()
            for (k in iHoy + 1 until minOf(iHoy + 7, nd)) {
                val e = clima(valor(codD, k)?.toInt(), true).first
                val prob = valor(probD, k)
                val mm = valor(precD, k)
                dias.add(
                    unir(
                        listOf(
                            "${diaSemana(fechas[k])} ${ddmm(fechas[k])} $e" +
                                "${grados(valor(maxD, k))}/${grados(valor(minD, k))}",
                            prob?.let { "💧${red(it)}%" },
                            if (mm != null && mm >= 1.0) "${dec(mm)} mm" else null,
                        )
                    )
                )
            }
            if (dias.isNotEmpty()) bloques.add(listOf("📆 *PRÓXIMOS DÍAS*") + dias)
        }

        // Pie con vigencia (3 h)
        val vence = ahora.toLocalDateTime().plusHours(3)
        val sufijo = if (vence.toLocalDate() != hoyFecha) " (${ddmm(vence.toLocalDate())})" else ""
        bloques.add(
            listOf(
                "🔄 Datos ${hhmm(horaDatos)} · ⏳ vigente hasta ${hhmm(vence)}$sufijo",
                "🌐 Fuente: Open-Meteo.com",
            )
        )

        return bloques.filter { it.isNotEmpty() }
            .joinToString("\n$SEPARADOR\n") { it.joinToString("\n") } + "\n"
    }

    private fun bloqueModelos(crudo: JSONObject?, ventana: List<LocalDateTime>, hoy: LocalDate): List<String> {
        if (crudo == null || ventana.isEmpty()) return emptyList()
        val hourly = crudo.optJSONObject("hourly") ?: return emptyList()
        val unidades = crudo.optJSONObject("hourly_units") ?: return emptyList()
        val tiempos = hourly.optJSONArray("time") ?: return emptyList()
        val indice = HashMap<LocalDateTime, Int>()
        for (k in 0 until tiempos.length()) {
            try {
                indice[LocalDateTime.parse(tiempos.getString(k))] = k
            } catch (e: Exception) {
                // hora ilegible: se ignora
            }
        }
        class Res(val nombre: String, val lluvia: List<LocalDateTime>, val total: Double)
        val resultados = mutableListOf<Res>()
        for ((modelo, nombre) in MODELOS) {
            val clave = "precipitation_$modelo"
            val s = hourly.optJSONArray(clave) ?: continue
            if (s.length() != tiempos.length()) continue
            if (unidades.optString(clave) != "mm") continue
            val lluvia = mutableListOf<LocalDateTime>()
            var total = 0.0
            var conDato = 0
            for (h in ventana) {
                val k = indice[h] ?: continue
                val mm = valor(s, k) ?: continue
                if (mm < 0.0 || mm > 500.0) continue
                conDato++
                total += mm
                if (mm >= 0.3) lluvia.add(h)
            }
            if (conDato * 2 >= ventana.size) {
                resultados.add(Res(nombre, lluvia, Math.round(total * 10.0) / 10.0))
            }
        }
        if (resultados.size < 2) return emptyList()
        val mayoria = ventana.filter { h -> resultados.count { h in it.lluvia } * 2 > resultados.size }
        val lineas = mutableListOf("🧪 *MODELOS · lluvia 24 h*")
        var hayLluvia = false
        for (r in resultados) {
            if (r.lluvia.isNotEmpty()) {
                hayLluvia = true
                lineas.add("${r.nombre}: ${rangos(r.lluvia, hoy)} (${dec(r.total)} mm)")
            } else {
                lineas.add("${r.nombre}: sin lluvia")
            }
        }
        when {
            mayoria.isNotEmpty() -> lineas.add("🤝 La mayoría coincide: ${rangos(mayoria, hoy)}")
            hayLluvia -> lineas.add("⚠️ Sin acuerdo entre modelos")
            else -> lineas.add("✅ Todos coinciden: sin lluvia")
        }
        return lineas
    }
}
