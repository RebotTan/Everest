package io.github.marckuku.listentime.ui.screens

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.core.book.*
import io.github.marckuku.listentime.core.book.model.*
import io.github.marckuku.listentime.ui.components.SettingsPillButton
import io.github.marckuku.listentime.ui.icons.XmIcons
import kotlinx.coroutines.*

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun RssWebReader(
    source: RssSource,
    article: RssArticle,
    favorite: Boolean,
    onRead: () -> Unit,
    onFavorite: () -> Unit,
    onImport: (SourceLink) -> Unit,
    onExit: () -> Unit,
) {
    var web by remember { mutableStateOf<WebView?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    var html by remember { mutableStateOf<String?>(null) }
    var recorded by remember { mutableStateOf(false) }
    val openImport by rememberUpdatedState(onImport)
    fun back() {
        val view = web
        if (view != null && view.canGoBack()) view.goBack() else onExit()
    }
    LaunchedEffect(reload) {
        ready = false
        failed = false
        loading = true
        try {
            html = withContext(Dispatchers.IO) { RssReader.content(source, article) }
            check(html != null || Uri.parse(article.link).scheme in setOf("https", "http"))
            ready = true
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true; loading = false }
    }
    Dialog(onDismissRequest = ::back, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding()) {
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(::back) { Icon(XmIcons.Outlined.ArrowBack, stringResource(R.string.action_back)) }
                    Text(article.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMedium)
                    IconButton(onFavorite) {
                        Icon(if (favorite) XmIcons.Filled.Star else XmIcons.Outlined.Star,
                            stringResource(if (favorite) R.string.rss_unstar else R.string.player_favorite))
                    }
                    IconButton({ web?.reload() ?: run { reload++ } }) {
                        Icon(XmIcons.Outlined.Refresh, stringResource(R.string.rss_refresh))
                    }
                    IconButton(onExit) { Icon(XmIcons.Outlined.Close, stringResource(R.string.action_close)) }
                }
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (failed) {
                    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(R.string.rss_error))
                        SettingsPillButton(stringResource(R.string.action_retry), { reload++ })
                    }
                } else if (ready) key(reload) {
                    AndroidView(modifier = Modifier.fillMaxSize(), factory = { context ->
                        WebView(context).apply {
                            web = this
                            settings.apply {
                                javaScriptEnabled = source.enableJs
                                domStorageEnabled = true
                                allowFileAccess = false
                                allowContentAccess = false
                                setSupportZoom(true)
                                builtInZoomControls = true
                                displayZoomControls = false
                            }
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                    val uri = request.url
                                    if (request.isForMainFrame) {
                                        SourceLink.parse(uri.toString())?.let { openImport(it); return true }
                                        if (request.hasGesture() && uri.scheme in setOf("http", "https") &&
                                            uri.path?.endsWith(".json", ignoreCase = true) == true) {
                                            openImport(SourceLink(SourceKind.AUTO, uri.toString()))
                                            return true
                                        }
                                    }
                                    return uri.scheme !in setOf("http", "https")
                                }

                                override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                                    loading = true
                                }

                                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                                    if (request.isForMainFrame) { failed = true; loading = false }
                                }

                                override fun onPageFinished(view: WebView, url: String?) {
                                    loading = false
                                    if (!failed && !recorded) { recorded = true; onRead() }
                                    if (source.enableJs && url == article.link && html == null) {
                                        source.injectJs?.let { view.evaluateJavascript(it, null) }
                                    }
                                }
                            }
                            setDownloadListener { url, _, _, mime, _ ->
                                if (url != null && (mime?.contains("json") == true || Uri.parse(url).path?.endsWith(".json") == true)) {
                                    openImport(SourceLink(SourceKind.AUTO, url))
                                }
                            }
                            val body = html
                            if (body == null) loadUrl(article.link)
                            else {
                                val style = if (article.start) source.startStyle else source.style
                                val js = if (article.start) source.startJs else source.injectJs
                                // Keep generated documents on an opaque origin. A base tag resolves relative resources
                                // without giving feed HTML access to the linked site's storage.
                                val base = article.link.takeIf { source.loadWithBaseUrl && Uri.parse(it).scheme in setOf("http", "https") }
                                val baseTag = base?.let { "<base href=\"" + android.text.TextUtils.htmlEncode(it) + "\">" }.orEmpty()
                                val page = """$baseTag<meta name="viewport" content="width=device-width,initial-scale=1">
                                    <style>body{overflow-wrap:anywhere;line-height:1.65}img,video{max-width:100%;height:auto}
                                    ${style.orEmpty()}</style>$body<script>${js.orEmpty()}</script>"""
                                loadDataWithBaseURL(null, page, "text/html", "UTF-8", null)
                            }
                        }
                    }, onRelease = { view ->
                        if (web === view) web = null
                        view.stopLoading()
                        view.destroy()
                    })
                }
            }
        }
    }
}
