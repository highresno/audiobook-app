package no.highres.audiobook.ui.player

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import no.highres.audiobook.AppContainer
import no.highres.audiobook.PlayerRequest
import no.highres.audiobook.R
import no.highres.audiobook.player.NowPlaying
import no.highres.audiobook.player.PlayableItem
import no.highres.audiobook.player.SleepTimerMode
import no.highres.audiobook.player.chapterAt
import no.highres.audiobook.ui.LocalContainer
import no.highres.audiobook.ui.book.EditBookSheet
import no.highres.audiobook.ui.components.CoverImage
import no.highres.audiobook.ui.components.IconAction
import no.highres.audiobook.ui.components.PlayButton
import no.highres.audiobook.ui.components.ProgressLine
import no.highres.audiobook.ui.components.RoundTextButton
import no.highres.audiobook.ui.components.SliderLook
import no.highres.audiobook.ui.components.ThinSlider
import no.highres.audiobook.ui.components.Toast
import no.highres.audiobook.ui.components.ToastAction
import no.highres.audiobook.ui.components.generatedCoverTint
import no.highres.audiobook.ui.components.rememberSlowBuffering
import no.highres.audiobook.ui.format.clock
import no.highres.audiobook.ui.format.hoursMinutes
import no.highres.audiobook.ui.format.speedLabel
import no.highres.audiobook.ui.format.timeLeftMs
import no.highres.audiobook.ui.podcasts.EditPodcastSheet
import no.highres.audiobook.ui.podcasts.dayText
import no.highres.audiobook.ui.theme.CoverSize
import no.highres.audiobook.ui.theme.Elevation
import no.highres.audiobook.ui.theme.IconSize
import no.highres.audiobook.ui.theme.LineWidth
import no.highres.audiobook.ui.theme.LocalColors
import no.highres.audiobook.ui.theme.Motion
import no.highres.audiobook.ui.theme.Radius
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme
import no.highres.audiobook.ui.theme.TouchTarget
import no.highres.audiobook.ui.theme.toned
import no.highres.audiobook.ui.upnext.UpNextSheet
import no.highres.audiobook.ui.you.HistorySheet

private enum class PlayerSheet {
    SPEED,
    SLEEP,
    CHAPTERS,
    TRANSCRIPT,
    MORE,
    BOOKMARKS,
    UP_NEXT,
    HISTORY,
    EDIT
}

/** Full-screen player: big cover, chapter-relative scrubber, three round controls, speed and sleep. */
@Composable
fun PlayerScreen(now: NowPlaying, onClose: () -> Unit, onOpenItem: (PlayableItem) -> Unit, opening: Boolean = true) {
    // The player takes its accent from the cover, so the play button, scrubber and active controls match what plays.
    // The accent is dark on the light theme and light on the dark one, so the ink on it flips the same way.
    val cover = rememberCoverColors(now.item.artwork)
    val accent = cover.accent
    val base = Theme.colors
    val onAccent = if (base.isDark) base.bg else base.onAccent
    val colors = base.copy(accent = accent, accentStrong = accent, onAccent = onAccent)
    CompositionLocalProvider(LocalColors provides colors) {
        MaterialTheme(colorScheme = MaterialTheme.colorScheme.copy(primary = accent, onPrimary = onAccent)) {
            PlayerBody(now, cover, onClose, onOpenItem, opening)
        }
    }
}

