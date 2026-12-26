package io.github.rebottan.everest.backup

import io.github.rebottan.everest.core.account.AccountRecord
import io.github.rebottan.everest.core.account.AccountSnapshot
import io.github.rebottan.everest.core.ai.AiConfig
import io.github.rebottan.everest.core.ai.AiProviderType
import io.github.rebottan.everest.core.download.DownloadState
import io.github.rebottan.everest.core.download.DownloadStore
import io.github.rebottan.everest.core.download.DownloadTask
import io.github.rebottan.everest.core.media.AlbumAudio
import io.github.rebottan.everest.core.media.BookmarkEntry
import io.github.rebottan.everest.core.media.BookmarkSource
import io.github.rebottan.everest.core.media.ListenRecord
import io.github.rebottan.everest.core.model.AlbumSkip
import io.github.rebottan.everest.core.model.Credentials
import io.github.rebottan.everest.core.model.Quota
import io.github.rebottan.everest.core.speech.AlbumGlossary
import io.github.rebottan.everest.core.speech.GlossaryEntry
import io.github.rebottan.everest.core.speech.GlossaryPronoun
import io.github.rebottan.everest.settings.AppearanceState
import io.github.rebottan.everest.settings.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipFile
import kotlin.time.Instant

class BackupArchiveRoundTripTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val downloadRoot = "/storage/emulated/0/Android/data/everest/files/Music/Everest"

    @Test
    fun fullArchiveRoundTripsSettingsLibraryAndAccounts() {
        val credentials = Credentials("123456&abcdef", "device-1")
        val quota = Quota(remainingSeconds = 3600L, newDevice = false, checkedAt = Instant.fromEpochMilliseconds(5000L))
        val account =
            AccountRecord(
                identity = credentials.identity,
                uid = credentials.uid,
                deviceHint = "…ice-1",
                credentials = credentials,
                quota = quota,
                rewardPaused = true,
            )
        val accounts = AccountSnapshot(records = listOf(account), primaryIdentity = credentials.identity, autoClaim = true)
        val settings =
            BackupSettingsPayload(
                appearance =
                    AppearanceState(
                        themeMode = ThemeMode.Dark,
                        seedColor = 0xFF336699L,
                        oledBlack = true,
                        textScale = 1.25f,
                        dynamicColor = true,
                    ),
                autoCheckUpdates = false,
                episodeCacheLimit = 2048L,
                albumSkips = mapOf("album-1" to AlbumSkip(introSeconds = 15, outroSeconds = 30)),
                albumAudio = mapOf("album-1" to AlbumAudio(speed = 1.25f, volume = 0.8f)),
                glossaries =
                    listOf(
                        AlbumGlossary(
                            albumId = "album-1",
                            albumTitle = "专辑一",
                            entries =
                                listOf(
                                    GlossaryEntry(
                                        term = "行者",
                                        aliases = listOf("xingzhe"),
                                        nicknames = listOf("老行"),
                                        strict = true,
                                        pronoun = GlossaryPronoun.He,
                                        protagonist = true,
                                    ),
                                ),
                            updatedAtMs = 1234L,
                        ),
                    ),
                autoTranscribe = true,
                aiConfig =
                    AiConfig(
                        enabled = true,
                        provider = AiProviderType.Anthropic,
                        baseUrl = "https://api.example.com/",
                        apiKey = "sk-secret",
                        model = "claude-test",
                        cachedModels = listOf("m1", "m2"),
                        thinkingEnabled = true,
                        asrRefineAutoEnabled = true,
                        lastTestLatencyMs = 321L,
                    ),
            )
        val listens =
            listOf(
                ListenRecord(
                    albumId = "album-1",
                    albumTitle = "专辑一",
                    anchor = "作者甲",
                    coverUrl = "https://img/a.jpg",
                    trackId = "track-1",
                    trackTitle = "第一集",
                    durationMs = 60_000L,
                    positionMs = 12_000L,
                    playedAtMs = 1111L,
                ),
                ListenRecord(
                    albumId = "album-2",
                    albumTitle = "专辑二",
                    anchor = "作者乙",
                    coverUrl = null,
                    trackId = "track-2",
                    trackTitle = "第二集",
                    durationMs = 90_000L,
                    positionMs = 30_000L,
                    playedAtMs = 2222L,
                ),
            )
        val bookmarks =
            listOf(
                BookmarkEntry(
                    albumId = "album-1",
                    trackId = "track-1",
                    positionMs = 12_000L,
                    createdAtMs = 2000L,
                    note = "笔记一",
                    source = BookmarkSource("专辑一", "第一集", "作者甲", "https://img/a.jpg"),
                    named = true,
                ),
                BookmarkEntry(
                    albumId = "album-2",
                    trackId = "track-2",
                    positionMs = 30_000L,
                    createdAtMs = 3000L,
                    note = "",
                    source = BookmarkSource("专辑二", "第二集", "作者乙", null),
                    named = false,
                ),
            )
        val store = DownloadStore(temp.newFile("downloads.json"))
        val downloads =
            listOf(
                DownloadTask(
                    trackId = "track-1",
                    taskId = "task-1",
                    albumId = "album-1",
                    albumTitle = "专辑一",
                    title = "第一集",
                    index = 0,
                    albumTotal = 2,
                    durationSeconds = 60.0,
                    state = DownloadState.Paused,
                    bytes = 1234L,
                    totalBytes = 9000L,
                    file = "track-1.mp3",
                    accountIdentity = "acct",
                    receiptId = "receipt-1",
                    error = null,
                    createdAt = 300L,
                    coverUrl = "https://img/a.jpg",
                    confirmedSeconds = 60,
                ),
                DownloadTask(
                    trackId = "track-2",
                    taskId = "task-2",
                    albumId = "album-2",
                    albumTitle = "专辑二",
                    title = "第二集",
                    index = 1,
                    albumTotal = 2,
                    durationSeconds = 90.0,
                    state = DownloadState.Completed,
                    bytes = 9000L,
                    totalBytes = 9000L,
                    file = "track-2.mp3",
                    accountIdentity = null,
                    receiptId = null,
                    error = null,
                    createdAt = 400L,
                    coverUrl = null,
                    confirmedSeconds = 90,
                ),
            )
        val archiveFile =
            File(temp.root, "full.zip").apply {
                writeBytes(
                    archiveBytes(
                        settings = settings,
                        listens = listens,
                        bookmarks = bookmarks,
                        downloads = store.encodeTasks(downloads),
                        accounts = accounts,
                    ),
                )
            }

        val draft = BackupArchive.inspectFile(archiveFile, downloadRoot, store::decodeTasks)

        val preview = draft.preview
        assertEquals("2026-12-26T00:00:00Z", preview.exportTime)
        assertEquals("0.1.0", preview.versionName)
        assertTrue(preview.hasSettings)
        assertEquals(1, preview.glossaryCount)
        assertEquals(2, preview.historyCount)
        assertEquals(2, preview.bookmarkCount)
        assertEquals(2, preview.downloadCount)
        assertEquals(1, preview.accountCount)
        assertTrue(preview.includeLogins)
        assertEquals(downloadRoot, preview.downloadRoot)
        assertFalse(preview.remapsDownloadFolder)
        assertEquals(settings, draft.settings)
        assertEquals(listens, draft.listens)
        assertEquals(bookmarks, draft.bookmarks)
        assertEquals(downloads, draft.downloads)

        val restoredAccounts = assertNotNull(draft.accounts).let { draft.accounts!! }
        assertEquals(credentials.identity, restoredAccounts.primaryIdentity)
        assertTrue(restoredAccounts.autoClaim)
        val restored = restoredAccounts.records.single()
        assertEquals(credentials.identity, restored.identity)
        assertEquals(credentials.uid, restored.uid)
        assertEquals("…ice-1", restored.deviceHint)
        assertTrue(restored.rewardPaused)
        val restoredCredentials = assertNotNull(restored.credentials).let { restored.credentials!! }
        assertEquals("123456&abcdef", restoredCredentials.token)
        assertEquals("device-1", restoredCredentials.deviceId)
        assertEquals(3600L, restored.quota.remainingSeconds)
        assertFalse(restored.quota.newDevice)
        assertEquals(Instant.fromEpochMilliseconds(5000L), restored.quota.checkedAt)

        draft.cleanup()
        assertFalse(archiveFile.exists())
        draft.cleanup()
        assertFalse(archiveFile.exists())
    }

    @Test
    fun archiveWithoutAccountsOmitsLoginsAndFlagsDownloadFolderRemap() {
        val store = DownloadStore(temp.newFile("downloads.json"))
        val task =
            DownloadTask(
                trackId = "track-1",
                taskId = "task-1",
                albumId = "album-1",
                albumTitle = "专辑一",
                title = "第一集",
                index = null,
                albumTotal = 1,
                durationSeconds = 60.0,
                state = DownloadState.Failed,
                error = "network",
                createdAt = 300L,
            )
        val settings =
            BackupSettingsPayload(
                appearance = null,
                autoCheckUpdates = true,
                episodeCacheLimit = null,
                albumSkips = null,
                albumAudio = null,
                glossaries = null,
            )
        val archiveFile =
            File(temp.root, "no-accounts.zip").apply {
                writeBytes(
                    archiveBytes(
                        settings = settings,
                        listens = emptyList(),
                        bookmarks = emptyList(),
                        downloads = store.encodeTasks(listOf(task)),
                        accounts = null,
                    ),
                )
            }
        val entries =
            ZipFile(archiveFile).use { zip ->
                zip
                    .entries()
                    .asSequence()
                    .map { it.name }
                    .toList()
            }
        assertFalse("account.json" in entries)

        val draft = BackupArchive.inspectFile(archiveFile, "/other/root", store::decodeTasks)

        assertFalse(draft.preview.includeLogins)
        assertEquals(0, draft.preview.accountCount)
        assertEquals(1, draft.preview.downloadCount)
        assertEquals(0, draft.preview.glossaryCount)
        assertEquals(0, draft.preview.historyCount)
        assertEquals(0, draft.preview.bookmarkCount)
        assertTrue(draft.preview.remapsDownloadFolder)
        assertNull(draft.accounts)
        assertEquals(listOf(task), draft.downloads)
        draft.cleanup()
    }

    private fun archiveBytes(
        settings: BackupSettingsPayload,
        listens: List<ListenRecord>,
        bookmarks: List<BookmarkEntry>,
        downloads: kotlinx.serialization.json.JsonArray,
        accounts: AccountSnapshot?,
    ): ByteArray {
        val output = ByteArrayOutputStream()
        BackupArchive.encodeToStream(
            output = output,
            versionName = "0.1.0",
            exportTimeIso = "2026-12-26T00:00:00Z",
            downloadRoot = downloadRoot,
            settings = settings,
            listens = listens,
            bookmarks = bookmarks,
            downloads = downloads,
            accounts = accounts,
        )
        return output.toByteArray()
    }
}
