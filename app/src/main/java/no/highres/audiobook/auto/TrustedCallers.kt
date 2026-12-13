package no.highres.audiobook.auto

/**
 * Who may browse the library (titles, authors, podcasts) and read covers: this app, the phone's own system
 * (System UI, Bluetooth), Android Auto and the Google assistant. Any other installed app is refused, so it can't
 * list what you listen to. Play, pause, seek and skip stay open to every controller (watches, headset apps);
 * only choosing what plays is limited ([mayChangeItems]).
 */
object TrustedCallers {
    /** Android Auto on the phone and in cars, the car's own media app, the assistant and the system's media UI. */
    val KNOWN: Set<String> = setOf(
        "com.google.android.projection.gearhead",
        "com.google.android.carassistant",
        "com.android.car.media",
        "com.google.android.googlequicksearchbox",
        "com.android.systemui",
        "com.android.bluetooth"
    )

    /** Packages that mean a car is connected: Android Auto and a car's own media app. */
    val CAR: Set<String> = setOf("com.google.android.projection.gearhead", "com.android.car.media")

    /** Uids below this belong to the system itself, not to installed apps (android.os.Process.FIRST_APPLICATION_UID). */
    private const val FIRST_APP_UID = 10_000

    /**
     * [trusted] is what Android says about the caller (a system app, or one allowed to control media).
     * [uid] is null when not known.
     */
    fun allowed(packageName: String?, ownPackage: String, trusted: Boolean, uid: Int? = null): Boolean = when {
        trusted -> true
        uid != null && uid < FIRST_APP_UID -> true
        packageName == null -> false
        packageName == ownPackage -> true
        else -> packageName in KNOWN
    }

    /**
     * Whether a controller may choose what plays (set or change the player's items), not just play, pause, seek
     * and skip. The same callers that may browse, plus a platform controller whose app Android doesn't name
     * ([legacyPackage]): on older Android that is how System UI, Bluetooth and the car reach the session.
     */
    fun mayChangeItems(
        packageName: String?,
        ownPackage: String,
        trusted: Boolean,
        uid: Int?,
        legacyPackage: String
    ): Boolean = packageName == legacyPackage || allowed(packageName, ownPackage, trusted, uid)
}
