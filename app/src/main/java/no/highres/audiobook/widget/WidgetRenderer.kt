package no.highres.audiobook.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.view.KeyEvent
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaButtonReceiver
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import no.highres.audiobook.MainActivity
import no.highres.audiobook.R

/** Draws [WidgetInfo] into every placed "Now playing" widget. */
@OptIn(UnstableApi::class)
object WidgetRenderer {
    private const val COVER_PX = 256

    /** The last cover drawn, so a play/pause redraw doesn't load the image again. */
    private var cachedCover: Pair<String, Bitmap?>? = null

    fun placedIds(context: Context): IntArray = AppWidgetManager.getInstance(context)
        .getAppWidgetIds(ComponentName(context, NowPlayingWidget::class.java))

    suspend fun update(context: Context, info: WidgetInfo) {
        val ids = placedIds(context)
        if (ids.isEmpty()) return
        val cover = loadCover(context, info.artwork)
        AppWidgetManager.getInstance(context).updateAppWidget(ids, views(context, info, cover))
    }

    private fun views(context: Context, info: WidgetInfo, cover: Bitmap?): RemoteViews {
        val v = RemoteViews(context.packageName, R.layout.widget_now_playing)
        val open = activity(context, MainActivity.ACTION_OPEN_PLAYER, 0)
        v.setOnClickPendingIntent(R.id.widget_root, open)
        v.setOnClickPendingIntent(R.id.widget_header, open)
        if (!info.hasItem) {
            v.setTextViewText(R.id.widget_title, context.getString(R.string.app_name))
            v.setTextViewText(R.id.widget_subtitle, context.getString(R.string.widget_nothing_playing))
            v.setViewVisibility(R.id.widget_controls, View.GONE)
            v.setViewVisibility(R.id.widget_cover, View.GONE)
            return v
        }
        v.setTextViewText(R.id.widget_title, info.title)
        v.setTextViewText(R.id.widget_subtitle, info.subtitle)
        v.setViewVisibility(R.id.widget_controls, View.VISIBLE)
        if (cover != null) {
            v.setImageViewBitmap(R.id.widget_cover, cover)
            v.setViewVisibility(R.id.widget_cover, View.VISIBLE)
        } else {
            v.setViewVisibility(R.id.widget_cover, View.GONE)
        }

        v.setTextViewText(R.id.widget_back, context.getString(R.string.skip_back_label, info.skipBackSec))
        v.setContentDescription(
            R.id.widget_back,
            context.resources.getQuantityString(R.plurals.skip_back, info.skipBackSec, info.skipBackSec)
        )
        v.setOnClickPendingIntent(R.id.widget_back, broadcast(context, NowPlayingWidget.ACTION_SKIP_BACK, 1))

        v.setTextViewText(R.id.widget_forward, context.getString(R.string.skip_forward_label, info.skipForwardSec))
        v.setContentDescription(
            R.id.widget_forward,
            context.resources.getQuantityString(R.plurals.skip_forward, info.skipForwardSec, info.skipForwardSec)
        )
        v.setOnClickPendingIntent(R.id.widget_forward, broadcast(context, NowPlayingWidget.ACTION_SKIP_FORWARD, 2))

        v.setImageViewResource(
            R.id.widget_play,
            if (info.playing) R.drawable.ic_player_pause_filled else R.drawable.ic_player_play_filled
        )
        v.setContentDescription(
            R.id.widget_play,
            context.getString(if (info.playing) R.string.pause else R.string.play)
        )
        v.setOnClickPendingIntent(R.id.widget_play, playPause(context))

        val sleep = activity(context, MainActivity.ACTION_OPEN_SLEEP, 3)
        v.setViewVisibility(R.id.widget_sleep, if (info.sleepOn) View.GONE else View.VISIBLE)
        v.setViewVisibility(R.id.widget_sleep_on, if (info.sleepOn) View.VISIBLE else View.GONE)
        listOf(R.id.widget_sleep, R.id.widget_sleep_on).forEach {
            v.setContentDescription(it, context.getString(R.string.sleep_timer))
            v.setOnClickPendingIntent(it, sleep)
        }
        return v
    }

    /**
     * Play/pause goes the way a headset's button does, through Media3's media button receiver: a closed app then
     * starts its playback service and notification, and continues the last book or episode.
     */
    private fun playPause(context: Context): PendingIntent {
        val intent = Intent(Intent.ACTION_MEDIA_BUTTON)
            .setComponent(ComponentName(context, MediaButtonReceiver::class.java))
            .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
    }

    private fun broadcast(context: Context, action: String, code: Int): PendingIntent = PendingIntent.getBroadcast(
        context,
        code,
        Intent(context, NowPlayingWidget::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun activity(context: Context, action: String, code: Int): PendingIntent = PendingIntent.getActivity(
        context,
        code,
        Intent(context, MainActivity::class.java).setAction(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    /** A small bitmap of the cover (a file on the phone, or podcast art from the web), or null. */
    private suspend fun loadCover(context: Context, artwork: String?): Bitmap? {
        if (artwork == null) return null
        cachedCover?.let { (key, bitmap) -> if (key == artwork) return bitmap }
        val bitmap = withContext(Dispatchers.IO) {
            try {
                val request = ImageRequest.Builder(context)
                    .data(if (artwork.startsWith("http")) artwork else File(artwork))
                    .size(COVER_PX)
                    .allowHardware(false)
                    .build()
                (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
        // A web image that failed (offline) is tried again next time instead of being remembered as missing.
        if (bitmap != null || !artwork.startsWith("http")) cachedCover = artwork to bitmap
        return bitmap
    }
}
