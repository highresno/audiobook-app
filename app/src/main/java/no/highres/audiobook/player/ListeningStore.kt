package no.highres.audiobook.player

import android.net.Uri
import androidx.core.net.toUri
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import no.highres.audiobook.data.Book
import no.highres.audiobook.data.BookDao
import no.highres.audiobook.data.BookStatus
import no.highres.audiobook.data.Chapter
import no.highres.audiobook.data.DownloadState
import no.highres.audiobook.data.Episode
import no.highres.audiobook.data.Podcast
import no.highres.audiobook.data.PodcastDao
import no.highres.audiobook.data.statusWhenNotFinished
import no.highres.audiobook.podcast.PodcastIds

/** One piece of audio of an item: a book file, or an episode's stream or download. */
class AudioSource(val uri: Uri, val durationMs: Long, val isStream: Boolean)

/** An item ready to load: what it is, its chapters (empty for episodes) and its audio in order. */
class LoadedItem(val item: PlayableItem, val chapters: List<Chapter>, val sources: List<AudioSource>)

/**
 * Where listening state is read and saved, for books and episodes alike, so the engine never has to know
 * which one it holds. Episode ids start with [PodcastIds.EPISODE_PREFIX].
 */
class ListeningStore(private val books: BookDao, private val podcasts: PodcastDao) {
    private fun isEpisode(id: String) = id.startsWith(PodcastIds.EPISODE_PREFIX)

    /** Null when the item is gone, or is a book without audio on the phone (freed or downloading). */
    suspend fun load(id: String): LoadedItem? {
        if (isEpisode(id)) {
            val e = podcasts.episode(id) ?: return null
            val p = podcasts.get(e.podcastId) ?: return null
            val local = e.localPath?.takeIf { e.download == DownloadState.DONE }?.let(::File)?.takeIf { it.exists() }
            // Downloaded once, but the file is gone (cleared storage): stream it, and offer Download again.
            if (local == null && e.download == DownloadState.DONE) podcasts.setDownload(e.id, DownloadState.NONE, null)
            val source = if (local != null) {
                AudioSource(Uri.fromFile(local), e.durationMs, isStream = false)
            } else {
                AudioSource(e.audioUrl.toUri(), e.durationMs, isStream = true)
            }
            return LoadedItem(episodeItem(e, p), emptyList(), listOf(source))
        }
        val b = books.get(id) ?: return null
        if (!b.storage.hasAudio) return null
        val files = books.files(id)
        if (files.isEmpty()) return null
        return LoadedItem(
            bookItem(b),
            books.chapters(id),
            files.map { AudioSource(Uri.fromFile(File(it.localPath)), it.durationMs, isStream = false) }
        )
    }

    /** Fresh title, artwork, status and audio settings while the item is loaded. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(id: String): Flow<PlayableItem?> = if (isEpisode(id)) {
        podcasts.observeEpisode(id).flatMapLatest { e ->
            if (e == null) flowOf(null) else podcasts.observe(e.podcastId).map { p -> p?.let { episodeItem(e, it) } }
        }
    } else {
        books.observe(id).map { it?.let(::bookItem) }
    }

    /**
     * The item listened to most recently that can play now, for a headset, widget or car asking to resume with the
     * app closed. A freed or downloading book is passed over for the next one, so Play never lands on nothing, and
     * a finished book or played episode is passed over too: Play continues what is still unfinished.
     */
    suspend fun lastPlayableId(): String? {
        val b = books.lastPlayedWithAudio()
        val e = podcasts.lastPlayed()
        return when {
            b == null -> e?.id
            e == null -> b.id
            (e.lastPlayedAt ?: 0) > (b.lastPlayedAt ?: 0) -> e.id
            else -> b.id
        }
    }

    suspend fun savePosition(item: PlayableItem, positionMs: Long, now: Long) {
        if (item.isEpisode) {
            podcasts.savePosition(
                item.id,
                positionMs,
                now
            )
        } else {
            books.savePosition(item.id, positionMs, now)
        }
    }

    /** Keeps a place without counting it as listening (no "last played", no In progress). */
    suspend fun setPosition(item: PlayableItem, positionMs: Long) {
        if (item.isEpisode) podcasts.setPosition(item.id, positionMs) else books.setPosition(item.id, positionMs)
    }

