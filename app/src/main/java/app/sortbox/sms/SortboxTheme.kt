package app.sortbox.sms

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.Dp
import app.sortbox.sms.settings.Settings
import app.sortbox.sms.settings.ThemeMode
import app.sortbox.sms.ui.chrome.AppPalette
import app.sortbox.sms.ui.chrome.BarGlass
import app.sortbox.sms.ui.chrome.LocalBackdrop
import app.sortbox.sms.ui.chrome.LocalBarGlass

/** The app's colours, backdrop and bar glass from the user's settings. Used by every window. */
@Composable
fun SortboxTheme(settings: Settings, content: @Composable () -> Unit) {
    val themeMode by settings.theme.collectAsState()
    val dark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    // SMS Organizer style: a fixed white-and-blue palette rather than wallpaper colours.
    val paletteName by settings.palette.collectAsState()
    val palette = AppPalette.of(paletteName)
    val barTint by settings.barTint.collectAsState()
    val barBlur by settings.barBlur.collectAsState()
    CompositionLocalProvider(
        LocalBackdrop provides palette.backdrop(dark),
        LocalBarGlass provides BarGlass(tint = barTint / 100f, blur = Dp(barBlur.toFloat())),
    ) {
        MaterialTheme(colorScheme = palette.colors(dark), content = content)
    }
}
