package app.sortbox.sms.ui.chrome

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.remember
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * The app's look, modelled on Microsoft SMS Organizer: white surfaces, one blue accent,
 * flat bars, coloured letter avatars, and plain cards with a thin outline.
 */

/** Light and dark colour schemes built around the Organizer blue. */
fun organizerColors(dark: Boolean): ColorScheme = if (dark) {
    darkColorScheme(
        primary = Color(0xFF8AB4F8),
        onPrimary = Color(0xFF062E6F),
        primaryContainer = Color(0xFF1C3A63),
        onPrimaryContainer = Color(0xFFD6E3FF),
        secondary = Color(0xFF9AA0A6),
        secondaryContainer = Color(0xFF26313F),
        onSecondaryContainer = Color(0xFFD6E3FF),
        tertiary = Color(0xFF81C995),
        tertiaryContainer = Color(0xFF1E3A2A),
        background = Color(0xFF121316),
        surface = Color(0xFF121316),
        surfaceVariant = Color(0xFF2A2C30),
        onSurfaceVariant = Color(0xFFBDC1C6),
        outlineVariant = Color(0xFF34373C),
        surfaceContainerLowest = Color(0xFF0D0E10),
        surfaceContainerLow = Color(0xFF17181B),
        surfaceContainer = Color(0xFF1B1C1F),
        surfaceContainerHigh = Color(0xFF222326),
        surfaceContainerHighest = Color(0xFF2A2C30),
    )
} else {
    lightColorScheme(
        primary = Color(0xFF1A73E8),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFE8F0FE),
        onPrimaryContainer = Color(0xFF0B3C8C),
        secondary = Color(0xFF5F6368),
        secondaryContainer = Color(0xFFE8F0FE),
        onSecondaryContainer = Color(0xFF0B3C8C),
        tertiary = Color(0xFF188038),
        tertiaryContainer = Color(0xFFE6F4EA),
        background = Color.White,
        surface = Color.White,
        surfaceVariant = Color(0xFFF1F3F4),
        onSurfaceVariant = Color(0xFF5F6368),
        outlineVariant = Color(0xFFE3E5E8),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFF8F9FA),
        surfaceContainer = Color(0xFFF5F6F8),
        surfaceContainerHigh = Color.White,
        surfaceContainerHighest = Color(0xFFF1F3F4),
    )
}

/**
 * Colour themes. Each pairs an accent with a backdrop behind every screen: a base tone with
 * three large, soft colour glows. The glows are what the frosted header, footer, cards and
 * bubbles blur, so the glass effect reads clearly. CLASSIC is the flat white-and-blue look.
 */
