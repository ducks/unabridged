package dev.getmoist.unabridged

import android.content.*
import android.net.Uri
import android.os.Bundle
import androidx.activity.*
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.media3.session.*
import dev.getmoist.unabridged.ui.Reader

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val incoming =
            if (savedInstanceState != null) emptyList()
            else
                when (intent.action) {
                    Intent.ACTION_VIEW -> listOfNotNull(intent.data)
                    Intent.ACTION_SEND ->
                        listOfNotNull(
                            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                        )
                    Intent.ACTION_SEND_MULTIPLE ->
                        intent
                            .getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                            .orEmpty()
                    else -> emptyList()
                }.filter { it.scheme == "content" }
        setContent {
            var controller by remember { mutableStateOf<MediaController?>(null) }
            DisposableEffect(Unit) {
                val future =
                    MediaController.Builder(
                            this@MainActivity,
                            SessionToken(
                                this@MainActivity,
                                ComponentName(packageName, "$packageName.playback.Listening"),
                            ),
                        )
                        .buildAsync()
                future.addListener(
                    { controller = runCatching { future.get() }.getOrNull() },
                    mainExecutor,
                )
                onDispose { MediaController.releaseFuture(future) }
            }
            Reader(controller, incoming, intent.getBooleanExtra("downloads", false))
        }
    }
}
