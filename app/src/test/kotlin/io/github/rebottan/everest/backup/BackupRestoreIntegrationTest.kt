package io.github.rebottan.everest.backup

import io.github.rebottan.everest.XmApplication
import io.github.rebottan.everest.core.download.DownloadState
import io.github.rebottan.everest.core.download.DownloadStore
import io.github.rebottan.everest.core.download.DownloadTask
import io.github.rebottan.everest.core.media.BookmarkEntry
import io.github.rebottan.everest.core.media.BookmarkSource
import io.github.rebottan.everest.core.media.ListenRecord
import io.github.rebottan.everest.settings.AppearanceState
import io.github.rebottan.everest.settings.ThemeMode
import io.github.rebottan.everest.ui.screens.backupErrorMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = XmApplication::class, sdk = [34])
class BackupRestoreIntegrationTest {
    @Before
    fun setMainDispatcher() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun resetMainDispatcher() {
        Dispatchers.resetMain()
    }

    @Test
    fun failedRestoreKeepsEarlierSectionsReportsFallbackAndRetryCompletes() =
        runBlocking {
            val app = RuntimeEnvironment.getApplication() as XmApplication
            val oldListen =
                ListenRecord(
                    albumId = "album-old",
                    albumTitle = "旧专辑",
                    anchor = "旧作者",
                    coverUrl = null,
                    trackId = "track-old",
                    trackTitle = "旧集",
                    durationMs = 60_000L,
                    positionMs = 1_000L,
                    playedAtMs = 100L,
                )
            app.listens.replaceAll(listOf(oldListen))
            app.appearance.setThemeMode(ThemeMode.Light)

            val newListen =
                ListenRecord(
                    albumId = "album-new",
                    albumTitle = "新专辑",
                    anchor = "新作者",
                    coverUrl = "https://img/new.jpg",
                    trackId = "track-new",
                    trackTitle = "新集",
                    durationMs = 90_000L,
                    positionMs = 2_000L,
                    playedAtMs = 200L,
                )
            val newBookmark =
                BookmarkEntry(
                    albumId = "album-new",
                    trackId = "track-new",
                    positionMs = 2_000L,
                    createdAtMs = 200L,
                    note = "新书签",
                    source = BookmarkSource("新专辑", "新集", "新作者", "https://img/new.jpg"),
                    named = true,
                )
            val newDownload =
                DownloadTask(
                    trackId = "track-new",
                    taskId = "task-1",
                    albumId = "album-new",
                    albumTitle = "新专辑",
                    title = "新集",
                    index = 0,
                    albumTotal = 1,
                    durationSeconds = 90.0,
                    state = DownloadState.Paused,
                    bytes = 1234L,
                    totalBytes = 9000L,
                    file = "track-new.mp3",
                    accountIdentity = "acct",
                    receiptId = "receipt-1",
                    error = null,
                    createdAt = 300L,
                    coverUrl = "https://img/new.jpg",
                    confirmedSeconds = 90,
                )
            val store = DownloadStore(File(app.filesDir, "test-downloads.json"))
            val settings =
                BackupSettingsPayload(
                    appearance =
                        AppearanceState(
                            themeMode = ThemeMode.Dark,
                            seedColor = null,
                            oledBlack = false,
                            textScale = 1.25f,
                            dynamicColor = false,
                        ),
                    autoCheckUpdates = null,
                    episodeCacheLimit = null,
                    albumSkips = null,
                    albumAudio = null,
                    glossaries = null,
                    autoTranscribe = null,
                    aiConfig = null,
                )
            val bytes =
                ByteArrayOutputStream()
                    .also { output ->
                        BackupArchive.encodeToStream(
                            output = output,
                            versionName = "0.1.0",
                            exportTimeIso = "2026-12-26T00:00:00Z",
                            downloadRoot = app.downloads.downloadDirectory.absolutePath,
                            settings = settings,
                            listens = listOf(newListen),
                            bookmarks = listOf(newBookmark),
                            downloads = store.encodeTasks(listOf(newDownload)),
                            accounts = null,
                        )
                    }.toByteArray()

            val bookmarkDb = File(app.noBackupFilesDir, "playback-bookmarks.db")
            listOf("", "-wal", "-shm", "-journal").forEach { suffix -> File(bookmarkDb.path + suffix).delete() }
            assertTrue(bookmarkDb.mkdirs())

            val firstFile = File(app.cacheDir, "first-backup.zip").apply { writeBytes(bytes) }
            val draft = app.backup.inspect(firstFile.inputStream())
            val inspectedFile = app.cacheDir.listFiles().orEmpty().single { it.name.startsWith("backup_inspect_") }
            var failure: Throwable? = null
            try {
                app.backup.restore(draft)
            } catch (error: Throwable) {
                failure = error
            }

            assertNotNull(failure)
            assertFalse(inspectedFile.exists())
            assertEquals(ThemeMode.Dark, app.appearance.state.value.themeMode)
            assertEquals(1.25f, app.appearance.state.value.textScale)
            assertEquals(listOf(newListen), app.listens.exportAll())
            assertEquals(0, app.downloads.exportTasksJson().size)
            assertTrue(bookmarkDb.isDirectory)
            val texts = BackupError.entries.associateWith { "mapped-$it" }
            assertEquals("fallback-restore", backupErrorMessage(failure!!, texts, "fallback-restore"))

            assertTrue(bookmarkDb.delete())
            val retryFile = File(app.cacheDir, "retry-backup.zip").apply { writeBytes(bytes) }
            val retried = app.backup.inspect(retryFile.inputStream())
            app.backup.restore(retried)

            assertFalse(retried.archiveFile!!.exists())
            assertEquals(listOf(newListen), app.listens.exportAll())
            assertEquals(listOf(newBookmark), app.bookmarks.all())
            assertEquals(listOf(newDownload), app.downloads.decodeTasksJson(app.downloads.exportTasksJson()))
        }
}
