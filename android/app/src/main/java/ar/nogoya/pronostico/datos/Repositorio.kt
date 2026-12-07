package ar.nogoya.pronostico.datos

import java.io.IOException
import java.time.Instant
import java.time.ZonedDateTime

sealed interface Carga {
    /** [aviso] se muestra cuando el resultado NO es la descarga nueva (p. ej. sin conexión). */
    data class Exito(val resultado: ResultadoLatest, val aviso: String? = null) : Carga
    data class Fallo(val mensaje: String) : Carga
}

class Repositorio(
    private val fuente: FuenteTexto,
    private val almacen: Almacen,
    /** Si latest.txt está vencido o falla, se intenta calcular el informe directo desde Open-Meteo. */
    private val respaldo: FuenteTexto? = null,
    private val reloj: () -> ZonedDateTime = { ZonedDateTime.now(ZONA_NOGOYA) },
) {

    /**
     * Descarga latest.txt. Si está vencido (el bot no corrió) o no se puede leer, se pide a
     * Open-Meteo directamente. Solo los pronósticos válidos se guardan. Si todo falla, se recurre
     * a la última copia guardada, siempre con un aviso; la vigencia real la decide la pantalla.
     */
    fun cargar(): Carga {
        var motivo = ""
        var previo: Carga? = null
        try {
            val texto = fuente.descargar()
            when (val resultado = ParserLatest.parsear(texto, reloj())) {
                is ResultadoLatest.Pronostico -> {
                    almacen.guardar(Guardado(texto, Instant.now()))
                    val exito = Carga.Exito(resultado)
                    if (resultado.informe.vigencia(reloj()) == Vigencia.VIGENTE) return exito
                    previo = exito
                    motivo = "El informe de GitHub está vencido."
                }
                is ResultadoLatest.NoDisponible -> {
                    previo = Carga.Exito(resultado)
                    motivo = "GitHub no tiene un pronóstico confiable."
                }
                is ResultadoLatest.Ilegible ->
                    motivo = "El informe descargado no se pudo leer (${resultado.razon})."
            }
        } catch (e: IOException) {
            motivo = "Sin conexión con GitHub (${e.message ?: "error de red"})."
        }

        val propio = desdeRespaldo()
        if (propio != null) return propio
        if (previo != null) return previo
        return desdeGuardado(motivo)
    }

    private fun desdeRespaldo(): Carga? {
        val origen = respaldo ?: return null
        return try {
            val texto = origen.descargar()
            when (val resultado = ParserLatest.parsear(texto, reloj())) {
                is ResultadoLatest.Pronostico -> {
                    almacen.guardar(Guardado(texto, Instant.now()))
                    Carga.Exito(
                        resultado,
                        aviso = "GitHub no tenía un informe nuevo: se calculó ahora con Open-Meteo.",
                    )
                }
                else -> null
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun desdeGuardado(motivo: String): Carga {
        val guardado = almacen.leer() ?: return Carga.Fallo(motivo)
        return when (val resultado = ParserLatest.parsear(guardado.texto, reloj())) {
            is ResultadoLatest.Pronostico ->
                Carga.Exito(resultado, aviso = "$motivo Se muestran los últimos datos guardados.")
            else -> Carga.Fallo(motivo)
        }
    }
}
