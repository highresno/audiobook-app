package no.highres.audiobook.ui.components

import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import no.highres.audiobook.ui.theme.Theme

/** Colours for every text field in the app. */
@Composable
fun fieldColors(): TextFieldColors {
    val c = Theme.colors
    return OutlinedTextFieldDefaults.colors(
        focusedBorderColor = c.accent,
        unfocusedBorderColor = c.borderControl,
        focusedLabelColor = c.accent,
        unfocusedLabelColor = c.textMuted,
        cursorColor = c.accent,
        focusedTextColor = c.text,
        unfocusedTextColor = c.text,
        focusedPlaceholderColor = c.textMuted,
        unfocusedPlaceholderColor = c.textMuted
    )
}
