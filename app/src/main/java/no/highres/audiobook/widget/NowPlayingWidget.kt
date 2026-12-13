package no.highres.audiobook.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.launch
import no.highres.audiobook.AudiobookApp

/**
 * The "Now playing" home-screen widget. Android asks it to draw when it is placed; after that the app redraws it
 * whenever what it shows changes ([no.highres.audiobook.AppContainer.startWidgetWatcher]). Skip taps arrive here.
 */
class NowPlayingWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val container = (context.applicationContext as AudiobookApp).container
        val pending = goAsync()
        container.appScope.launch {
            try {
                container.startWidgetWatcher()
                WidgetRenderer.update(context, container.widgetInfoNow())
            } finally {
                pending.finish()
            }
        }
    }

    override fun onDisabled(context: Context) {
        (context.applicationContext as AudiobookApp).container.stopWidgetWatcher()
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val action = intent.action
        if (action != ACTION_SKIP_BACK && action != ACTION_SKIP_FORWARD) return
        val container = (context.applicationContext as AudiobookApp).container
        val engine = container.engine
        val back = action == ACTION_SKIP_BACK
        if (engine.loadedId() != null) {
            if (back) engine.skipBack() else engine.skipForward()
            return
        }
        // Nothing loaded (the app was closed): load what the widget shows, paused, then move it.
        val pending = goAsync()
        container.appScope.launch {
            try {
                val id = container.listening.lastPlayableId()
                if (id != null && engine.load(id, play = false)) {
                    if (back) engine.skipBack() else engine.skipForward()
                    // Written before the receiver finishes, or Android may stop the app first and lose the skip.
                    engine.saveNowAndWait()
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_SKIP_BACK = "no.highres.audiobook.widget.SKIP_BACK"
        const val ACTION_SKIP_FORWARD = "no.highres.audiobook.widget.SKIP_FORWARD"
    }
}