@Composable
private fun PlayerBody(
    now: NowPlaying,
    cover: CoverColors,
    onClose: () -> Unit,
    onOpenItem: (PlayableItem) -> Unit,
    opening: Boolean
) {
    val container = LocalContainer.current
    val engine = container.engine
    // Composed after the screens underneath, so Back closes the player first, not a search or list it covers.
    BackHandler(enabled = opening) { onClose() }
    // A light tick under the thumb confirms play, pause and skips, also with the eyes closed in bed.
    val haptics = LocalHapticFeedback.current
    val tick = { haptics.performHapticFeedback(HapticFeedbackType.VirtualKey) }
    val prefs by LocalContainer.current.playbackPrefs.collectAsState()
    val c = Theme.colors
    var sheet by rememberSaveable { mutableStateOf<PlayerSheet?>(null) }
    // The widget's sleep button opens the player with the sleep timer sheet.
    val request by LocalContainer.current.playerRequest.collectAsState()
    val requests = LocalContainer.current.playerRequest
    LaunchedEffect(request) {
        if (request == PlayerRequest.SLEEP_TIMER) {
            sheet = PlayerSheet.SLEEP
            requests.value = null
        }
    }
    var dragging by remember { mutableStateOf<Float?>(null) }
    // Chapter start and length frozen when a drag begins, so crossing a chapter mid-drag can't shift the seek.
    var dragChapter by remember { mutableStateOf<Pair<Long, Long>?>(null) }

    val chapter = now.chapter
    val liveStart = chapter?.startMs ?: 0L
    val liveLength = ((chapter?.endMs ?: now.durationMs) - liveStart).coerceAtLeast(1L)
    val start = dragChapter?.first ?: liveStart
    val length = dragChapter?.second ?: liveLength
    // A stream that has not told its length yet: show the time played and keep the scrubber still.
    val lengthUnknown = chapter == null && now.durationMs <= 0
    val inChapter = (now.positionMs - start).coerceIn(0L, length)
    val fraction = if (lengthUnknown) 0f else dragging ?: (inChapter.toFloat() / length)
    val shownPos = if (lengthUnknown) now.positionMs else (fraction * length).toLong()

    /** A big jump the listener made can be a slip of the thumb: Undo takes them back to where they were. */
    fun offerUndo(id: String, beforeMs: Long, toMs: Long) {
        if (abs(toMs - beforeMs) < BIG_JUMP_MS) return
        container.toasts.show(
            Toast(R.string.toast_jumped, text = clock(toMs), icon = R.drawable.ic_arrow_back_up, undo = {
                if (engine.loadedId() == id) engine.seekTo(beforeMs)
            })
        )
    }

    /** A chapter or bookmark was picked: it plays from there. */
    fun playFrom(positionMs: Long) {
        val id = now.item.id
        val before = now.positionMs
        container.appScope.launch { engine.playAt(id, positionMs) }
        offerUndo(id, before, positionMs)
        sheet = null
    }

    // Drag the player down to close it, as on iOS: it follows the finger and closes past a quarter of the screen
    // or on a quick flick; otherwise it springs back. The chevron does the same for TalkBack and one tap.
    val dragDown = remember { Animatable(0f) }
    val dragScope = rememberCoroutineScope()
    var heightPx by remember { mutableIntStateOf(0) }
    val flingPx = with(LocalDensity.current) { CLOSE_FLING_DP.dp.toPx() }
    LaunchedEffect(opening) { if (opening) dragDown.snapTo(0f) }
    // Only the header and the cover take the drag, so the scrubber, the sheets and the system back gesture
    // never close the player by accident.
    val dragToClose = Modifier.draggable(
        orientation = Orientation.Vertical,
        state = rememberDraggableState { delta ->
            dragScope.launch { dragDown.snapTo((dragDown.value + delta).coerceAtLeast(0f)) }
        },
        onDragStopped = { velocity ->
            if (dragDown.value > heightPx * CLOSE_FRACTION || velocity > flingPx) {
                onClose()
            } else {
                dragDown.animateTo(0f, tween(Motion.STANDARD))
            }
        }
    )
    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { heightPx = it.height }
            .offset { IntOffset(0, dragDown.value.roundToInt()) }
            .background(c.bg)
    ) {
        if (c.isDark) {
            AmbientGlow(now.item.artwork, now.item.title)
        } else {
            PastelWash(cover, now.item.artwork, now.item.title)
        }
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = Space.s6),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // The prototype's header: close, what is playing, more. The chevron also closes for TalkBack.
            Column(Modifier.weight(1f).fillMaxWidth().then(dragToClose)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconAction(R.drawable.ic_chevron_down, stringResource(R.string.close_player), onClose)
                    Text(
                        stringResource(if (now.item.isEpisode) R.string.kind_podcast else R.string.kind_audiobook),
                        style = Theme.type.label,
                        color = c.textMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                    IconAction(R.drawable.ic_dots, stringResource(R.string.more), { sheet = PlayerSheet.MORE })
                }
                // The cover takes the room the controls leave, so large text shrinks the cover instead of pushing the
                // controls off the screen.
                Box(
                    Modifier.weight(1f).fillMaxWidth().padding(vertical = Space.s5),
                    contentAlignment = Alignment.Center
                ) {
                    // No outline: the cover floats on a soft shadow tinted by its own colour, so no frame sits
                    // between the cover and the wash behind it.
                    CoverImage(
                        now.item.artwork,
                        now.item.title,
                        Modifier
                            .fillMaxWidth(0.82f)
                            .widthIn(max = CoverSize.playerMax)
                            .aspectRatio(1f)
                            .shadow(
                                Elevation.cover,
                                RoundedCornerShape(Radius.xl),
                                ambientColor = c.accent,
                                spotColor = c.accent
                            ),
                        corner = Radius.xl,
                        outlined = false
                    )
                }
            }
            // The title leads to the book's or podcast's own page.
            Column(
                Modifier
                    .clip(RoundedCornerShape(Radius.md))
                    .clickable(
                        role = Role.Button,
                        onClickLabel = stringResource(
                            if (now.item.isEpisode) R.string.open_podcast else R.string.open_book
                        )
                    ) { onOpenItem(now.item) }
                    .padding(horizontal = Space.s3, vertical = Space.s1),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    now.item.title,
                    style = Theme.type.titleMd,
                    color = c.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
                if (now.item.subtitle.isNotBlank()) {
                    Text(
                        now.item.subtitle,
                        style = Theme.type.body,
                        color = c.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }
            if (now.playbackError) {
                Text(
                    stringResource(playbackErrorText(now)),
                    style = Theme.type.small,
                    // No connection is a state the listener can fix with Play; only a broken file is shown in red.
                    color = if (now.playbackOffline) c.textMuted else c.danger,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = Space.s2)
                )
            } else if (now.item.isEpisode && now.item.publishedAt != null && chapter == null) {
                // When the episode came out. Plain text: it opens nothing.
                val day = dayText(now.item.publishedAt)
                if (day.isNotEmpty()) {
                    Text(
                        day,
                        style = Theme.type.small,
                        color = c.textMuted,
                        maxLines = 1,
                        modifier = Modifier.padding(top = Space.s2)
                    )
                }
            } else if (chapter != null) {
                ChapterPill(chapter.title, onClick = { sheet = PlayerSheet.CHAPTERS })
            }
            val scrubState = stringResource(R.string.scrubber_state, clock(shownPos), clock(length))
            ThinSlider(
                value = fraction,
                look = SliderLook.SCRUBBER,
                onValueChange = {
                    if (dragChapter == null) dragChapter = liveStart to liveLength
                    dragging = it
                },
                onValueChangeFinished = {
                    val frozen = dragChapter
                    dragging?.let { f ->
                        frozen?.let { (s0, len) ->
                            val target = s0 + (f * len).toLong()
                            val before = now.positionMs
                            engine.seekTo(target)
                            offerUndo(now.item.id, before, target)
                        }
                    }
                    dragging = null
                    dragChapter = null
                },
                enabled = !lengthUnknown,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Space.s4)
                    // TalkBack reads where you are in time, not a percentage.
                    .semantics { stateDescription = scrubState }
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(clock(shownPos), style = Theme.type.mono, color = c.textMuted, maxLines = 1)
                // Beside the chapter's own time: how much of the whole book or episode is left.
                Text(
                    if (chapter != null && now.durationMs > 0) {
                        stringResource(
                            if (now.item.isEpisode) R.string.left_in_episode else R.string.left_in_book,
                            hoursMinutes(timeLeftMs(now.durationMs - start - shownPos, now.speed))
                        )
                    } else {
                        ""
                    },
                    style = Theme.type.caption,
                    color = c.textMuted,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = Space.s2)
                )
                if (!lengthUnknown) {
                    Text(
                        stringResource(R.string.time_left_short, clock(timeLeftMs(length - shownPos, now.speed))),
                        style = Theme.type.mono,
                        color = c.textMuted
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(vertical = Space.s5),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val back = prefs.skipBackSec
                val forward = prefs.skipForwardSec
                RoundTextButton(
                    stringResource(R.string.skip_back_label, back),
                    pluralStringResource(R.plurals.skip_back, back, back),
                    {
                        tick()
                        engine.skipBack()
                    },
                    outline = c.accent.copy(alpha = SKIP_OUTLINE_ALPHA)
                )
                PlayButton(
                    now.isPlaying,
                    stringResource(if (now.isPlaying) R.string.pause else R.string.play),
                    {
                        tick()
                        engine.togglePlay()
                    },
                    buffering = now.buffering,
                    fill = c.accent,
                    ink = c.onAccent
                )
                RoundTextButton(
                    stringResource(R.string.skip_forward_label, forward),
                    pluralStringResource(R.plurals.skip_forward, forward, forward),
                    {
                        tick()
                        engine.skipForward()
                    },
                    outline = c.accent.copy(alpha = SKIP_OUTLINE_ALPHA)
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(bottom = Space.s4),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // A small wave beside the speed while ambience plays under the narration (ADR 0008).
                val ambienceOn = now.ambience.ambience != null
                BottomPill(
                    speedLabel(now.speed),
                    active = now.speed != 1f,
                    icon = if (ambienceOn) R.drawable.ic_wave_sine else null,
                    label = if (ambienceOn) stringResource(R.string.ambience_on_speed, speedLabel(now.speed)) else null
                ) { sheet = PlayerSheet.SPEED }
                // One tap marks the place and changes nothing else; a note can be added from the toast.
                BottomPill(
                    text = null,
                    icon = R.drawable.ic_bookmark,
                    label = stringResource(R.string.add_bookmark),
                    active = false
                ) {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    container.appScope.launch { addBookmark(container, now) }
                }
                BottomPill(
                    text = when {
                        now.sleepMode is SleepTimerMode.EndOfChapter -> stringResource(endLabel(now))
                        now.sleepRemainingMs != null -> clock(now.sleepRemainingMs)
                        else -> null
                    },
                    icon = R.drawable.ic_moon,
                    label = stringResource(R.string.sleep_timer),
                    active = now.sleepMode != SleepTimerMode.Off
                ) { sheet = PlayerSheet.SLEEP }
            }
            Spacer(Modifier.height(Space.s2))
        }
    }

    when (sheet) {
        PlayerSheet.SPEED -> SpeedSheet(now, onDismiss = { sheet = null })

        PlayerSheet.SLEEP -> SleepSheet(now, onDismiss = { sheet = null })

        PlayerSheet.CHAPTERS -> ChaptersSheet(
            now.chapters,
            now.chapterIndex,
            images = now.chapterImages,
            onPick = { i -> now.chapters.getOrNull(i)?.let { playFrom(it.startMs) } },
            onDismiss = { sheet = null },
            onRename = if (now.item.isEpisode) {
                null
            } else {
                { index, title ->
                    engine.renameChapter(now.item.id, index, title)
                }
            }
        )

        PlayerSheet.MORE -> MoreSheet(
            now,
            MoreActions(
                onTranscript = { sheet = PlayerSheet.TRANSCRIPT },
                onBookmarks = { sheet = PlayerSheet.BOOKMARKS },
                onUpNext = { sheet = PlayerSheet.UP_NEXT },
                onHistory = { sheet = PlayerSheet.HISTORY },
                onEdit = { sheet = PlayerSheet.EDIT }
            ),
            onDismiss = { sheet = null }
        )

        PlayerSheet.TRANSCRIPT -> TranscriptSheet(now, onDismiss = { sheet = null })

        PlayerSheet.BOOKMARKS -> BookmarksSheet(now, onPick = { playFrom(it) }, onDismiss = { sheet = null })

        PlayerSheet.UP_NEXT -> UpNextSheet(onPlaying = { sheet = null }, onDismiss = { sheet = null })

        PlayerSheet.HISTORY -> HistorySheet(
            now.item.id,
            onWentBack = { sheet = null },
            onDismiss = { sheet = null }
        )

        PlayerSheet.EDIT -> EditFromPlayer(now, onDismiss = { sheet = null })

        null -> Unit
    }
}

