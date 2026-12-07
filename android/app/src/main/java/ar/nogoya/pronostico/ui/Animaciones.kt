package ar.nogoya.pronostico.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/** Qué animaciones están activas (se arma en la pantalla según los ajustes). */
data class AjustesAnimacion(
    val lluvia: Boolean = false,
    val fondo: Boolean = false,
    val iconos: Boolean = false,
    val entrada: Boolean = false,
)

val LocalAnimaciones = compositionLocalOf { AjustesAnimacion() }

/** Valor que sube de 0 a 1 una y otra vez. Se lee dentro de Canvas/graphicsLayer: no recompone. */
@Composable
fun rememberFase(duracionMs: Int): State<Float> {
    val transicion = rememberInfiniteTransition(label = "fase")
    return transicion.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(animation = tween(duracionMs, easing = LinearEasing)),
        label = "fase",
    )
}

/** Aparece desde abajo con fundido; [indice] escalona la entrada de cada elemento. */
@Composable
fun Modifier.entrada(indice: Int): Modifier {
    val activa = LocalAnimaciones.current.entrada
    val progreso = remember { Animatable(if (activa) 0f else 1f) }
    LaunchedEffect(activa) {
        if (!activa) {
            progreso.snapTo(1f)
        } else if (progreso.value < 1f) {
            delay(indice.coerceAtMost(8) * 70L)
            progreso.animateTo(1f, tween(500, easing = FastOutSlowInEasing))
        }
    }
    return this.graphicsLayer {
        alpha = progreso.value
        translationY = (1f - progreso.value) * 36.dp.toPx()
    }
}

private class Gota(val x: Float, val desfase: Float, val vel: Int, val largo: Float, val alfa: Float)

/** Lluvia cayendo sobre toda la pantalla (con rayos si es tormenta). */
@Composable
fun CapaLluvia(tormenta: Boolean, modifier: Modifier = Modifier) {
    val fase = rememberFase(1500)
    val faseRayo = rememberFase(5000)
    val gotas = remember {
        val r = Random(11)
        List(90) {
            Gota(
                x = r.nextFloat(),
                desfase = r.nextFloat(),
                vel = 1 + r.nextInt(3),
                largo = 16f + r.nextFloat() * 26f,
                alfa = 0.25f + r.nextFloat() * 0.4f,
            )
        }
    }
    Canvas(modifier.fillMaxSize()) {
        val f = fase.value
        val cantidad = if (tormenta) gotas.size else (gotas.size * 0.65f).toInt()
        val inclinacion = if (tormenta) 0.35f else 0.2f
        for (i in 0 until cantidad) {
            val g = gotas[i]
            val p = (f * g.vel + g.desfase) % 1f
            val y = p * (size.height + 80f) - 40f
            val x = g.x * size.width - p * 30f
            drawLine(
                color = Color(0xFFBFE0FF).copy(alpha = g.alfa),
                start = Offset(x, y),
                end = Offset(x - g.largo * inclinacion, y + g.largo),
                strokeWidth = 2.5f,
                cap = StrokeCap.Round,
            )
        }
        if (tormenta) {
            val q = faseRayo.value
            val destello = when {
                q in 0.62f..0.645f -> 0.22f
                q in 0.68f..0.70f -> 0.14f
                else -> 0f
            }
            if (destello > 0f) drawRect(Color(0xFFE8F0FF).copy(alpha = destello))
        }
    }
}

private class Nube(val inicio: Float, val y: Float, val escala: Float, val vel: Int)
private class Estrella(val x: Float, val y: Float, val desfase: Float, val vel: Int, val radio: Float)

