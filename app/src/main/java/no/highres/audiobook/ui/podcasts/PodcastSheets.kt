package no.highres.audiobook.ui.podcasts

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import no.highres.audiobook.R
import no.highres.audiobook.data.DownloadState
import no.highres.audiobook.data.Episode
import no.highres.audiobook.data.PendingImage
import no.highres.audiobook.data.Podcast
import no.highres.audiobook.player.AmbienceChoice
import no.highres.audiobook.player.AmbienceRules
import no.highres.audiobook.player.EqPreset
import no.highres.audiobook.player.SoundChoices
import no.highres.audiobook.podcast.AutoDownload
import no.highres.audiobook.podcast.IntroOutro
import no.highres.audiobook.ui.LocalContainer
import no.highres.audiobook.ui.components.ConfirmActions
import no.highres.audiobook.ui.components.CoverImage
import no.highres.audiobook.ui.components.ListRow
import no.highres.audiobook.ui.components.PrimaryButton
import no.highres.audiobook.ui.components.Segmented
import no.highres.audiobook.ui.components.Sheet
import no.highres.audiobook.ui.components.Toast
import no.highres.audiobook.ui.components.ToggleRow
import no.highres.audiobook.ui.components.fieldColors
import no.highres.audiobook.ui.components.nearestChoice
import no.highres.audiobook.ui.favourites.FavouriteRow
import no.highres.audiobook.ui.format.hoursMinutes
import no.highres.audiobook.ui.format.speedLabel
import no.highres.audiobook.ui.player.AmbienceSheetPart
import no.highres.audiobook.ui.player.AudioSettingsSheet
import no.highres.audiobook.ui.theme.Radius
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme

private val INTRO_CHOICES = listOf(0, 15, 30, 45, 60)
private val OUTRO_CHOICES = listOf(0, 30, 60)

/** Speed, intro and outro skips, episode order, edit, and unsubscribe for one podcast. */
@Composable
fun PodcastSettingsSheet(p: Podcast, onEdit: () -> Unit, onUnsubscribe: () -> Unit, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val c = Theme.colors
    var audio by rememberSaveable { mutableStateOf(false) }
    if (audio) {
        PodcastAudioSheet(p, onDismiss = { audio = false })
        return
    }
    Sheet(onDismiss, title = p.shownTitle) {
        ListRow(stringResource(R.string.speed), icon = R.drawable.ic_gauge, onClick = { audio = true }) {
            Text(speedLabel(p.speed), style = Theme.type.body, color = c.textMuted)
        }
        SkipChoice(
            stringResource(R.string.skip_intro),
            stringResource(R.string.skip_intro_hint),
            INTRO_CHOICES,
            p.introSkipSec
        ) { v -> container.appScope.launch { container.podcasts.setSkips(p.id, v, p.outroSkipSec) } }
        SkipChoice(
            stringResource(R.string.skip_outro),
            stringResource(R.string.skip_outro_hint),
            OUTRO_CHOICES,
            p.outroSkipSec
        ) { v -> container.appScope.launch { container.podcasts.setSkips(p.id, p.introSkipSec, v) } }
        Column(Modifier.padding(vertical = Space.s1)) {
            ListRow(stringResource(R.string.episode_order))
            Segmented(
                listOf(stringResource(R.string.newest_first), stringResource(R.string.oldest_first)),
                selected = if (p.oldestFirst) 1 else 0,
                onSelect = { i -> container.appScope.launch { container.podcasts.setOldestFirst(p.id, i == 1) } },
                modifier = Modifier.padding(horizontal = Space.s5)
            )
        }
        ToggleRow(
            stringResource(R.string.auto_download),
            stringResource(R.string.auto_download_hint, AutoDownload.KEEP),
            p.autoDownload,
            icon = R.drawable.ic_download
        ) { on -> container.appScope.launch { container.podcasts.setAutoDownload(p.id, on) } }
        ToggleRow(
            stringResource(R.string.notify_new),
            stringResource(R.string.notify_new_hint),
            p.notifyNew,
            icon = R.drawable.ic_bell
        ) { on -> container.appScope.launch { container.podcasts.setNotifyNew(p.id, on) } }
        ListRow(stringResource(R.string.edit_name_and_image), icon = R.drawable.ic_pencil, onClick = onEdit)
        ListRow(stringResource(R.string.unsubscribe), titleColor = c.danger, onClick = onUnsubscribe)
    }
}

@Composable
private fun SkipChoice(title: String, hint: String, choices: List<Int>, value: Int, onPick: (Int) -> Unit) {
    val off = stringResource(R.string.off)
    val labels = choices.map { if (it == 0) off else stringResource(R.string.seconds_short, it) }
    Column(Modifier.padding(vertical = Space.s1)) {
        ListRow(title, subtitle = hint)
        Segmented(
            labels,
            selected = nearestChoice(choices, value),
            onSelect = { onPick(choices[it]) },
            modifier = Modifier.padding(horizontal = Space.s5)
        )
    }
}

