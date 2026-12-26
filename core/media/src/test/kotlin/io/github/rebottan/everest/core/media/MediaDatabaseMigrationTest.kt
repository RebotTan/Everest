package io.github.rebottan.everest.core.media

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MediaDatabaseMigrationTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Test
    fun listenHistoryFromVersion2KeepsRowsAndAddsLaterColumns() =
        runBlocking {
            createLegacyDatabase(
                context,
                LISTEN_DB,
                2,
                """
                CREATE TABLE listens (
                    album TEXT NOT NULL,
                    album_title TEXT NOT NULL,
                    anchor TEXT NOT NULL,
                    cover TEXT,
                    track TEXT NOT NULL,
                    track_title TEXT NOT NULL,
                    duration_ms INTEGER NOT NULL,
                    position_ms INTEGER NOT NULL,
                    played_ms INTEGER NOT NULL,
                    PRIMARY KEY (album)
                )
                """.trimIndent(),
                "CREATE INDEX listens_by_time ON listens(played_ms)",
                "INSERT INTO listens (album, album_title, anchor, cover, track, track_title, duration_ms, position_ms, played_ms) " +
                    "VALUES ('album-1', '专辑', '作者', 'https://cover/1.jpg', 'track-1', '第一集', 60000, 30000, 1000)",
            )

            val store = ListenHistoryStore(context)
            val migrated = store.exportAll()

            assertEquals(5, userVersion(context, LISTEN_DB))
            assertEquals(listOf(oldListenRecord()), migrated)
            assertEquals(
                setOf(
                    "album",
                    "album_title",
                    "anchor",
                    "cover",
                    "track",
                    "track_title",
                    "duration_ms",
                    "position_ms",
                    "played_ms",
                    "kind",
                    "item",
                    "source",
                    "queue",
                ),
                columns(context, LISTEN_DB, "listens").toSet(),
            )

            val replacement =
                listOf(
                    ListenRecord("album-1", "专辑", "作者", "https://cover/1.jpg", "track-1", "第二集", 60000, 20000, 3000),
                    ListenRecord("album-2", "新专辑", "新作者", null, "track-2", "第一集", 90000, 100, 2000),
                )
            store.replaceAll(replacement)
            assertEquals(replacement, store.exportAll())
        }

    @Test
    fun listenHistoryFromVersion3KeepsRowsAndAddsSourceAndQueue() =
        runBlocking {
            createLegacyDatabase(
                context,
                LISTEN_DB,
                3,
                """
                CREATE TABLE listens (
                    album TEXT NOT NULL,
                    album_title TEXT NOT NULL,
                    anchor TEXT NOT NULL,
                    cover TEXT,
                    track TEXT NOT NULL,
                    track_title TEXT NOT NULL,
                    duration_ms INTEGER NOT NULL,
                    position_ms INTEGER NOT NULL,
                    played_ms INTEGER NOT NULL,
                    kind TEXT NOT NULL DEFAULT 'episode',
                    item TEXT,
                    PRIMARY KEY (album)
                )
                """.trimIndent(),
                "CREATE INDEX listens_by_time ON listens(played_ms)",
                "INSERT INTO listens (album, album_title, anchor, cover, track, track_title, duration_ms, position_ms, played_ms, kind) " +
                    "VALUES ('album-1', '专辑', '作者', 'https://cover/1.jpg', 'track-1', '第一集', 60000, 30000, 1000, 'episode')",
            )

            val migrated = ListenHistoryStore(context).exportAll()

            assertEquals(5, userVersion(context, LISTEN_DB))
            assertEquals(listOf(oldListenRecord()), migrated)
            assertTrue(columns(context, LISTEN_DB, "listens").containsAll(listOf("source", "queue")))
        }

    @Test
    fun listenHistoryFromVersion4KeepsRows() =
        runBlocking {
            createLegacyDatabase(
                context,
                LISTEN_DB,
                4,
                """
                CREATE TABLE listens (
                    album TEXT NOT NULL,
                    album_title TEXT NOT NULL,
                    anchor TEXT NOT NULL,
                    cover TEXT,
                    track TEXT NOT NULL,
                    track_title TEXT NOT NULL,
                    duration_ms INTEGER NOT NULL,
                    position_ms INTEGER NOT NULL,
                    played_ms INTEGER NOT NULL,
                    kind TEXT NOT NULL DEFAULT 'episode',
                    item TEXT,
                    source TEXT,
                    queue TEXT,
                    PRIMARY KEY (album)
                )
                """.trimIndent(),
                "CREATE INDEX listens_by_time ON listens(played_ms)",
                "INSERT INTO listens (album, album_title, anchor, cover, track, track_title, duration_ms, position_ms, played_ms) " +
                    "VALUES ('album-1', '专辑', '作者', 'https://cover/1.jpg', 'track-1', '第一集', 60000, 30000, 1000)",
            )

            val migrated = ListenHistoryStore(context).exportAll()

            assertEquals(5, userVersion(context, LISTEN_DB))
            assertEquals(listOf(oldListenRecord()), migrated)
        }

    @Test
    fun bookmarksFromVersion1MigrateToDeviceListAndKeepRows() =
        runBlocking {
            createLegacyDatabase(
                context,
                BOOKMARK_DB,
                1,
                """
                CREATE TABLE bookmarks (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    account TEXT NOT NULL,
                    album TEXT NOT NULL,
                    track TEXT NOT NULL,
                    position_ms INTEGER NOT NULL,
                    created_ms INTEGER NOT NULL,
                    note TEXT NOT NULL
                )
                """.trimIndent(),
                "CREATE INDEX bookmarks_by_episode ON bookmarks(account, album, track, created_ms DESC, id DESC)",
                "INSERT INTO bookmarks (account, album, track, position_ms, created_ms, note) VALUES ('acct-1', 'album-1', 'track-1', 12000, 5000, '旧书签')",
            )

            val store = PlaybackBookmarkStore(context)
            val entries = store.all()

            assertEquals(3, userVersion(context, BOOKMARK_DB))
            assertEquals(
                listOf(
                    BookmarkEntry(
                        albumId = "album-1",
                        trackId = "track-1",
                        positionMs = 12000,
                        createdAtMs = 5000,
                        note = "旧书签",
                        source = BookmarkSource("", "", "", null),
                        named = false,
                    ),
                ),
                entries,
            )
            val bookmarkColumns = columns(context, BOOKMARK_DB, "bookmarks")
            assertFalse(bookmarkColumns.contains("account"))
            assertTrue(bookmarkColumns.containsAll(listOf("album_title", "track_title", "anchor", "cover")))
            assertEquals(1L, store.list(BookmarkEpisode("album-1", "track-1")).single().id)

            val replacement =
                listOf(
                    BookmarkEntry(
                        albumId = "album-2",
                        trackId = "track-2",
                        positionMs = 9000,
                        createdAtMs = 8000,
                        note = "新书签",
                        source = BookmarkSource("新专辑", "第二集", "作者", "https://cover/2.jpg"),
                        named = true,
                    ),
                )
            store.replaceAll(replacement)
            assertEquals(replacement, store.all())
        }

    @Test
    fun bookmarksFromVersion2KeepNamesAndDropAccount() =
        runBlocking {
            createLegacyDatabase(
                context,
                BOOKMARK_DB,
                2,
                """
                CREATE TABLE bookmarks (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    account TEXT NOT NULL,
                    album TEXT NOT NULL,
                    track TEXT NOT NULL,
                    position_ms INTEGER NOT NULL,
                    created_ms INTEGER NOT NULL,
                    note TEXT NOT NULL,
                    album_title TEXT NOT NULL DEFAULT '',
                    track_title TEXT NOT NULL DEFAULT '',
                    anchor TEXT NOT NULL DEFAULT '',
                    cover TEXT
                )
                """.trimIndent(),
                "CREATE INDEX bookmarks_by_episode ON bookmarks(account, album, track, created_ms DESC, id DESC)",
                "INSERT INTO bookmarks (account, album, track, position_ms, created_ms, note, album_title, track_title, anchor, cover) " +
                    "VALUES ('acct-1', 'album-1', 'track-1', 100, 1000, '已命名', '专辑', '第一集', '作者', 'https://cover/1.jpg')",
                "INSERT INTO bookmarks (account, album, track, position_ms, created_ms, note) " +
                    "VALUES ('acct-1', 'album-1', 'track-2', 200, 2000, '未命名')",
            )

            val store = PlaybackBookmarkStore(context)
            val entries = store.all()

            assertEquals(3, userVersion(context, BOOKMARK_DB))
            assertEquals(2, entries.size)
            assertEquals("未命名", entries[0].note)
            assertFalse(entries[0].named)
            assertNull(entries[0].source.coverUrl)
            assertEquals("已命名", entries[1].note)
            assertTrue(entries[1].named)
            assertEquals("https://cover/1.jpg", entries[1].source.coverUrl)
            assertEquals("专辑", entries[1].source.albumTitle)
            assertEquals(1L, store.list(BookmarkEpisode("album-1", "track-1")).single().id)
            assertFalse(columns(context, BOOKMARK_DB, "bookmarks").contains("account"))
        }

    @Test
    fun progressFromVersion1AddsFinishedAndKeepsRows() =
        runBlocking {
            createLegacyDatabase(
                context,
                PROGRESS_DB,
                1,
                """
                CREATE TABLE progress (
                    account TEXT NOT NULL,
                    track TEXT NOT NULL,
                    position_ms INTEGER NOT NULL,
                    observed_at_ms INTEGER NOT NULL,
                    PRIMARY KEY (account, track)
                )
                """.trimIndent(),
                "CREATE INDEX progress_by_account ON progress(account)",
                "INSERT INTO progress (account, track, position_ms, observed_at_ms) VALUES ('acct-1', 'track-1', 45000, 1700)",
            )

            val store = PlaybackProgressStore(context)
            val migrated = store.latest("acct-1", "track-1")

            assertEquals(2, userVersion(context, PROGRESS_DB))
            assertNotNull(migrated)
            assertEquals(45000L, migrated!!.positionMs)
            assertEquals(1700L, migrated.observedAtMs)
            assertFalse(migrated.finished)
            assertTrue(columns(context, PROGRESS_DB, "progress").contains("finished"))

            assertTrue(store.save("acct-1", "track-1", PlaybackProgress(45000, 1800, finished = true)))
            assertEquals(PlaybackProgress(45000, 1800, finished = true), store.latest("acct-1", "track-1"))
        }

    @Test
    fun historyUploadStorePersistsConsentAndPendingQueue() =
        runBlocking {
            val first = HistoryUploadStore(context)
            assertFalse(first.readConsent())

            first.saveConsent(true)
            assertTrue(first.readConsent())

            val observation = HistoryObservation("acct-hash", "album-1", "track-1", 1234, 10_000, 20_000, 1)
            first.record(observation)
            first.record(observation.copy(endedAtMs = 30_000, positionMs = 2000))

            val pending = first.pending("acct-hash")
            assertEquals(1, pending.size)
            assertEquals(observation.copy(endedAtMs = 30_000, positionMs = 2000), pending.single().observation)
            assertFalse(pending.single().attempted)
            assertEquals(9, columns(context, HISTORY_DB, "pending").size)
            assertEquals(listOf("id", "enabled"), columns(context, HISTORY_DB, "consent"))
            assertEquals(1, userVersion(context, HISTORY_DB))

            assertTrue(first.markAttempted(pending.single().id, manual = false))
            assertFalse(first.markAttempted(pending.single().id, manual = false))
            assertTrue(first.markAttempted(pending.single().id, manual = true))

            val reopened = HistoryUploadStore(context)
            assertTrue(reopened.readConsent())
            val afterRestart = reopened.pending("acct-hash")
            assertEquals(1, afterRestart.size)
            assertTrue(afterRestart.single().attempted)

            reopened.acknowledge(afterRestart.single().id)
            assertTrue(reopened.pending("acct-hash").isEmpty())
        }

    private fun oldListenRecord() =
        ListenRecord(
            albumId = "album-1",
            albumTitle = "专辑",
            anchor = "作者",
            coverUrl = "https://cover/1.jpg",
            trackId = "track-1",
            trackTitle = "第一集",
            durationMs = 60000,
            positionMs = 30000,
            playedAtMs = 1000,
        )

    private fun createLegacyDatabase(
        context: Context,
        name: String,
        version: Int,
        vararg sql: String,
    ) {
        val file = File(context.noBackupFilesDir, name)
        file.parentFile?.mkdirs()
        file.delete()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            sql.forEach(db::execSQL)
            db.version = version
        }
    }

    private fun columns(
        context: Context,
        name: String,
        table: String,
    ): List<String> =
        openReadOnly(context, name).use { db ->
            db.rawQuery("PRAGMA table_info($table)", null).use { cursor ->
                buildList {
                    while (cursor.moveToNext()) add(cursor.getString(1))
                }
            }
        }

    private fun userVersion(
        context: Context,
        name: String,
    ): Int = openReadOnly(context, name).use { it.version }

    private fun openReadOnly(
        context: Context,
        name: String,
    ): SQLiteDatabase = SQLiteDatabase.openDatabase(File(context.noBackupFilesDir, name).absolutePath, null, SQLiteDatabase.OPEN_READONLY)

    private companion object {
        const val LISTEN_DB = "listen-history.db"
        const val BOOKMARK_DB = "playback-bookmarks.db"
        const val PROGRESS_DB = "playback-progress.db"
        const val HISTORY_DB = "history-upload.db"
    }
}