    suspend fun setPausedAt(item: PlayableItem, at: Long?) {
        if (item.isEpisode) podcasts.setPausedAt(item.id, at) else books.setPausedAt(item.id, at)
    }

    /** Speed and effects belong to the book, or to the episode's podcast. */
    suspend fun saveAudio(
        item: PlayableItem,
        speed: Float,
        skipSilence: Boolean,
        voiceBoost: Boolean,
        sound: SoundChoices
    ) {
        val podcastId = item.podcastId
        if (item.isEpisode && podcastId != null) {
            podcasts.saveAudio(
                podcastId,
                speed,
                skipSilence,
                voiceBoost,
                sound.mono,
                sound.evenVolume,
                sound.eq.stored
            )
        } else if (!item.isEpisode) {
            books.saveAudio(item.id, speed, skipSilence, voiceBoost, sound.mono, sound.evenVolume, sound.eq.stored)
        }
    }

    /** Ambience belongs to the book, or to the episode's podcast. */
    suspend fun saveAmbience(item: PlayableItem, choice: AmbienceChoice) {
        val podcastId = item.podcastId
        if (item.isEpisode && podcastId != null) {
            podcasts.setAmbience(podcastId, choice.stored, choice.volume)
        } else if (!item.isEpisode) {
            books.setAmbience(item.id, choice.stored, choice.volume)
        }
    }

    suspend fun saveLoudness(bookId: String, db: Float) = books.setLoudness(bookId, db)

    suspend fun setFinished(item: PlayableItem, finished: Boolean) {
        if (item.isEpisode) {
            podcasts.setPlayed(item.id, finished)
        } else {
            val status = if (finished) BookStatus.FINISHED else statusWhenNotFinished(item.positionMs, item.durationMs)
            books.setStatus(item.id, status)
        }
    }

    /** Streams often only reveal their real length once playing. */
    suspend fun setDuration(item: PlayableItem, durationMs: Long) {
        if (item.isEpisode) podcasts.setDuration(item.id, durationMs)
    }

    suspend fun renameChapter(bookId: String, index: Int, title: String) {
        books.renameChapter(bookId, index, title)
    }

    /** A book's file lengths and chapter times, corrected from what the player measured. */
    suspend fun saveLearnedDurations(bookId: String, fileDurationsMs: List<Long>, chapters: List<Chapter>) {
        books.saveLearnedDurations(bookId, fileDurationsMs, chapters)
    }

    companion object {
        fun bookItem(b: Book) = PlayableItem(
            id = b.id,
            kind = ItemKind.BOOK,
            title = b.title,
            subtitle = b.author,
            artwork = b.coverPath,
            durationMs = b.durationMs,
            positionMs = b.positionMs,
            speed = b.speed,
            skipSilence = b.skipSilence,
            voiceBoost = b.voiceBoost,
            pausedAt = b.pausedAt,
            finished = b.status == BookStatus.FINISHED,
            sound = SoundChoices(b.mono, b.evenVolume, EqPreset.of(b.eqPreset)),
            ambience = AmbienceChoice(b.ambience, b.ambienceVolume),
            genre = b.genre,
            loudnessDb = b.loudnessDb
        )

        fun episodeItem(e: Episode, p: Podcast) = PlayableItem(
            id = e.id,
            kind = ItemKind.EPISODE,
            title = e.title,
            subtitle = p.shownTitle,
            // A custom podcast image wins over episode art, which wins over the feed's image.
            artwork = p.customImagePath ?: e.imageUrl ?: p.imageUrl,
            durationMs = e.durationMs,
            positionMs = e.positionMs,
            speed = p.speed,
            skipSilence = p.skipSilence,
            voiceBoost = p.voiceBoost,
            pausedAt = e.pausedAt,
            // Only the played mark: a stored length can be a different fetch of the stream (ads), never a reason to restart.
            finished = e.played,
            podcastId = p.id,
            introSkipSec = p.introSkipSec,
            outroSkipSec = p.outroSkipSec,
            publishedAt = e.publishedAt.takeIf { it > 0 },
            sound = SoundChoices(p.mono, p.evenVolume, EqPreset.of(p.eqPreset)),
            chaptersUrl = e.chaptersUrl,
            ambience = AmbienceChoice(p.ambience, p.ambienceVolume)
        )
    }
}