/** Speed and effects for a podcast. Goes through the player when one of its episodes is loaded. */
@Composable
private fun PodcastAudioSheet(p: Podcast, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val engine = container.engine
    val now by engine.state.collectAsState()
    val live = now?.item?.podcastId == p.id
    var speed by remember { mutableFloatStateOf(p.speed) }
    var silence by remember { mutableStateOf(p.skipSilence) }
    var boost by remember { mutableStateOf(p.voiceBoost) }
    val initialSound = SoundChoices(p.mono, p.evenVolume, EqPreset.of(p.eqPreset))
    var sound by remember { mutableStateOf(initialSound) }
    var ambience by remember { mutableStateOf(AmbienceChoice(p.ambience, p.ambienceVolume)) }
    fun save() = container.appScope.launch {
        container.db.podcasts().saveAudio(
            p.id,
            speed,
            silence,
            boost,
            sound.mono,
            sound.evenVolume,
            sound.eq.stored
        )
    }
    AudioSettingsSheet(
        speed = p.speed,
        skipSilence = p.skipSilence,
        voiceBoost = p.voiceBoost,
        sound = initialSound,
        footer = stringResource(R.string.saved_for_this_podcast),
        onSpeed = {
            speed = it
            if (live) engine.setSpeed(it) else save()
        },
        onSkipSilence = {
            silence = it
            if (live) engine.setSkipSilence(it) else save()
        },
        onVoiceBoost = {
            boost = it
            if (live) engine.setVoiceBoost(it) else save()
        },
        onSound = {
            sound = it
            if (live) engine.setSound(it) else save()
        },
        onDismiss = onDismiss,
        ambience = AmbienceSheetPart(
            choice = ambience,
            resolved = AmbienceRules.resolve(ambience, automatic = false, genre = null, isEpisode = true),
            isEpisode = true,
            onChoice = {
                ambience = it
                if (live) {
                    engine.setAmbience(it)
                } else {
                    container.appScope.launch { container.db.podcasts().setAmbience(p.id, it.stored, it.volume) }
                }
            },
            onPreviewVolume = { v -> if (live) engine.previewAmbienceVolume(v) }
        )
    )
}

