package no.highres.audiobook.widget

import no.highres.audiobook.player.PlayableItem

/**
 * What the home-screen widget shows: the item playing now, or the last one played. Only the fields the widget
 * draws, so it redraws on play/pause, a new item, an edit or the sleep timer, never on position ticks.
 */
data class WidgetInfo(
    val itemId: String?,
    val title: String,
    val subtitle: String,
    val artwork: String?,
    val playing: Boolean,
    val sleepOn: Boolean,
    val skipBackSec: Int,
    val skipForwardSec: Int
) {
    /** False before anything was ever played: the widget then shows the app's name and no controls. */
    val hasItem: Boolean get() = itemId != null

    companion object {
        fun of(item: PlayableItem?, playing: Boolean, sleepOn: Boolean, skipBackSec: Int, skipForwardSec: Int) =
            WidgetInfo(
                itemId = item?.id,
                title = item?.title.orEmpty(),
                subtitle = item?.subtitle.orEmpty(),
                artwork = item?.artwork,
                playing = item != null && playing,
                sleepOn = item != null && sleepOn,
                skipBackSec = skipBackSec,
                skipForwardSec = skipForwardSec
            )
    }
}
