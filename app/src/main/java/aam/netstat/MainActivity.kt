package aam.netstat

import aam.netstat.api.Netstat
import aam.netstat.okhttp.NetstatOkHttp
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import aam.netstat.ui.theme.NetstatTheme
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            NetstatTheme {
                aam.netstat.api.NetstatOverlay {
                    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                        DemoScreen(modifier = Modifier.padding(innerPadding))
                    }
                }
            }
        }
    }
}

private val client by lazy {
    NetstatOkHttp.configure(OkHttpClient.Builder()).build()
}

private val NoopHandler = CoroutineExceptionHandler { _, _ -> }

@Composable
private fun DemoScreen(modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(state = rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Netstat Demo", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))

        DemoButton("GET /posts (JSON)") {
            scope.launch(Dispatchers.IO + NoopHandler) {
                client.newCall(
                    Request.Builder().url("https://jsonplaceholder.typicode.com/posts").build()
                ).execute().close()
            }
        }

        DemoButton("GET /posts/1 (single)") {
            scope.launch(Dispatchers.IO + NoopHandler) {
                Netstat.withTags("api-v1", "single") {
                    client.newCall(
                        Request.Builder().url("https://jsonplaceholder.typicode.com/posts/1").build()
                    ).execute().close()
                }
            }
        }

        DemoButton("GET large json") {
            scope.launch(Dispatchers.IO + NoopHandler) {
                Netstat.withTags("large") {
                    client.newCall(
                        Request.Builder().url("https://raw.githubusercontent.com/json-iterator/test-data/refs/heads/master/large-file.json").build()
                    ).execute().close()
                }
            }
        }

        DemoButton("GET xml") {
            scope.launch(Dispatchers.IO + NoopHandler) {
                client.newCall(
                    Request.Builder().url("https://gist.githubusercontent.com/ccontavalli/1291615/raw/5b44c8150f8cc181b7c51d498d470d2639ec8ea9/test.xsl").build()
                ).execute().close()
            }
        }

        DemoButton("POST /posts (create)") {
            scope.launch(Dispatchers.IO + NoopHandler) {
                Netstat.tag("write")
                val body = """{"title":"foo","body":"bar","userId":1}"""
                    .toRequestBody("application/json".toMediaType())
                client.newCall(
                    Request.Builder()
                        .url("https://jsonplaceholder.typicode.com/posts")
                        .post(body)
                        .build()
                ).execute().close()
                Netstat.clearTags()
            }
        }

        DemoButton("GET /photos (image URLs)") {
            scope.launch(Dispatchers.IO + NoopHandler) {
                client.newCall(
                    Request.Builder().url("https://jsonplaceholder.typicode.com/photos?_limit=5").build()
                ).execute().close()
            }
        }

        DemoButton("GET /404 (error)") {
            scope.launch(Dispatchers.IO + NoopHandler) {
                Netstat.tag("error-test")
                client.newCall(
                    Request.Builder().url("https://jsonplaceholder.typicode.com/nonexistent").build()
                ).execute().close()
                Netstat.clearTags()
            }
        }

        DemoButton("GET image (PNG)") {
            scope.launch(Dispatchers.IO + NoopHandler) {
                client.newCall(
                    Request.Builder().url("https://via.placeholder.com/150").build()
                ).execute().close()
            }
        }

        DemoButton("DNS failure (UnknownHost)") {
            scope.launch(Dispatchers.IO + NoopHandler) {
                client.newCall(
                    Request.Builder().url("https://thisdomaindoesnotexist12345.invalid/test").build()
                ).execute().close()
            }
        }

        DemoButton("Connection timeout") {
            scope.launch(Dispatchers.IO + NoopHandler) {
                val timeoutClient = NetstatOkHttp.configure(OkHttpClient.Builder())
                    .connectTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
                    .build()
                timeoutClient.newCall(
                    Request.Builder().url("https://10.255.255.1/timeout").build()
                ).execute().close()
            }
        }

        DemoButton("WebSocket echo") {
            scope.launch(Dispatchers.IO + NoopHandler) {
                Netstat.tag("websocket")
                val wsListener = object : okhttp3.WebSocketListener() {
                    override fun onOpen(webSocket: okhttp3.WebSocket, response: okhttp3.Response) {
                        webSocket.send("Hello from Netstat!")
                        webSocket.send("{\"type\":\"test\",\"data\":\"hello\"}")
                    }
                    override fun onMessage(webSocket: okhttp3.WebSocket, text: String) {
                        // Echo received
                    }
                    override fun onClosed(webSocket: okhttp3.WebSocket, code: Int, reason: String) {}
                    override fun onFailure(webSocket: okhttp3.WebSocket, t: Throwable, response: okhttp3.Response?) {}
                }
                val ws = NetstatOkHttp.newWebSocket(
                    client,
                    Request.Builder().url("wss://echo.websocket.org").build(),
                    wsListener,
                )
                // Close after a delay
                Thread.sleep(2000)
                ws.close(1000, "Done")
                Netstat.clearTags()
            }
        }

        Spacer(Modifier.height(16.dp))

        Button(
            onClick = { Netstat.show(context) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Open Netstat")
        }
    }
}

@Composable
private fun DemoButton(label: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(label)
    }
}
