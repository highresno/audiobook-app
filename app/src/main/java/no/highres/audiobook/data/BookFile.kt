package no.highres.audiobook.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

@Entity(
    tableName = "book_files",
    primaryKeys = ["bookId", "index"],
    foreignKeys = [ForeignKey(Book::class, ["id"], ["bookId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("bookId")]
)
data class BookFile(
    val bookId: String,
    val index: Int,
    val name: String,
    val localPath: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val md5: String? = null,
    val driveFileId: String? = null,
    val uploadSessionUri: String? = null
)