/** Name, publisher and image. A picked image is only a preview until Save. */
@Composable
fun EditPodcastSheet(p: Podcast, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val c = Theme.colors
    var name by rememberSaveable { mutableStateOf(p.shownTitle) }
    var publisher by rememberSaveable { mutableStateOf(p.shownAuthor) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // A picked image is copied to the cache at once and kept as a path: the permission to read it ends with the
    // app's process, so Save after Android closed the app would otherwise fail.
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    var copying by remember { mutableStateOf(false) }
    var useFeedImage by rememberSaveable { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            copying = true
            scope.launch {
                PendingImage.copy(context, p.id, uri)?.let { path ->
                    PendingImage.discard(picked)
                    picked = path
                    useFeedImage = false
                }
                copying = false
            }
        }
    }
    val dismiss: () -> Unit = {
        val leftover = picked
        container.appScope.launch { PendingImage.discard(leftover) }
        onDismiss()
    }
    Sheet(dismiss, title = stringResource(R.string.edit)) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = Space.s5),
            verticalArrangement = Arrangement.spacedBy(Space.s3)
        ) {
            Row(
                Modifier
                    .clip(RoundedCornerShape(Radius.md))
                    .clickable(role = Role.Button) {
                        pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                    .padding(vertical = Space.s1),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.s4)
            ) {
                val preview = picked
                if (preview != null) {
                    AsyncImage(
                        model = File(preview),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(72.dp).clip(RoundedCornerShape(Radius.md))
                    )
                } else {
                    CoverImage(if (useFeedImage) p.imageUrl else p.artwork, name, Modifier.size(72.dp))
                }
                Column {
                    Text(stringResource(R.string.change_image), style = Theme.type.bodyStrong, color = c.accent)
                    Text(stringResource(R.string.image_from_phone), style = Theme.type.caption, color = c.textMuted)
                }
            }
            if ((p.customImagePath != null || picked != null) && !useFeedImage) {
                ListRow(
                    stringResource(R.string.use_feed_image),
                    icon = R.drawable.ic_rss,
                    horizontalPadding = 0.dp,
                    onClick = {
                        val leftover = picked
                        scope.launch { PendingImage.discard(leftover) }
                        picked = null
                        useFeedImage = true
                    }
                )
            }
            OutlinedTextField(
                name,
                { name = it },
                label = { Text(stringResource(R.string.podcast_name)) },
                singleLine = true,
                colors = fieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                publisher,
                { publisher = it },
                label = { Text(stringResource(R.string.podcast_publisher)) },
                placeholder = { Text(p.author.ifBlank { stringResource(R.string.unknown_publisher) }) },
                supportingText = { Text(stringResource(R.string.podcast_publisher_hint)) },
                singleLine = true,
                colors = fieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
            PrimaryButton(
                stringResource(R.string.save),
                enabled = !copying,
                onClick = {
                    container.appScope.launch {
                        picked?.let { path ->
                            runCatching { container.podcasts.setImage(p.id, Uri.fromFile(File(path))) }
                            PendingImage.discard(path)
                        }
                        if (useFeedImage) container.podcasts.resetImage(p.id)
                        container.podcasts.rename(p.id, name)
                        container.podcasts.setAuthor(p.id, publisher)
                        onDismiss()
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(top = Space.s2)
            )
        }
    }
}

/** Asks first, because downloaded episodes are deleted from the phone. */
@Composable
fun UnsubscribeSheet(p: Podcast, onDone: () -> Unit, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    Sheet(onDismiss, title = stringResource(R.string.unsubscribe_title)) {
        Text(
            stringResource(R.string.unsubscribe_body, p.shownTitle),
            style = Theme.type.body,
            color = Theme.colors.textMuted,
            modifier = Modifier.padding(horizontal = Space.s5, vertical = Space.s2)
        )
        ConfirmActions(
            stringResource(R.string.unsubscribe),
            onCancel = onDismiss,
            onConfirm = {
                // Leave the page first: it has nothing to show once the podcast is gone.
                onDismiss()
                onDone()
                container.appScope.launch {
                    container.podcasts.unsubscribe(p.id) {
                        withContext(Dispatchers.Main) {
                            container.engine.unloadIf { it.podcastId == p.id }
                        }
                    }
                    container.upNext.removeGone()
                }
            }
        )
    }
}

/** An episode's actions: play, download or remove it, played state, favourite and Up next. */
@Composable
fun EpisodeSheet(e: Episode, onPlay: () -> Unit, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val now by container.engine.state.collectAsState()
    val loaded = now?.item?.id == e.id
    val played = e.played || IntroOutro.isPlayed(e.positionMs, e.durationMs)
    Sheet(onDismiss, title = e.title) {
        Text(
            listOf(dayText(e.publishedAt), e.durationMs.takeIf { it > 0 }?.let { hoursMinutes(it) }.orEmpty())
                .filter { it.isNotBlank() }
                .joinToString(" · "),
            style = Theme.type.caption,
            color = Theme.colors.textMuted,
            modifier = Modifier.padding(horizontal = Space.s5)
        )
        val playing = loaded && now?.isPlaying == true
        PrimaryButton(
            stringResource(if (playing) R.string.pause else R.string.play),
            icon = if (playing) R.drawable.ic_player_pause_filled else R.drawable.ic_player_play_filled,
            onClick = onPlay,
            modifier = Modifier.fillMaxWidth().padding(horizontal = Space.s5, vertical = Space.s3)
        )
        when (e.download) {
            DownloadState.NONE -> ListRow(
                stringResource(R.string.download_episode),
                icon = R.drawable.ic_download,
                onClick = {
                    container.podcasts.download(e.id)
                    onDismiss()
                }
            )

            DownloadState.QUEUED, DownloadState.DOWNLOADING -> ListRow(
                stringResource(R.string.cancel_download),
                icon = R.drawable.ic_x,
                onClick = {
                    container.appScope.launch { container.podcasts.removeDownload(e.id) }
                    onDismiss()
                }
            )

            // The file can't go while it plays; a paused episode in the player streams from the same place after.
            DownloadState.DONE -> if (!playing) {
                ListRow(
                    stringResource(R.string.remove_download),
                    icon = R.drawable.ic_trash,
                    onClick = {
                        container.appScope.launch { container.removeEpisodeDownload(e.id) }
                        onDismiss()
                    }
                )
            }
        }
        ListRow(
            stringResource(if (played) R.string.mark_unplayed else R.string.mark_played),
            icon = R.drawable.ic_circle_check,
            onClick = {
                container.appScope.launch {
                    if (!container.engine.setFinished(e.id, !played)) container.podcasts.setPlayed(e.id, !played)
                }
                container.toasts.show(
                    Toast(
                        if (played) R.string.toast_marked_unplayed else R.string.toast_marked_played,
                        text = e.title,
                        undo = {
                            if (!container.engine.setFinished(e.id, played)) container.podcasts.setPlayed(e.id, played)
                        }
                    )
                )
                onDismiss()
            }
        )
        FavouriteRow(e.id, e.title, e.favouritedAt, onDone = onDismiss)
        val queued by remember { container.upNext.ids }.collectAsState(initial = emptyList())
        val inUpNext = e.id in queued
        ListRow(
            stringResource(if (inUpNext) R.string.remove_from_up_next else R.string.add_to_up_next),
            icon = if (inUpNext) R.drawable.ic_playlist else R.drawable.ic_playlist_add,
            onClick = {
                container.appScope.launch { container.upNext.toggle(e.id) }
                onDismiss()
            }
        )
    }
}
