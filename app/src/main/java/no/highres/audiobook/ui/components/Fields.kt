package no.highres.audiobook.ui.components

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import no.highres.audiobook.R
import no.highres.audiobook.ui.theme.IconSize
import no.highres.audiobook.ui.theme.Radius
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

/**
 * The pill-shaped search field. A Clear button shows once something is typed; with [autoFocus] the keyboard
 * opens as soon as the field appears.
 */
@Composable
fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    autoFocus: Boolean = false,
    onSearch: (() -> Unit)? = null
) {
    val focus = remember { FocusRequester() }
    OutlinedTextField(
        query,
        onQueryChange,
        placeholder = { Text(hint) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_search), null, modifier = Modifier.size(IconSize.md)) },
        trailingIcon = if (query.isNotEmpty()) {
            {
                IconAction(
                    R.drawable.ic_x,
                    stringResource(R.string.clear_search),
                    { onQueryChange("") },
                    size = 18.dp,
                    tint = Theme.colors.textMuted
                )
            }
        } else {
            null
        },
        singleLine = true,
        shape = RoundedCornerShape(Radius.full),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch?.invoke() }),
        colors = fieldColors(),
        modifier = modifier.focusRequester(focus)
    )
    if (autoFocus) LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
}
