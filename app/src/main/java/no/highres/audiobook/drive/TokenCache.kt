package no.highres.audiobook.drive

/**
 * Keeps the last Drive access token in memory for a while, so an upload of many 8 MB pieces doesn't ask Google
 * Play services for a token before every request. Google's tokens last an hour; this keeps one well short of that.
 */
class TokenCache(private val now: () -> Long = System::currentTimeMillis) {
    private var token: String? = null
    private var expiresAt = 0L

    @Synchronized
    fun get(): String? = token?.takeIf { now() < expiresAt }

    @Synchronized
    fun put(value: String) {
        token = value
        expiresAt = now() + LIFETIME_MS
    }

    @Synchronized
    fun clear() {
        token = null
        expiresAt = 0L
    }

    companion object {
        const val LIFETIME_MS = 40 * 60_000L
    }
}
