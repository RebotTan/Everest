package io.github.marckuku.listentime

import io.github.marckuku.listentime.core.book.SourceLink
import io.github.marckuku.listentime.ui.screens.ImportRequest
import io.github.marckuku.listentime.ui.screens.PendingLocalBook
import io.github.marckuku.listentime.ui.screens.SourceImportSheet
import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import io.github.marckuku.listentime.core.media.OpenPlayerAction
import androidx.compose.runtime.mutableStateOf
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color as SystemColor
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import io.github.marckuku.listentime.core.designsystem.XmTheme
import io.github.marckuku.listentime.core.media.PlaybackOwner
import io.github.marckuku.listentime.core.media.PlaybackService
import io.github.marckuku.listentime.ui.XmApp
import java.util.concurrent.Future
import kotlinx.coroutines.flow.first

// AppCompatActivity: per-app language switching on API < 33 goes through AppCompat.
class MainActivity : AppCompatActivity() {
    private var mediaConnection: Future<MediaController>? = null

    private val openPlayer = mutableStateOf(false)

    private val pendingImport = mutableStateOf<ImportRequest?>(null)

    private val pendingBook = mutableStateOf<PendingLocalBook?>(null)

    private fun handleImport(intent: Intent) {
        when (intent.action) {
            Intent.ACTION_VIEW -> {
                val link = SourceLink.parse(intent.dataString.orEmpty())
                if (link != null) {
                    pendingImport.value = ImportRequest(link)
                    return
                }
                val uri = intent.data ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri ?: return
                val scheme = uri.scheme?.lowercase()
                if (scheme == "content" || scheme == "file") {
                    pendingBook.value = PendingLocalBook(uri = uri, mimeType = intent.type)
                }
            }

            Intent.ACTION_SEND -> {
                val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                } ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri ?: return
                val scheme = uri.scheme?.lowercase()
                if (scheme == "content" || scheme == "file") {
                    pendingBook.value = PendingLocalBook(uri = uri, mimeType = intent.type)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleImport(intent)
        if (intent.action == OpenPlayerAction) openPlayer.value = true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        openPlayer.value = savedInstanceState == null && intent.action == OpenPlayerAction
        if (savedInstanceState == null) handleImport(intent)
        enableEdgeToEdge()
        setContent {
            val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
            // Asked when something first starts playing, not at launch, so the request has a reason the listener can see.
            LaunchedEffect(Unit) {
                val allowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                    ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                if (!allowed) {
                    val owner = application as PlaybackOwner
                    owner.arbiter.nowPlaying.first { it.wantsToPlay }
                    notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            val appearance by (application as XmApplication).appearance.state.collectAsStateWithLifecycle()
            // The automatic check looks once a day at most, so a launch never waits on it.
            LaunchedEffect(Unit) { (application as XmApplication).updates.checkIfDue() }
            val configuration = LocalConfiguration.current
            val darkTheme = appearance.isDark(
                configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES,
            )
            // The system bars follow the theme in use, not the system's, so their icons stay readable when the app
            // overrides the system's light or dark choice.
            LaunchedEffect(darkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = if (darkTheme) SystemBarStyle.dark(SystemColor.TRANSPARENT)
                    else SystemBarStyle.light(SystemColor.TRANSPARENT, SystemColor.TRANSPARENT),
                    navigationBarStyle = if (darkTheme) SystemBarStyle.dark(SystemColor.TRANSPARENT)
                    else SystemBarStyle.light(SystemColor.TRANSPARENT, SystemColor.TRANSPARENT),
                )
            }
            XmTheme(
                seedColor = appearance.seedColor?.let { Color(it) },
                darkTheme = darkTheme,
                oledBlack = appearance.oledBlack,
                dynamicColor = appearance.dynamicColor,
                textScale = appearance.textScale,
            ) {
                XmApp(
                    requestPlayer = openPlayer.value,
                    consumeRequest = { openPlayer.value = false },
                    pendingLocalBook = pendingBook.value,
                    consumeLocalBook = { pendingBook.value = null },
                )
                pendingImport.value?.let { request ->
                    SourceImportSheet((application as XmApplication).books, request) { pendingImport.value = null }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        mediaConnection = MediaController.Builder(this, token).buildAsync()
        updateAutoTranscriptForeground(true)
    }

    override fun onResume() {
        super.onResume()
        updateAutoTranscriptForeground(true)
    }

    override fun onStop() {
        updateAutoTranscriptForeground(false)
        mediaConnection?.let(MediaController::releaseFuture)
        mediaConnection = null
        super.onStop()
    }

    private fun updateAutoTranscriptForeground(started: Boolean) {
        val interactive = started && (getSystemService(PowerManager::class.java)?.isInteractive != false)
        (application as XmApplication).autoTranscript.onForegroundChanged(interactive)
    }
}