enum class AppPalette(
    val label: String,
    val accent: Color,
    val darkAccent: Color,
    val lightBase: Color,
    val darkBase: Color,
    val lightGlows: List<Color>,
    val darkGlows: List<Color>,
) {
    CLASSIC("Classic", Color(0xFF1A73E8), Color(0xFF8AB4F8), Color.White, Color(0xFF121316), emptyList(), emptyList()),
    FROST("Frost", Color(0xFF3B6EA5), Color(0xFF9AB4D6), Color(0xFFF6F7F9), Color(0xFF101216),
        listOf(Color(0xFFC9D9EC), Color(0xFFDAD5E8), Color(0xFFCAE0D6)),
        listOf(Color(0xFF223047), Color(0xFF2B253D), Color(0xFF1E322E))),
    OCEAN("Ocean", Color(0xFF2F6999), Color(0xFF8EB6DA), Color(0xFFF3F6F9), Color(0xFF0D131A),
        listOf(Color(0xFFBDD4EA), Color(0xFFC2DDE0), Color(0xFFC9D6EC)),
        listOf(Color(0xFF1B354E), Color(0xFF19383E), Color(0xFF1F2B47))),
    AURORA("Aurora", Color(0xFF2E766E), Color(0xFF86C4BC), Color(0xFFF4F8F7), Color(0xFF0D1415),
        listOf(Color(0xFFBCE0D7), Color(0xFFC5D5EA), Color(0xFFD7CBEA)),
        listOf(Color(0xFF1B3C38), Color(0xFF1F2F4F), Color(0xFF332645))),
    SUNSET("Sunset", Color(0xFFB56642), Color(0xFFDDA58C), Color(0xFFF9F5F2), Color(0xFF161110),
        listOf(Color(0xFFEBD2C2), Color(0xFFEACCD5), Color(0xFFEBDEC4)),
        listOf(Color(0xFF422820), Color(0xFF3E2230), Color(0xFF3D311E))),
    FOREST("Forest", Color(0xFF3C734B), Color(0xFF97C2A2), Color(0xFFF3F7F4), Color(0xFF0E1410),
        listOf(Color(0xFFC3DDC9), Color(0xFFD6E2C4), Color(0xFFBFDCD8)),
        listOf(Color(0xFF1E3829), Color(0xFF2E3820), Color(0xFF1B3533))),
    LAVENDER("Lavender", Color(0xFF6B5A9E), Color(0xFFB7A8DB), Color(0xFFF6F4F9), Color(0xFF121018),
        listOf(Color(0xFFD5CCE8), Color(0xFFC7D3EA), Color(0xFFE5CFE2)),
        listOf(Color(0xFF2E2647), Color(0xFF202E47), Color(0xFF3A243A))),
    ROSE("Rose", Color(0xFFA04B6B), Color(0xFFD79CB2), Color(0xFFF9F4F6), Color(0xFF161013),
        listOf(Color(0xFFE8CDD5), Color(0xFFEAD4C7), Color(0xFFDDCBE8)),
        listOf(Color(0xFF40222F), Color(0xFF3D2B22), Color(0xFF31243D))),
    ;

    fun colors(dark: Boolean): ColorScheme {
        val base = organizerColors(dark)
        if (this == CLASSIC) return base
        val primary = if (dark) darkAccent else accent
        val surface = if (dark) darkBase else lightBase
        fun mix(alpha: Float) = primary.copy(alpha = alpha).compositeOver(surface)
        return base.copy(
            primary = primary,
            onPrimary = if (dark) Color(0xFF111318) else Color.White,
            primaryContainer = mix(if (dark) 0.22f else 0.12f),
            onPrimaryContainer = if (dark) Color.White else primary.copy(alpha = 0.85f).compositeOver(Color.Black),
            secondaryContainer = mix(0.09f),
            background = surface,
            surface = surface,
            surfaceVariant = mix(0.06f),
            outlineVariant = mix(if (dark) 0.18f else 0.13f),
            surfaceContainerLowest = surface,
            surfaceContainerLow = mix(0.02f),
            surfaceContainer = mix(0.04f),
            surfaceContainerHigh = mix(0.06f),
            surfaceContainerHighest = mix(0.08f),
        )
    }

    /** The glowing backdrop, or null for a flat background. */
    fun backdrop(dark: Boolean): Backdrop? = (if (dark) darkGlows else lightGlows).takeIf { it.isNotEmpty() }
        ?.let { Backdrop(if (dark) darkBase else lightBase, it, dark) }

    companion object {
        fun of(name: String) = entries.firstOrNull { it.name == name } ?: FROST
    }
}

/** A base tone with three soft glows: top-left, right, bottom-left. */
class Backdrop(val base: Color, val glows: List<Color>, val dark: Boolean)

/** Paints a [Backdrop] filling the whole node. */
fun Modifier.backdrop(b: Backdrop): Modifier = drawBehind {
    drawRect(b.base)
    val strength = if (b.dark) 0.38f else 0.30f
    val spots = listOf(Offset(0.05f, 0.08f) to 0.95f, Offset(1.0f, 0.48f) to 0.85f, Offset(0.1f, 0.98f) to 0.95f)
    b.glows.zip(spots).forEach { (c, spot) ->
        val center = Offset(size.width * spot.first.x, size.height * spot.first.y)
        val radius = size.width * spot.second
        drawCircle(
            Brush.radialGradient(listOf(c.copy(alpha = strength), c.copy(alpha = 0f)), center = center, radius = radius),
            radius = radius,
            center = center,
        )
    }
}

/** The current theme's backdrop; provided at the app root. Null means the flat Classic look. */
val LocalBackdrop = androidx.compose.runtime.staticCompositionLocalOf<Backdrop?> { null }

/** How see-through the header and footer are: [tint] 0 (clear) to 1 (solid), and the blur radius. */
data class BarGlass(val tint: Float = 0.25f, val blur: Dp = 40.dp)

