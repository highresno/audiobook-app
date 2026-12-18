package no.highres.audiobook.player

/**
 * What the engine tells the ambience: which one goes with the loaded item and how loud ([show]), whether the
 * narration plays ([setPlaying]), and the sleep timer's fade ([setFade]). All calls on the main thread.
 */
interface AmbienceOutput {
    /** [ambience] null means none. [gain] is the slider levelled to the book (0–1), before the fade. */
    fun show(ambience: Ambience?, gain: Float)

    fun setPlaying(playing: Boolean)

    fun setFade(fade: Float)

    fun release()

    /** No ambience at all: for tests, and anything that plays without the app's service. */
    object None : AmbienceOutput {
        override fun show(ambience: Ambience?, gain: Float) = Unit

        override fun setPlaying(playing: Boolean) = Unit

        override fun setFade(fade: Float) = Unit

        override fun release() = Unit
    }
}
