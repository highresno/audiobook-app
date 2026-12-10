package no.highres.audiobook.drive

import java.io.File
import java.security.MessageDigest

/** MD5 as lowercase hex, the same format Google Drive reports in `md5Checksum`. */
object Md5 {
    fun of(file: File): String {
        val md = MessageDigest.getInstance("MD5")
        file.inputStream().use { input ->
            val buf = ByteArray(1024 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun matches(local: String?, remote: String?): Boolean =
        !local.isNullOrBlank() && !remote.isNullOrBlank() && local.equals(remote, ignoreCase = true)
}