/** Fondo vivo: nubes que pasan, sol que respira o estrellas que titilan. */
@Composable
fun FondoAnimado(ambiente: Ambiente, modifier: Modifier = Modifier) {
    val lenta = rememberFase(60_000)
    val brillo = rememberFase(4_000)
    val nubes = remember {
        listOf(
            Nube(0.05f, 0.10f, 1.2f, 1),
            Nube(0.40f, 0.28f, 0.9f, 2),
            Nube(0.70f, 0.50f, 1.4f, 1),
            Nube(0.20f, 0.72f, 1.0f, 3),
        )
    }
    val estrellas = remember {
        val r = Random(5)
        List(45) {
            Estrella(r.nextFloat(), r.nextFloat() * 0.7f, r.nextFloat(), 1 + r.nextInt(3), 1.2f + r.nextFloat() * 2f)
        }
    }
    Canvas(modifier.fillMaxSize()) {
        val ancho = size.width
        val alto = size.height
        val t = brillo.value
        when (ambiente) {
            Ambiente.NOCHE -> {
                estrellas.forEach { e ->
                    val parpadeo = abs(sin(((t * e.vel + e.desfase) % 1f) * PI.toFloat()))
                    drawCircle(
                        color = Color.White.copy(alpha = 0.15f + 0.6f * parpadeo),
                        radius = e.radio,
                        center = Offset(e.x * ancho, e.y * alto),
                    )
                }
            }
            Ambiente.DIA -> {
                val pulso = 1f + 0.08f * sin(t * 2f * PI.toFloat())
                val centro = Offset(ancho * 0.85f, alto * 0.08f)
                val radio = ancho * 0.55f * pulso
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x66FFD54F), Color.Transparent),
                        center = centro,
                        radius = radio,
                    ),
                    radius = radio,
                    center = centro,
                )
            }
            else -> Unit
        }
        val hayNubes = ambiente != Ambiente.NOCHE && ambiente != Ambiente.DIA
        val alfaNube = when (ambiente) {
            Ambiente.TORMENTA -> 0.14f
            Ambiente.LLUVIA -> 0.11f
            Ambiente.NIEBLA -> 0.10f
            else -> 0.08f
        }
        if (hayNubes || ambiente == Ambiente.DIA) {
            val cuantas = if (ambiente == Ambiente.DIA) 2 else nubes.size
            for (i in 0 until cuantas) {
                val n = nubes[i]
                val u = 38.dp.toPx() * n.escala
                val recorrido = ancho + u * 6f
                val x = ((lenta.value * n.vel + n.inicio) % 1f) * recorrido - u * 3f
                val y = n.y * alto
                val color = Color.White.copy(alpha = if (ambiente == Ambiente.DIA) 0.06f else alfaNube)
                drawCircle(color, u * 0.9f, Offset(x, y))
                drawCircle(color, u * 1.2f, Offset(x + u * 1.1f, y - u * 0.4f))
                drawCircle(color, u * 1.0f, Offset(x + u * 2.2f, y - u * 0.1f))
                drawCircle(color, u * 0.8f, Offset(x + u * 3.1f, y + u * 0.1f))
            }
        }
    }
}

/** Emoji del clima con movimiento propio: nubes que flotan, sol que oscila, lluvia que cae. */
@Composable
fun EmojiAnimado(
    emoji: String,
    tamano: TextUnit,
    fase: State<Float>,
    modifier: Modifier = Modifier,
    desfase: Float = 0f,
) {
    val animado = LocalAnimaciones.current.iconos
    if (!animado) {
        Text(emoji, fontSize = tamano, modifier = modifier)
        return
    }
    val ambiente = ambienteDe(emoji)
    val llueve = ambiente == Ambiente.LLUVIA || ambiente == Ambiente.TORMENTA
    val lado = with(LocalDensity.current) { tamano.toDp() } * 1.3f
    Box(modifier.size(lado), contentAlignment = Alignment.Center) {
        Text(
            emoji,
            fontSize = tamano,
            modifier = Modifier.graphicsLayer {
                val a = ((fase.value + desfase) % 1f) * 2f * PI.toFloat()
                when (ambiente) {
                    Ambiente.DIA -> {
                        if (emoji.contains("☀")) {
                            rotationZ = sin(a) * 12f
                            val s = 1f + 0.06f * sin(a * 2f)
                            scaleX = s
                            scaleY = s
                        } else {
                            translationX = sin(a) * 4.dp.toPx()
                        }
                    }
                    Ambiente.NOCHE -> {
                        val s = 1f + 0.05f * sin(a)
                        scaleX = s
                        scaleY = s
                    }
                    Ambiente.LLUVIA, Ambiente.TORMENTA -> {
                        translationY = sin(a) * 2.dp.toPx()
                    }
                    else -> {
                        translationX = sin(a) * 4.dp.toPx()
                    }
                }
            },
        )
        if (llueve) {
            Canvas(Modifier.matchParentSize()) {
                val f = fase.value
                val w = size.width
                val h = size.height
                if (ambiente == Ambiente.TORMENTA) {
                    val q = (f * 2f + desfase) % 1f
                    if (q in 0.80f..0.85f) {
                        drawCircle(Color(0xFFFFF59D).copy(alpha = 0.35f), w * 0.5f, Offset(w / 2f, h / 2f))
                    }
                }
                for (i in 0 until 6) {
                    val p = (f * (2 + i % 2) + i * 0.17f + desfase) % 1f
                    val x = w * (0.22f + 0.11f * i)
                    val y = h * (0.58f + 0.42f * p)
                    drawLine(
                        color = Color(0xFF8FC8FF).copy(alpha = 1f - p),
                        start = Offset(x, y),
                        end = Offset(x - 2.dp.toPx(), y + h * 0.12f),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
    }
}
