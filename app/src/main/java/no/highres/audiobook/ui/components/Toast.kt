package no.highres.audiobook.ui.components

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import no.highres.audiobook.R
import no.highres.audiobook.ui.theme.IconSize
import no.highres.audiobook.ui.theme.LineWidth
import no.highres.audiobook.ui.theme.Motion
import no.highres.audiobook.ui.theme.Radius
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme

/** What a toast offers besides Undo, such as "Add note". */
class ToastAction(
    @param:StringRes val label: Int,
    /** Runs in the app's scope, so it finishes even if the screen goes away. */
    val run: suspend () -> Unit
)

/** A short note at the bottom of the screen, with Undo when the action can be taken back. */
class Toast(
    @param:StringRes val title: Int,
    val text: String? = null,
    @param:DrawableRes val icon: Int = R.drawable.ic_circle_check,
    /** Puts things back as they were. */
    undo: (suspend () -> Unit)? = null,
    /** Shown inside the open sheet it came from, which would otherwise cover it. */
    val inSheet: Boolean = false,
    /** The toast's one button: Undo unless something else is given. */
    val action: ToastAction? = undo?.let { ToastAction(R.string.undo, it) }
)

/** Holds the one toast showing now. A new toast replaces the old one, as in the prototype. */
class Toaster(private val scope: CoroutineScope) {
    private val _current = MutableStateFlow<Toast?>(null)
    val current: StateFlow<Toast?> = _current.asStateFlow()

    fun show(toast: Toast) {
        _current.value = toast
    }

    fun dismiss(toast: Toast) {
        _current.compareAndSet(toast, null)
    }

    fun act(toast: Toast) {
        dismiss(toast)
        val action = toast.action ?: return
        scope.launch { action.run() }
    }
}

/**
 * Shows [toaster]'s toast as a quiet pill, the prototype's toast, and hides it after a few seconds. The screen's
 * host shows toasts from the screen; a sheet's host ([inSheet]) shows the ones from inside that sheet.
 */
@Composable
fun ToastHost(
    toaster: Toaster,
    modifier: Modifier = Modifier,
    inSheet: Boolean = false,
    /** For a sheet that others open on top of and return to: it shows their toasts too. */
    everyToast: Boolean = false
) {
    val toast by toaster.current.collectAsState()
    val shown = toast?.takeIf { everyToast || it.inSheet == inSheet }
    // Someone who asked Android for more time to act (Accessibility > Time to take action) gets it here too.
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(shown) {
        if (shown != null) {
            val base = if (shown.action != null) ACTION_SHOWN_MS else SHOWN_MS
            val wait = accessibility?.calculateRecommendedTimeoutMillis(
                base,
                containsIcons = true,
                containsText = true,
                containsControls = shown.action != null
            ) ?: base
            delay(wait)
            toaster.dismiss(shown)
        }
    }
    // The last toast stays drawn while it fades out.
    val kept = remember { mutableStateOf<Toast?>(null) }
    if (shown != null) kept.value = shown
    val last = kept.value ?: return
    AnimatedVisibility(
        visible = shown != null,
        enter = slideInVertically(tween(Motion.STANDARD)) { it / 2 } + fadeIn(tween(Motion.STANDARD)),
        exit = fadeOut(tween(Motion.MICRO)),
        modifier = modifier
    ) {
        ToastPill(last, onAction = { toaster.act(last) })
    }
}

@Composable
private fun ToastPill(toast: Toast, onAction: () -> Unit) {
    val c = Theme.colors
    val shape = RoundedCornerShape(Radius.full)
    Row(
        Modifier
            .widthIn(max = 420.dp)
            .background(c.surfaceOverlay, shape)
            .border(LineWidth.hairline, c.border, shape)
            .padding(start = Space.s4, end = if (toast.action != null) Space.s1 else Space.s4)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s2)
    ) {
        Icon(painterResource(toast.icon), null, tint = c.textMuted, modifier = Modifier.size(IconSize.sm))
        Text(
            listOfNotNull(stringResource(toast.title), toast.text).joinToString(" · "),
            style = Theme.type.small,
            color = c.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false).padding(vertical = Space.s3)
        )
        toast.action?.let { TextAction(stringResource(it.label), onAction) }
    }
}

private const val SHOWN_MS = 3_000L

/** Long enough to find the button; TalkBack users get the same time. */
private const val ACTION_SHOWN_MS = 5_000L
