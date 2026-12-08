package com.andrexifor.musicsook.feature.youtube

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrexifor.musicsook.core.designsystem.component.Artwork
import com.andrexifor.musicsook.data.youtube.YouTubeItem
import com.andrexifor.musicsook.feature.player.formatTime

/**
 * Reproductor oficial de YouTube (IFrame API) dentro de la app. Solo con internet, con el video visible
 * y sin reproducción en segundo plano, como piden los términos de YouTube (ADR-001).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YouTubePlayerScreen(onClose: () -> Unit, viewModel: YouTubePlayerViewModel = hiltViewModel()) {
    val queue by viewModel.queue.collectAsStateWithLifecycle()
    val saved by viewModel.saved.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val items = queue.items
    var index by remember(queue) { mutableIntStateOf(queue.startIndex) }
    var playing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val current = items.getOrNull(index)

    LaunchedEffect(message) {
        val m = message ?: return@LaunchedEffect
        viewModel.messageShown()
        snackbar.showSnackbar(m)
    }

    fun js(code: String) = webView?.evaluateJavascript("if(window.player&&player.$code){player.$code}", null)

    // Sin reproducción en segundo plano: se pausa al salir de la app.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, webView) {
        val observer = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_STOP -> { js("pauseVideo()"); webView?.onPause() }
                Lifecycle.Event.ON_START -> webView?.onResume()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("YouTube · con internet") },
                navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.Filled.KeyboardArrowDown, "Cerrar") } },
                windowInsets = WindowInsets(0),
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        contentWindowInsets = WindowInsets(0),
    ) { padding ->
        if (items.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { Text("Nada para reproducir") }
            return@Scaffold
        }
        Column(Modifier.fillMaxSize().padding(padding)) {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black)) {
                YouTubeWebView(
                    videoIds = items.map { it.videoId },
                    startIndex = queue.startIndex,
                    onCreated = { webView = it },
                    onState = { state, i ->
                        playing = state == 1
                        if (i >= 0) index = i
                        if (state == 1) error = null
                    },
                    onError = { code, i ->
                        if (i >= 0) index = i
                        error = code
                    },
                )
                error?.let { code ->
                    Column(
                        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.85f)).padding(16.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(errorText(code), color = Color.White, textAlign = TextAlign.Center)
                        Row {
                            TextButton(onClick = { error = null; js("nextVideo()") }) { Text("Siguiente") }
                            current?.let { TextButton(onClick = { openInYouTube(context, it.videoId) }) { Text("Abrir en YouTube") } }
                        }
                    }
                }
            }
            current?.let { item ->
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(item.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(item.artist, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                    val isSaved = item.videoId in saved
                    IconButton(onClick = { viewModel.toggleSaved(item) }) {
                        Icon(
                            if (isSaved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                            if (isSaved) "Quitar de la biblioteca" else "Guardar en la biblioteca",
                            tint = if (isSaved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    IconButton(onClick = { openInYouTube(context, item.videoId) }) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, "Abrir en YouTube")
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { js("previousVideo()") }, enabled = index > 0) { Icon(Icons.Filled.SkipPrevious, "Anterior", Modifier.size(32.dp)) }
                FilledIconButton(onClick = { js(if (playing) "pauseVideo()" else "playVideo()") }, modifier = Modifier.size(64.dp)) {
                    Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (playing) "Pausar" else "Reproducir", Modifier.size(36.dp))
                }
                IconButton(onClick = { js("nextVideo()") }, enabled = index < items.lastIndex) { Icon(Icons.Filled.SkipNext, "Siguiente", Modifier.size(32.dp)) }
            }
            if (items.size > 1) {
                Text(
                    "A continuación",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
                val listState = rememberLazyListState()
                LaunchedEffect(index) { listState.animateScrollToItem(index.coerceAtLeast(0)) }
                LazyColumn(state = listState) {
                    itemsIndexed(items, key = { i, it -> "$i-${it.videoId}" }) { i, item ->
                        QueueRow(item, isCurrent = i == index, onClick = { error = null; js("playVideoAt($i)") })
                    }
                }
            }
        }
    }
}

@Composable
private fun QueueRow(item: YouTubeItem, isCurrent: Boolean, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        colors = if (isCurrent) ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.secondaryContainer) else ListItemDefaults.colors(),
        leadingContent = {
            Box(contentAlignment = Alignment.Center) {
                Artwork(item.artworkUrl, 48.dp)
                if (isCurrent) Icon(Icons.Filled.GraphicEq, "Sonando", tint = Color.White)
            }
        },
        supportingContent = {
            Text(
                listOfNotNull(item.artist.ifBlank { null }, item.durationMs?.let(::formatTime)).joinToString(" · "),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        },
    ) {
        Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (isCurrent) FontWeight.Bold else null)
    }
}

private fun errorText(code: Int) = when (code) {
    100 -> "Este video ya no existe o es privado."
    101, 150 -> "El dueño de este video no permite verlo fuera de YouTube."
    152, 153 -> "YouTube no dejó reproducir este video dentro de la app."
    5 -> "No se pudo reproducir este video en el teléfono."
    else -> "No se pudo reproducir el video (error $code)."
}

private fun openInYouTube(context: android.content.Context, videoId: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, "https://www.youtube.com/watch?v=$videoId".toUri()))
    } catch (_: ActivityNotFoundException) { }
}

/** Origen con el que se identifica el reproductor embebido ante YouTube. */
private const val EMBED_ORIGIN = "https://com.andrexifor.musicsook"

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun YouTubeWebView(
    videoIds: List<String>,
    startIndex: Int,
    onCreated: (WebView) -> Unit,
    onState: (state: Int, index: Int) -> Unit,
    onError: (code: Int, index: Int) -> Unit,
) {
    val main = remember { Handler(Looper.getMainLooper()) }
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                setBackgroundColor(android.graphics.Color.BLACK)
                addJavascriptInterface(
                    object {
                        @JavascriptInterface fun onState(state: Int, index: Int) {
                            android.util.Log.d("YTPlayer", "state=$state index=$index")
                            main.post { onState(state, index) }
                        }
                        @JavascriptInterface fun onError(code: Int, index: Int) {
                            android.util.Log.w("YTPlayer", "error=$code index=$index")
                            main.post { onError(code, index) }
                        }
                    },
                    "Android",
                )
                loadDataWithBaseURL(EMBED_ORIGIN, playerHtml(videoIds, startIndex), "text/html", "utf-8", null)
                onCreated(this)
            }
        },
        onRelease = { it.stopLoading(); it.destroy() },
    )
}