/** Edit title and cover of the book playing, or name and image of the episode's podcast, as in the prototype. */
@Composable
private fun EditFromPlayer(now: NowPlaying, onDismiss: () -> Unit) {
    val db = LocalContainer.current.db
    val podcastId = now.item.podcastId
    if (now.item.isEpisode && podcastId != null) {
        val podcast by remember(podcastId) { db.podcasts().observe(podcastId) }.collectAsState(initial = null)
        podcast?.let { EditPodcastSheet(it, onDismiss) }
    } else {
        val book by remember(now.item.id) { db.books().observe(now.item.id) }.collectAsState(initial = null)
        book?.let { EditBookSheet(it, onDismiss) }
    }
}

/**
 * The dark theme's wash: the cover's colours as a soft glow behind the player, like Apple Music: the cover fills
 * the whole width, blurred
 * until only its colours are left, and fades into the background towards the controls. Only where Android can blur
 * (12 and later); older phones keep the plain background rather than a sharp copy of the cover.
 */
@Composable
private fun AmbientGlow(artwork: String?, title: String, modifier: Modifier = Modifier) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    val c = Theme.colors
    Box(modifier.fillMaxSize().clearAndSetSemantics { }) {
        Box(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight(GLOW_HEIGHT)
                // A darker background tone dims the glow, a lighter one brightens it, so it sits with the theme.
                .graphicsLayer { alpha = (GLOW_ALPHA + c.toneMix * GLOW_ALPHA_PER_TONE).coerceIn(0f, 1f) }
                // Rectangle keeps the colour right out to the screen's edges instead of fading them to a frame.
                .blur(GLOW_BLUR, BlurredEdgeTreatment.Rectangle)
        ) {
            if (artwork != null) {
                AsyncImage(
                    model = if (artwork.startsWith("http")) artwork else File(artwork),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(Modifier.fillMaxSize().background(generatedCoverTint(title)))
            }
        }
        // The wash ends softly well above the title, so text and controls sit on the plain background.
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to c.bg.copy(alpha = 0f),
                        GLOW_FADE_START to c.bg.copy(alpha = 0f),
                        GLOW_FADE_END to c.bg
                    )
                )
        )
    }
}

