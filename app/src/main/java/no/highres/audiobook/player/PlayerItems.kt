package no.highres.audiobook.player

/** Which media items the player holds. Pure, so it is unit tested. */
object PlayerItems {
    /**
     * Whether a request to set [requestedIds] can be skipped because the player already holds exactly them for the
     * item the engine has loaded. Media ids are "<item id>/<file index>".
     */
    fun alreadyLoaded(loadedItemId: String?, requestedIds: List<String>, playerIds: List<String>): Boolean {
        val id = loadedItemId ?: return false
        if (requestedIds.isEmpty()) return false
        return requestedIds.all { it.startsWith("$id/") } && requestedIds == playerIds
    }
}
