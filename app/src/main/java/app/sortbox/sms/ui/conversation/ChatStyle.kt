package app.sortbox.sms.ui.conversation

import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Bubble colours the user can pick for their own messages. "default" follows the theme. */
val BubbleColors: List<Pair<String, Color>> = listOf(
    "blue" to Color(0xFF2F6FED),
    "green" to Color(0xFF1E9E5A),
    "purple" to Color(0xFF7A4FD6),
    "orange" to Color(0xFFE5722E),
    "pink" to Color(0xFFD8457E),
    "graphite" to Color(0xFF4A4F57),
)

/** Built-in chat backgrounds, drawn rather than shipped as images. */
val Wallpapers: List<Pair<String, String>> = listOf(
    "none" to "None", "dots" to "Dots", "dusk" to "Dusk", "mint" to "Mint", "photo" to "Your photo",
)

/** The fill and text colour for your own bubbles under [name]. */
@Composable
fun outgoingBubble(name: String): Pair<Color, Color> {
    val custom = BubbleColors.firstOrNull { it.first == name }?.second
    return if (custom != null) custom to Color.White
    // Default: solid blue with white text, like iMessage.
    else MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.onPrimary
}

@Composable
fun ChatWallpaper(name: String, photo: String?, modifier: Modifier = Modifier) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    when (name) {
        "dots" -> {
            val dot = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
            Canvas(modifier.fillMaxSize().testTag("bg_dots")) {
                val step = 22.dp.toPx()
                var y = step / 2
                var row = 0
                while (y < size.height) {
                    var x = if (row % 2 == 0) step / 2 else step
                    while (x < size.width) {
                        drawCircle(dot, radius = 1.6.dp.toPx(), center = androidx.compose.ui.geometry.Offset(x, y))
                        x += step
                    }
                    y += step
                    row++
                }
            }
        }
        "dusk" -> Box(
            modifier.fillMaxSize().testTag("bg_dusk").background(
                Brush.verticalGradient(
                    if (dark) listOf(Color(0xFF1B1530), Color(0xFF3A1F3D)) else listOf(Color(0xFFFCE3D9), Color(0xFFE6DDF7)),
                ),
            ),
        )
        "mint" -> Box(
            modifier.fillMaxSize().testTag("bg_mint").background(
                Brush.linearGradient(
                    if (dark) listOf(Color(0xFF0F2A22), Color(0xFF16323A)) else listOf(Color(0xFFDDF5EA), Color(0xFFE3F1F8)),
                ),
            ),
        )
        "photo" -> photo?.let { PhotoWallpaper(Uri.parse(it), modifier) }
        else -> Unit
    }
}

@Composable
private fun PhotoWallpaper(uri: Uri, modifier: Modifier) {
    val context = LocalContext.current
    var bitmap by remember(uri) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(uri) {
        bitmap = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    val options = android.graphics.BitmapFactory.Options().apply { inSampleSize = 2 }
                    android.graphics.BitmapFactory.decodeStream(input, null, options)?.asImageBitmap()
                }
            }.getOrNull()
        }
    }
    bitmap?.let {
        Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier.fillMaxSize(), alpha = 0.55f)
    }
}

private fun Color.luminance(): Float = 0.2126f * red + 0.7152f * green + 0.0722f * blue
