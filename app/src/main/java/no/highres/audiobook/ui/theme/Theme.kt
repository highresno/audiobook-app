package no.highres.audiobook.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun AudiobookTheme(
    dark: Boolean = isSystemInDarkTheme(),
    tone: Int = BackgroundTone.DEFAULT,
    content: @Composable () -> Unit
) {
    val c = remember(dark, tone) { (if (dark) DarkColors else LightColors).withTone(tone) }
    val scheme = if (dark) {
        darkColorScheme(
            primary = c.accent,
            onPrimary = c.onAccent,
            background = c.bg,
            onBackground = c.text,
            surface = c.surface,
            onSurface = c.text,
            onSurfaceVariant = c.textMuted,
            outline = c.borderControl,
            outlineVariant = c.border,
            error = c.danger
        )
    } else {
        lightColorScheme(
            primary = c.accent,
            onPrimary = c.onAccent,
            background = c.bg,
            onBackground = c.text,
            surface = c.surface,
            onSurface = c.text,
            onSurfaceVariant = c.textMuted,
            outline = c.borderControl,
            outlineVariant = c.border,
            error = c.danger
        )
    }
    CompositionLocalProvider(LocalColors provides c, LocalType provides TypeTokens()) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

/** Short access to tokens: `Theme.colors.text`, `Theme.type.body`. */
object Theme {
    val colors: ColorTokens
        @Composable @ReadOnlyComposable
        get() = LocalColors.current
    val type: TypeTokens
        @Composable @ReadOnlyComposable
        get() = LocalType.current

    /** Flat surfaces: no Material tonal elevation. */
    val zero: Dp = 0.dp
}