/** The user's header and footer glass; provided at the app root from Settings. */
val LocalBarGlass = androidx.compose.runtime.compositionLocalOf { BarGlass() }

/** True when a glowing theme is on, so surfaces turn see-through. */
val isGlass: Boolean
    @Composable get() = LocalBackdrop.current != null

/** A see-through fill for cards, bubbles and fields over a glowing theme; solid otherwise. */
@Composable
fun glassFill(solid: Color, alpha: Float = 0.55f): Color =
    if (isGlass) MaterialTheme.colorScheme.surface.copy(alpha = alpha) else solid

/** The bright rim that makes glass read as glass. */
@Composable
fun glassRim(): Color {
    val b = LocalBackdrop.current ?: return MaterialTheme.colorScheme.outlineVariant
    return if (b.dark) Color.White.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.7f)
}

/** Row of theme swatches, used in Settings and the inbox's theme picker. */
@Composable
fun ThemePicker(selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val current = AppPalette.of(selected)
    androidx.compose.foundation.layout.Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
    ) {
        AppPalette.entries.forEach { p ->
            val chosen = p == current
            val accent = if (dark) p.darkAccent else p.accent
            val shape = RoundedCornerShape(16.dp)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.clickable { onSelect(p.name) }.testTag("palette_${p.name}"),
            ) {
                val bd = p.backdrop(dark)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(width = 56.dp, height = 72.dp)
                        .clip(shape)
                        .then(if (bd != null) Modifier.backdrop(bd) else Modifier.background(if (dark) p.darkBase else p.lightBase))
                        .border(if (chosen) 2.5.dp else 1.dp, if (chosen) accent else MaterialTheme.colorScheme.outlineVariant, shape),
                ) {
                    Box(Modifier.size(20.dp).clip(CircleShape).background(accent))
                }
                Text(
                    p.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (chosen) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

/**
 * Scaffold with iOS-style blurred bars: the content runs full height underneath the header and
 * footer, which show it frosted through. Content gets the bars' height as padding, so lists
 * should use it as `contentPadding` to scroll under the bars.
 */
@Composable
fun AppScaffold(
    modifier: Modifier = Modifier,
    topBar: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val hazeState = rememberHazeState()
    val style = barBlurStyle()
    val divider = if (isGlass) glassRim() else MaterialTheme.colorScheme.outlineVariant
    Scaffold(
        modifier = modifier,
        topBar = {
            Box(Modifier.hazeBlur(HazeInput.Sources(hazeState), style).drawBehind {
                // Hairline under the header, drawn here so every screen gets it.
                drawRect(divider, topLeft = Offset(0f, size.height - 1f), size = Size(size.width, 1f))
            }) { topBar() }
        },
        bottomBar = { Box(Modifier.hazeBlur(HazeInput.Sources(hazeState), style)) { bottomBar() } },
        floatingActionButton = floatingActionButton,
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        val backdrop = LocalBackdrop.current
        val fill = if (backdrop != null) Modifier.backdrop(backdrop) else Modifier.background(MaterialTheme.colorScheme.background)
        Box(Modifier.fillMaxSize().then(fill).hazeSource(hazeState)) {
            content(padding)
        }
    }
}

/**
 * Frosted bar fill: strong blur with a mostly opaque tint so titles stay crisp. Android 11 and
 * older can't blur, so they get a near-solid fill instead. Remembered: haze compares by identity.
 */
@Composable
private fun barBlurStyle(): HazeBlurStyle {
    val surface = MaterialTheme.colorScheme.surface
    // Over a glowing theme the bars are mostly clear frost, so colour and content glow through;
    // a touch of grain stops the blur looking plasticky, like iOS materials.
    val tinted = LocalBackdrop.current != null
    val glass = LocalBarGlass.current
    return remember(surface, tinted, glass) {
        HazeBlurStyle {
            blurRadius(glass.blur)
            noiseFactor(if (tinted) 0.06f else 0.03f)
            backgroundColor(surface)
            colorEffects(listOf(HazeColorEffect.tint(surface.copy(alpha = glass.tint))))
            // No blur on Android 11 and older, so keep enough tint for the titles to stay readable.
            fallbackColorEffect(HazeColorEffect.tint(surface.copy(alpha = maxOf(glass.tint, 0.85f))))
        }
    }
}

/** Flat white top bar, the same colour while scrolling. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppTopAppBar(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
) {
    // Transparent: AppScaffold draws the blurred header behind it.
    TopAppBar(
        title = title,
        modifier = modifier,
        navigationIcon = navigationIcon,
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = Color.Transparent,
            scrolledContainerColor = Color.Transparent,
        ),
    )
}

/** Flat bottom bar with a hairline on top. */
@Composable
fun AppNavigationBar(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    Column(modifier) {
        HorizontalDivider(color = if (isGlass) glassRim() else MaterialTheme.colorScheme.outlineVariant)
        NavigationBar(containerColor = Color.Transparent, tonalElevation = 0.dp, content = content)
    }
}

/**
 * A white card with a thin outline. An [accent] draws a coloured strip down the left edge,
 * the way Organizer marks bills, trips and deliveries.
 */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    accent: Color? = null,
    shape: Shape = RoundedCornerShape(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    // Over a glowing theme cards are frosted panes with a bright rim.
    val colors = CardDefaults.cardColors(containerColor = glassFill(MaterialTheme.colorScheme.surfaceContainerLowest, 0.5f))
    val border = BorderStroke(1.dp, glassRim())
    val strip = if (accent == null) Modifier else Modifier.drawBehind {
        drawRect(accent, size = Size(4.dp.toPx(), size.height))
    }
    if (onClick != null) {
        Card(onClick = onClick, modifier = modifier, shape = shape, colors = colors, border = border) {
            Column(strip, content = content)
        }
    } else {
        Card(modifier = modifier, shape = shape, colors = colors, border = border) {
            Column(strip, content = content)
        }
    }
}

@Composable
fun AppAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        modifier = modifier,
        dismissButton = dismissButton,
        title = title,
        text = text,
        shape = RoundedCornerShape(24.dp),
        containerColor = glassFill(MaterialTheme.colorScheme.surfaceContainerHigh, 0.9f),
        tonalElevation = 0.dp,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppDatePickerDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: @Composable (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    DatePickerDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        dismissButton = dismissButton,
        shape = RoundedCornerShape(20.dp),
        tonalElevation = 0.dp,
        content = content,
    )
}

@Composable
fun AppDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset(0.dp, 0.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        offset = offset,
        shape = RoundedCornerShape(14.dp),
        containerColor = glassFill(MaterialTheme.colorScheme.surfaceContainerHigh, 0.92f),
        border = if (isGlass) BorderStroke(1.dp, glassRim()) else null,
        tonalElevation = 0.dp,
        shadowElevation = 6.dp,
        content = content,
    )
}

