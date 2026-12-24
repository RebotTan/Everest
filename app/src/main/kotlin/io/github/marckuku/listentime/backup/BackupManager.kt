package io.github.marckuku.listentime.backup

import io.github.marckuku.listentime.XmApplication
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Coordinates exporting and restoring Listen Time ZIP backups across audiobook settings, glossaries, library,
 * download records and (optionally) account logins. Playback and downloads are paused before restoring.
 */
class BackupManager(private val app: XmApplication) {
    suspend fun exportToStream(
        output: OutputStream,
        includeAccounts: Boolean,
    ) = withContext(Dispatchers.IO) {
        val settings = BackupSettingsPayload(
            appearance = app.appearance.state.value,
            autoCheckUpdates = app.updates.state.value.autoCheck,
            episodeCacheLimit = app.episodeCache.limit,
            albumSkips = app.albumSkips.exportAll(),
            albumAudio = app.albumAudio.exportAll(),
            glossaries = app.speech.glossaries.allModified(),
            autoTranscribe = app.speech.autoTranscribe.value,
            aiConfig = app.aiSettings.exportForBackup(includeApiKey = includeAccounts),
        )
        val listens = app.listens.exportAll()
        val bookmarks = app.bookmarks.all()
        val downloads = app.downloads.exportTasksJson()
        val accounts = if (includeAccounts) {
            app.accounts.load()
            app.accounts.exportSnapshot()
        } else {
            null
        }
        BackupArchive.encodeToStream(
            output = output,
            versionName = app.updates.versionLabel,
            exportTimeIso = Instant.now().toString(),
            downloadRoot = app.downloads.downloadDirectory.absolutePath,
            settings = settings,
            listens = listens,
            bookmarks = bookmarks,
            downloads = downloads,
            accounts = accounts,
        )
    }

    suspend fun inspect(input: InputStream): BackupDraft = withContext(Dispatchers.IO) {
        purgeStaleTempArchives()
        val tempFile = File.createTempFile(TempPrefix, ".zip", app.cacheDir)
        try {
            BackupArchive.copyBoundedToFile(input, tempFile)
            BackupArchive.inspectFile(
                archiveFile = tempFile,
                currentDownloadRoot = app.downloads.downloadDirectory.absolutePath,
                decodeDownloads = app.downloads::decodeTasksJson,
            )
        } catch (t: Throwable) {
            runCatching { tempFile.delete() }
            throw t
        }
    }

    suspend fun restore(draft: BackupDraft) = withContext(Dispatchers.IO) {
        try {
            // Stop live playback and active transfers before replacing local state.
            withContext(Dispatchers.Main) {
                app.arbiter.pause()
            }
            app.downloads.pauseAll()

            draft.settings?.let { s ->
                s.appearance?.let { a ->
                    app.appearance.setThemeMode(a.themeMode)
                    app.appearance.setSeedColor(a.seedColor)
                    app.appearance.setOledBlack(a.oledBlack)
                    app.appearance.setTextScale(a.textScale)
                    app.appearance.setDynamicColor(a.dynamicColor)
                }
                s.autoCheckUpdates?.let(app.updates::setAutoCheck)
                s.episodeCacheLimit?.let { app.episodeCache.setLimit(it) }
                s.albumSkips?.let(app.albumSkips::replaceAll)
                s.albumAudio?.let(app.albumAudio::replaceAll)
                s.glossaries?.let(app.speech.glossaries::replaceAll)
                s.autoTranscribe?.let(app.speech::setAutoTranscribe)
                s.aiConfig?.let(app.aiSettings::restoreFromBackup)
            }

            draft.listens?.let { app.listens.replaceAll(it) }
            draft.bookmarks?.let { app.bookmarks.replaceAll(it) }
            draft.downloads?.let { app.downloads.replaceFromBackup(it, draft.preview.downloadRoot) }

            draft.accounts?.let { incoming ->
                app.accounts.load()
                app.accounts.restoreSnapshot(incoming)
            }
        } finally {
            draft.cleanup()
        }
    }

    private fun purgeStaleTempArchives() {
        app.cacheDir.listFiles().orEmpty().forEach { f ->
            if (f.isFile && f.name.startsWith(TempPrefix) && f.name.endsWith(".zip")) {
                runCatching { f.delete() }
            }
        }
    }

    private companion object {
        const val TempPrefix = "backup_inspect_"
    }
}