internal fun playerHtml(videoIds: List<String>, startIndex: Int): String {
    val ids = videoIds.filter { it.matches(Regex("[A-Za-z0-9_-]{6,20}")) }.joinToString(",") { "'$it'" }
    return """
        <!DOCTYPE html><html><head>
        <meta name="viewport" content="width=device-width, initial-scale=1">
        <meta name="referrer" content="strict-origin-when-cross-origin">
        <style>html,body{margin:0;padding:0;background:#000;height:100%;overflow:hidden}#p{position:absolute;top:0;left:0;width:100%;height:100%}</style>
        </head><body><div id="p"></div>
        <script>
          var player;
          var tag=document.createElement('script');tag.src='https://www.youtube.com/iframe_api';document.head.appendChild(tag);
          function idx(){try{return player.getPlaylistIndex();}catch(e){return -1;}}
          function onYouTubeIframeAPIReady(){
            player=new YT.Player('p',{width:'100%',height:'100%',
              playerVars:{playsinline:1,autoplay:1,rel:0,modestbranding:1,origin:'$EMBED_ORIGIN',widget_referrer:'$EMBED_ORIGIN'},
              events:{
                onReady:function(e){e.target.loadPlaylist([$ids],$startIndex);},
                onStateChange:function(e){Android.onState(e.data,idx());},
                onError:function(e){Android.onError(e.data,idx());}
              }});
          }
        </script></body></html>
    """.trimIndent()
}
