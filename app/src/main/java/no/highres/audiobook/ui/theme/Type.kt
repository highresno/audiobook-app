package no.highres.audiobook.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import no.highres.audiobook.R

val Geist = FontFamily(
    Font(R.font.geist_regular, FontWeight.Normal),
    Font(R.font.geist_medium, FontWeight.Medium),
    Font(R.font.geist_semibold, FontWeight.SemiBold)
)

val GeistMono = FontFamily(
    Font(R.font.geist_mono_regular, FontWeight.Normal),
    Font(R.font.geist_mono_medium, FontWeight.Medium)
)

/** Type scale from tokens.css and the prototype. Tab titles use largeTitle (the prototype's `.hdr h2`). */
@Immutable
data class TypeTokens(
    /** The one big number on a screen (listening this week). Mirrors the prototype's `.big`. */
    val display: TextStyle = TextStyle(
        fontFamily = Geist,
        fontSize = 34.sp,
        lineHeight = 40.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.025).em
    ),
    /** A tab's own title (Library, Podcasts, You): 30/36, as the prototype's large header. */
    val largeTitle: TextStyle = TextStyle(
        fontFamily = Geist,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.02).em
    ),
    /** Titles of pages opened from a tab (a book, Settings). */
    val titleLg: TextStyle = TextStyle(
        fontFamily = Geist,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.01).em
    ),
    val titleMd: TextStyle = TextStyle(
        fontFamily = Geist,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.SemiBold
    ),
    val titleSm: TextStyle = TextStyle(
        fontFamily = Geist,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold
    ),
    val body: TextStyle = TextStyle(fontFamily = Geist, fontSize = 14.sp, lineHeight = 20.sp),
    val bodyStrong: TextStyle = TextStyle(
        fontFamily = Geist,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Medium
    ),
    val small: TextStyle = TextStyle(fontFamily = Geist, fontSize = 13.sp, lineHeight = 18.sp),
    val label: TextStyle = TextStyle(
        fontFamily = Geist,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium
    ),
    val caption: TextStyle = TextStyle(fontFamily = Geist, fontSize = 12.sp, lineHeight = 16.sp),
    val mono: TextStyle = TextStyle(fontFamily = GeistMono, fontSize = 13.sp, lineHeight = 20.sp)
)

val LocalType = staticCompositionLocalOf { TypeTokens() }