/**
 * The light theme's wash: pale tints of the cover's upper and lower colours, from the top of the screen down to
 * the plain background above the title. A blurred copy of the cover looks muddy on a light background, because its
 * dark parts turn grey; pastel tints keep it fresh. Covers without colour keep the plain background.
 */
@Composable
private fun PastelWash(cover: CoverColors, artwork: String?, title: String) {
    val c = Theme.colors
    // The tints move with the background tone, like the plain background they fade into.
    val top = (cover.washTop ?: cover.washBottom ?: if (artwork == null) generatedWash(title) else null)
        ?.toned(c.toneMix) ?: c.bg
    val bottom = cover.washBottom?.toned(c.toneMix) ?: top
    val shownTop by animateColorAsState(top, tween(Motion.PANEL), label = "washTop")
    val shownBottom by animateColorAsState(bottom, tween(Motion.PANEL), label = "washBottom")
    Box(
        Modifier
            .fillMaxSize()
            .clearAndSetSemantics { }
            .background(
                Brush.verticalGradient(
                    0f to shownTop,
                    WASH_MIDDLE to shownBottom,
                    GLOW_FADE_END to c.bg
                )
            )
    )
}

/** A pale tint of the generated cover's colour, for books without an image. */
private fun generatedWash(title: String): Color = lerp(generatedCoverTint(title), Color.White, GENERATED_WASH_MIX)

