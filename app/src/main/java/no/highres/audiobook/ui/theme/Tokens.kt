package no.highres.audiobook.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Colour tokens. Mirrors docs/prototype/kit/tokens.css with the blue accent preset. */
@Immutable
data class ColorTokens(
    val bg: Color,
    val surface: Color,
    val surfaceRaised: Color,
    val surfaceOverlay: Color,
    val border: Color,
    val borderControl: Color,
    val text: Color,
    val textMuted: Color,
    val accent: Color,
    val accentStrong: Color,
    val onAccent: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    val info: Color,
    val isDark: Boolean,
    /** Black (negative) or white (positive) that Settings' background tone mixed into the surfaces; 0 at default. */
    val toneMix: Float = 0f
)

val DarkColors = ColorTokens(
    bg = Color(0xFF09090B),
    surface = Color(0xFF141417),
    surfaceRaised = Color(0xFF1C1C21),
    surfaceOverlay = Color(0xFF1E1E24),
    border = Color(0xFF26262C),
    borderControl = Color(0xFF6E6E78),
    text = Color(0xFFEDEDF2),
    textMuted = Color(0xFF8E8E9A),
    accent = Color(0xFF8DB8FF),
    accentStrong = Color(0xFF2F6BE0),
    onAccent = Color(0xFFFFFFFF),
    success = Color(0xFF45D48A),
    warning = Color(0xFFF2B84B),
    danger = Color(0xFFFF8F66),
    info = Color(0xFF6CB8F0),
    isDark = true
)

val LightColors = ColorTokens(
    bg = Color(0xFFF1F0F4),
    surface = Color(0xFFFAFAFC),
    surfaceRaised = Color(0xFFFFFFFF),
    surfaceOverlay = Color(0xFFFFFFFF),
    border = Color(0xFFE1E0E8),
    borderControl = Color(0xFF8A8A90),
    text = Color(0xFF1E1D25),
    textMuted = Color(0xFF676673),
    accent = Color(0xFF2563C0),
    accentStrong = Color(0xFF1F55A8),
    onAccent = Color(0xFFFFFFFF),
    success = Color(0xFF00775A),
    warning = Color(0xFF8A5A00),
    danger = Color(0xFFB93C00),
    info = Color(0xFF0B63A8),
    isDark = false
)

object Space {
    val s1 = 4.dp
    val s2 = 8.dp
    val s3 = 12.dp
    val s4 = 16.dp
    val s5 = 20.dp
    val s6 = 24.dp
    val s8 = 32.dp
    val s10 = 40.dp
    val s12 = 48.dp
    val s16 = 64.dp
}

object Radius {
    val sm = 6.dp
    val md = 10.dp
    val lg = 16.dp
    val xl = 22.dp
    val full = 999.dp
}

object Motion {
    const val MICRO = 120
    const val STANDARD = 200
    const val PANEL = 260
    const val SPATIAL = 380
}

/** Icon sizes, one scale for the whole app: inline with small text, with body text, in rows, and on their own. */
object IconSize {
    val xs = 14.dp
    val sm = 16.dp
    val md = 20.dp
    val lg = 24.dp
}

/** Cover sizes, one scale for the whole app, as the prototype draws them. */
object CoverSize {
    /** The mini cover in the player's up-next row. */
    val mini = 44.dp

    /** A cover being edited. */
    val edit = 72.dp

    /** A row in the list view. */
    val row = 84.dp

    /** The narrowest a grid cover gets. */
    val gridMin = 150.dp

    /** A podcast's page. */
    val podcast = 168.dp

    /** A book's page. */
    val book = 200.dp

    /** The player, at most. */
    val playerMax = 360.dp

    /** A cover offered while looking up a book's details. */
    val pick = 112.dp

    /** A podcast in the podcasts list. */
    val list = 64.dp
}

/** Shadow depths. [cover] is the player's floating cover, like the kit's shadow-lg. */
object Elevation {
    val cover = 24.dp
}

/** Line widths, one scale for the whole app: hairline borders, control outlines, and rings and progress lines. */
object LineWidth {
    val hairline = 1.dp
    val control = 1.5.dp
    val bold = 2.dp
}

/** The kit's rf-segmented: the inset around the segments and the gap between them. */
object Segment {
    val inset = 3.dp
    val gap = 2.dp
}

/** A cover drawn from the title when a book has no image: a dark tint and light text, the same in both themes. */
object GeneratedCoverInk {
    val shade = Color(0xFF000000)
    val text = Color(0xEBFFFFFF)
}

/** Small fixed marks: the sheet grab handle and the dot that marks something new. */
object Mark {
    val handleWidth = 36.dp
    val handleHeight = 4.dp
    val dot = 6.dp
}

/** Fixed heights inside sheets and panels. */
object Panel {
    /** The tallest a scrolling list in a sheet gets, so the sheet never covers the whole screen. */
    val listMax = 460.dp

    /** The weekly listening chart. */
    val chart = 120.dp
}

/** Minimum touch target on touch screens. */
val TouchTarget = 48.dp

val LocalColors = staticCompositionLocalOf { DarkColors }
