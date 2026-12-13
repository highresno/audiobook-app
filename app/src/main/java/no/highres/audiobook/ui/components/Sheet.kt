package no.highres.audiobook.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import no.highres.audiobook.ui.theme.Mark
import no.highres.audiobook.ui.theme.Radius
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme

/** Bottom sheet in the app's style: raised surface, xl top corners, small grab handle, optional title. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(
    onDismiss: () -> Unit,
    title: String? = null,
    dismissible: Boolean = true,
    /** Scrolls its content, so the last action stays reachable with large text. Off for sheets that scroll themselves. */
    scrollable: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    val c = Theme.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
            confirmValueChange = { dismissible || it != SheetValue.Hidden }
        ),
        containerColor = c.surfaceRaised,
        contentColor = c.text,
        shape = RoundedCornerShape(topStart = Radius.xl, topEnd = Radius.xl),
        tonalElevation = 0.dp,
        dragHandle = { GrabHandle(Modifier.padding(vertical = Space.s3)) }
    ) {
        val scroll = if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier
        Column(Modifier.navigationBarsPadding().then(scroll).padding(bottom = Space.s4)) {
            if (title != null) {
                Text(
                    title,
                    style = Theme.type.titleSm,
                    color = c.text,
                    modifier = Modifier.padding(horizontal = Space.s5, vertical = Space.s2)
                )
            }
            content()
        }
    }
}

/** The small bar that says "this can be dragged down": on sheets and on the full player. */
@Composable
fun GrabHandle(modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(width = Mark.handleWidth, height = Mark.handleHeight)
            .background(Theme.colors.borderControl, RoundedCornerShape(Radius.full))
    )
}