/** A jump of this much or more gets an Undo: the skip buttons never do. */
private const val BIG_JUMP_MS = 60_000L

/** Dragged further down than this share of the screen, the player closes when let go. */
private const val CLOSE_FRACTION = 0.25f

/** A downward flick faster than this (dp per second) closes the player however short the drag. */
private const val CLOSE_FLING_DP = 1200

/** The wash covers the top of the screen; the fade below hides where it ends. */
private const val GLOW_HEIGHT = 0.75f
private const val GLOW_FADE_START = 0.3f
private const val GLOW_FADE_END = 0.7f
private const val GLOW_ALPHA = 0.55f

/** How much the glow's strength changes at the background tone's ends (full black or white mix). */
private const val GLOW_ALPHA_PER_TONE = 0.4f
private val GLOW_BLUR = 100.dp
private const val WASH_MIDDLE = 0.4f
private const val GENERATED_WASH_MIX = 0.75f

/** The cover's colour, faint, around the skip buttons and the date or chapter pill. */
private const val SKIP_OUTLINE_ALPHA = 0.55f
private const val PILL_OUTLINE_ALPHA = 0.35f

/** "End of chapter" for books and episodes with chapters, "End of episode" for other episodes. */
private fun endLabel(now: NowPlaying): Int =
    if (now.item.isEpisode && now.chapters.isEmpty()) R.string.sleep_end_of_episode else R.string.sleep_end_of_chapter

@Composable
private fun BottomPill(
    text: String?,
    active: Boolean,
    icon: Int? = null,
    label: String? = null,
    onClick: () -> Unit
) {
    val c = Theme.colors
    val color = if (active) c.accent else c.text
    Row(
        Modifier
            .heightIn(min = TouchTarget)
            .clip(RoundedCornerShape(Radius.full))
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            // With no text, the label is also what TalkBack calls the button.
            .then(if (text == null && label != null) Modifier.semantics { contentDescription = label } else Modifier)
            .padding(horizontal = Space.s4),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s2)
    ) {
        // The row's click label already names it: the icon stays silent so TalkBack says it once.
        if (icon != null) Icon(painterResource(icon), null, tint = color, modifier = Modifier.size(IconSize.md))
        if (text != null) Text(text, style = Theme.type.bodyStrong, color = color)
    }
}

