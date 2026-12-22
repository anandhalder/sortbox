package app.sortbox.sms.ui.conversation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import app.sortbox.core.ScreenEffect
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** How particles move: confetti falls, balloons and hearts rise, fireworks and reactions burst. */
internal enum class Motion { FALL, RISE, BURST }

/** One run of an effect. [id] makes a repeat of the same effect start over. */
internal data class EffectPlay(
    val glyphs: List<String>,
    val motion: Motion,
    val count: Int,
    val durationMs: Int,
    val glyphSize: Int = 34,
    /** Burst points: three for fireworks, one for a reaction. */
    val centers: Int = 1,
    val id: Long = System.nanoTime(),
) {
    companion object {
        fun of(effect: ScreenEffect) = when (effect) {
            ScreenEffect.CONFETTI -> EffectPlay(emptyList(), Motion.FALL, count = 140, durationMs = 3200)
            ScreenEffect.BALLOONS -> EffectPlay(listOf("🎈"), Motion.RISE, count = 26, durationMs = 3600, glyphSize = 44)
            ScreenEffect.HEARTS -> EffectPlay(listOf("❤️", "💕", "💖"), Motion.RISE, count = 36, durationMs = 3000)
            ScreenEffect.FIREWORKS -> EffectPlay(listOf("✨", "🎆", "🎇", "✨"), Motion.BURST, count = 66, durationMs = 2800, glyphSize = 26, centers = 3)
        }

        /** A big burst of the reaction someone put on your message. */
        fun reaction(emoji: String) = EffectPlay(listOf(emoji), Motion.BURST, count = 26, durationMs = 1900, glyphSize = 40)
    }
}

private class Particle(
    val x: Float,
    val angle: Float,
    val speed: Float,
    val delay: Float,
    val spin: Float,
    val sway: Float,
    val scale: Float,
    val glyph: Int,
    val color: Color,
    val center: Int,
)

private val confettiColors = listOf(
    Color(0xFFF44336), Color(0xFFFFC107), Color(0xFF4CAF50), Color(0xFF2196F3),
    Color(0xFF9C27B0), Color(0xFFFF9800), Color(0xFF00BCD4), Color(0xFFE91E63),
)

/**
 * Plays [play] across the whole screen, then calls [onDone]. Drawn on one Canvas with no
 * input handling, so taps go straight through to the chat underneath.
 */
@Composable
internal fun EffectOverlay(play: EffectPlay, onDone: () -> Unit) {
    val done by rememberUpdatedState(onDone)
    val progress = remember(play.id) { Animatable(0f) }
    LaunchedEffect(play.id) {
        progress.animateTo(1f, tween(play.durationMs, easing = LinearEasing))
        done()
    }
    val particles = remember(play.id) {
        val r = Random(play.id)
        List(play.count) {
            Particle(
                x = r.nextFloat(),
                angle = r.nextFloat() * 2f * PI.toFloat(),
                speed = 0.75f + r.nextFloat() * 0.5f,
                delay = r.nextFloat() * if (play.motion == Motion.BURST) 0.15f else 0.35f,
                spin = (r.nextFloat() - 0.5f) * 900f,
                sway = r.nextFloat() * 2f * PI.toFloat(),
                scale = 0.7f + r.nextFloat() * 0.6f,
                glyph = if (play.glyphs.isEmpty()) 0 else r.nextInt(play.glyphs.size),
                color = confettiColors[r.nextInt(confettiColors.size)],
                center = r.nextInt(3),
            )
        }
    }
    val measurer = rememberTextMeasurer()
    val layouts = remember(play.id) {
        play.glyphs.map { measurer.measure(it, TextStyle(fontSize = play.glyphSize.sp)) }
    }
    Canvas(Modifier.fillMaxSize().testTag("screen_effect")) {
        val p = progress.value
        val w = size.width
        val h = size.height
        // Fireworks go off in three places; a reaction bursts from the middle.
        val centers = if (play.centers > 1) {
            listOf(Offset(w * 0.25f, h * 0.3f), Offset(w * 0.7f, h * 0.22f), Offset(w * 0.5f, h * 0.5f))
        } else {
            listOf(Offset(w / 2f, h * 0.45f))
        }
        for (part in particles) {
            val t = ((p - part.delay) / (1f - part.delay)).coerceIn(0f, 1f)
            if (t <= 0f) continue
            val fade = if (t > 0.8f) (1f - t) / 0.2f else 1f
            val swayPx = sin(t * 6f + part.sway) * 28f * density
            val pos: Offset
            var alpha = fade
            when (play.motion) {
                Motion.FALL -> pos = Offset(part.x * w + swayPx, -40f + t * (h + 80f) * part.speed)
                Motion.RISE -> pos = Offset(part.x * w + swayPx, h + 60f - t * (h + 160f) * part.speed)
                Motion.BURST -> {
                    val c = centers[part.center % centers.size]
                    val reach = kotlin.math.sqrt(t) * minOf(w, h) * 0.42f * part.speed
                    pos = Offset(c.x + cos(part.angle) * reach, c.y + sin(part.angle) * reach + t * t * h * 0.15f)
                    alpha = (1f - t).coerceIn(0f, 1f)
                }
            }
            if (play.glyphs.isEmpty()) {
                val piece = Size(14f * part.scale * density, 7f * part.scale * density)
                rotate(part.spin * t, pivot = pos) {
                    drawRect(part.color.copy(alpha = alpha), topLeft = pos - Offset(piece.width / 2, piece.height / 2), size = piece)
                }
            } else {
                val layout = layouts[part.glyph]
                drawText(
                    layout,
                    topLeft = pos - Offset(layout.size.width / 2f, layout.size.height / 2f),
                    alpha = alpha,
                )
            }
        }
    }
}
