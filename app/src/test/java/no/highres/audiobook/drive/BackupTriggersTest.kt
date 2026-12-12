package no.highres.audiobook.drive

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class BackupTriggersTest {
    @Test
    fun equalEmissionsWhileListeningScheduleNothing() =
        runTest {
            // Room re-emits the same key after every position save (every 5 s while listening).
            val key = flow {
                repeat(20) {
                    emit(listOf("book-a" to 0L))
                    delay(5_000)
                }
            }
            assertEquals(emptyList<Any>(), key.backupTriggers(2_000).toList())
        }

    @Test
    fun aRealChangeSchedulesOneBackup() =
        runTest {
            val key = flow {
                emit(listOf("book-a" to 0L))
                delay(5_000)
                emit(listOf("book-a" to 0L))
                delay(5_000)
                emit(listOf("book-a" to 1L))
                delay(5_000)
                emit(listOf("book-a" to 1L))
            }
            assertEquals(listOf(listOf("book-a" to 1L)), key.backupTriggers(2_000).toList())
        }

    @Test
    fun quickChangesAreCoalesced() =
        runTest {
            val key = flow {
                emit(0)
                delay(5_000)
                emit(1)
                delay(500)
                emit(2)
                delay(500)
                emit(3)
            }
            assertEquals(listOf(3), key.backupTriggers(2_000).toList())
        }

    @Test
    fun aChangeMissedLastTimeIsCaughtAtStart() =
        runTest {
            // The app was closed seconds after a change, before it was backed up: the first value differs.
            val key = flow { emit(listOf("book-a" to 2L)) }
            val saved = backupFingerprint(listOf("book-a" to 1L))
            val out = key.backupTriggers(2_000) { backupFingerprint(it) == saved }.toList()
            assertEquals(listOf(listOf("book-a" to 2L)), out)
        }

    @Test
    fun aFirstValueAlreadyBackedUpIsSkipped() =
        runTest {
            val key = flow { emit(listOf("book-a" to 1L)) }
            val saved = backupFingerprint(listOf("book-a" to 1L))
            assertEquals(emptyList<Any>(), key.backupTriggers(2_000) { backupFingerprint(it) == saved }.toList())
        }
}