private val AvatarColors = listOf(
    Color(0xFF1A73E8), Color(0xFF188038), Color(0xFFD93025), Color(0xFFE37400),
    Color(0xFF9334E6), Color(0xFF007B83), Color(0xFFC5221F), Color(0xFF3949AB),
)

/**
 * A coloured circle with the first letter of [name], as in Organizer's inbox. Business
 * senders get a rounded square so they stand apart from people.
 */
@Composable
fun Avatar(name: String, modifier: Modifier = Modifier, business: Boolean = false, size: Dp = 44.dp) {
    // Saved names show their first letter; bare numbers get a person outline instead of a digit.
    val letter = name.firstOrNull { it.isLetter() }?.takeIf { name.trimStart().first().isLetter() }?.uppercaseChar()?.toString()
    val color = AvatarColors[(name.lowercase().hashCode() and Int.MAX_VALUE) % AvatarColors.size]
    Box(
        modifier.size(size).clip(if (business) RoundedCornerShape(size / 4) else CircleShape).background(color),
        contentAlignment = Alignment.Center,
    ) {
        if (letter != null) {
            Text(letter, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = (size.value * 0.42f).sp)
        } else {
            Canvas(Modifier.size(size * 0.55f)) {
                val w = this.size.width
                drawCircle(Color.White, radius = w * 0.22f, center = Offset(w / 2, w * 0.3f))
                drawArc(
                    Color.White, startAngle = 180f, sweepAngle = 180f, useCenter = true,
                    topLeft = Offset(w * 0.12f, w * 0.62f), size = Size(w * 0.76f, w * 0.7f),
                )
            }
        }
    }
}
