package no.highres.audiobook.drive

/**
 * The one rule that guards against losing a book: the phone's copy may only be deleted when Drive holds the same
 * file. Pure, so it is unit tested.
 */
object FreeUpCheck {
    /**
     * True only when Drive's copy exists, is not in the trash, has exactly [localSize] bytes and the same MD5 as
     * [localMd5]. A missing size or checksum on either side is never a match.
     */
    fun copyMatches(remote: DriveFile?, localSize: Long, localMd5: String?): Boolean =
        remote != null && !remote.trashed && remote.size == localSize && Md5.matches(localMd5, remote.md5)
}