/** The chapter playing now. Opens the chapter list, which the small arrow says. */
@Composable
private fun ChapterPill(title: String, onClick: () -> Unit) {
    val c = Theme.colors
    val shape = RoundedCornerShape(Radius.full)
    val interaction = remember { MutableInteractionSource() }
    // The whole 48 dp height takes the tap; the pill inside stays slim.
    Box(
        Modifier
            .heightIn(min = TouchTarget)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClickLabel = stringResource(R.string.chapters),
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Row(
            Modifier
                .clip(shape)
                .border(LineWidth.hairline, c.accent.copy(alpha = PILL_OUTLINE_ALPHA), shape)
                .indication(interaction, ripple())
                .padding(start = Space.s3, end = Space.s2, top = Space.s1, bottom = Space.s1),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.s1)
        ) {
            Text(
                title,
                style = Theme.type.small,
                color = c.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Icon(
                painterResource(R.drawable.ic_chevron_right),
                null,
                tint = c.textMuted,
                modifier = Modifier.size(IconSize.xs)
            )
        }
    }
}

/** Marks where the book or episode is now, and says so with a way to add a note. */
private suspend fun addBookmark(container: AppContainer, now: NowPlaying) {
    val at = container.engine.position()
    val chapter = now.chapters.getOrNull(chapterAt(now.chapters.map { it.startMs }, at))
    val place = listOf(chapter?.title ?: now.item.title, clock(at)).joinToString(" · ")
    // The item can vanish at the same moment (an unsubscribe, a feed refresh): say so instead of crashing.
    val id = runCatching { container.bookmarks.add(now.item.id, now.item.isEpisode, at) }.getOrNull()
    container.toasts.show(
        if (id == null) {
            Toast(R.string.toast_bookmark_failed, icon = R.drawable.ic_alert_triangle)
        } else {
            Toast(
                R.string.bookmark_added,
                icon = R.drawable.ic_bookmark,
                action = ToastAction(R.string.add_note) {
                    container.bookmarkNote.value = NewBookmark(id, now.item.isEpisode, place)
                }
            )
        }
    )
}

/** Bar above the tabs while something is loaded. Tap opens the player. */
@Composable
fun MiniPlayer(now: NowPlaying, onOpen: () -> Unit) {
    val engine = LocalContainer.current.engine
    val haptics = LocalHapticFeedback.current
    val c = Theme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Space.s3, vertical = Space.s2)
            .clip(RoundedCornerShape(Radius.lg))
            .background(c.surfaceRaised)
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.open_player), onClick = onOpen)
    ) {
        Row(
            Modifier.padding(Space.s2),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.s3)
        ) {
            CoverImage(now.item.artwork, now.item.title, Modifier.size(CoverSize.mini), corner = Radius.sm)
            Column(Modifier.weight(1f)) {
                Text(
                    now.item.title,
                    style = Theme.type.bodyStrong,
                    color = c.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    if (now.playbackError) {
                        stringResource(playbackErrorText(now))
                    } else {
                        listOfNotNull(
                            now.sleepRemainingMs?.let {
                                if (now.sleepMode is SleepTimerMode.EndOfChapter) {
                                    stringResource(endLabel(now))
                                } else {
                                    clock(it)
                                }
                            },
                            now.chapter?.title ?: now.item.subtitle.takeIf { now.item.isEpisode }
                        ).joinToString(" · ")
                    },
                    style = Theme.type.caption,
                    color = if (now.playbackError && !now.playbackOffline) c.danger else c.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconAction(
                if (now.isPlaying) R.drawable.ic_player_pause_filled else R.drawable.ic_player_play_filled,
                stringResource(if (now.isPlaying) R.string.pause else R.string.play),
                {
                    haptics.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    engine.togglePlay()
                }
            )
        }
        // While a stream connects the line moves on its own, so a silent Pause button never looks broken.
        if (rememberSlowBuffering(now.buffering)) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(LineWidth.bold),
                color = c.accent,
                trackColor = c.border
            )
        } else {
            ProgressLine(
                fraction = if (now.durationMs > 0) now.positionMs.toFloat() / now.durationMs else 0f,
                active = true,
                height = LineWidth.bold
            )
        }
    }
}

/** Why the audio stopped: no connection for a stream (Play tries again), or a file that can't be played. */
@StringRes
fun playbackErrorText(now: NowPlaying): Int =
    when {
        now.playbackOffline && now.isPlaying -> R.string.playback_waiting
        now.playbackOffline -> R.string.playback_offline
        else -> R.string.playback_error
    }
