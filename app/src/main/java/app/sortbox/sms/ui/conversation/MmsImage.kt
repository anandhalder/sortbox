package app.sortbox.sms.ui.conversation

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A picture from an MMS or the photo picker, decoded off the main thread at screen size. */
@Composable
fun MmsImage(uri: Uri, modifier: Modifier = Modifier, maxWidth: Dp = 240.dp) {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(null, uri) {
        value = withContext(Dispatchers.IO) { loadScaled(context, uri, 1080) }
    }
    val shape = RoundedCornerShape(14.dp)
    val image = bitmap
    if (image != null) {
        Image(
            bitmap = image,
            contentDescription = "Picture",
            contentScale = ContentScale.Fit,
            modifier = modifier.widthIn(max = maxWidth).clip(shape),
        )
    } else {
        Box(modifier.size(maxWidth * 0.66f).clip(shape).background(MaterialTheme.colorScheme.surfaceVariant))
    }
}

private fun loadScaled(context: Context, uri: Uri, maxSide: Int): ImageBitmap? = try {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
        null
    } else {
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        }?.asImageBitmap()
    }
} catch (_: Throwable) {
    null
}
