package aam.netstat

import aam.netstat.api.Netstat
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
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    DemoScreen(modifier = Modifier.padding(innerPadding))
                }
            }
        }
    }
}

private val client by lazy {
    OkHttpClient.Builder()
        .addInterceptor(Netstat.okhttpInterceptor())
        .build()
}

@Composable
private fun DemoScreen(modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Netstat Demo", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))

        DemoButton("GET /posts (JSON)") {
            scope.launch(Dispatchers.IO) {
                client.newCall(
                    Request.Builder().url("https://jsonplaceholder.typicode.com/posts").build()
                ).execute().close()
            }
        }

        DemoButton("GET /posts/1 (single)") {
            scope.launch(Dispatchers.IO) {
                Netstat.withTags("api-v1", "single") {
                    client.newCall(
                        Request.Builder().url("https://jsonplaceholder.typicode.com/posts/1").build()
                    ).execute().close()
                }
            }
        }

        DemoButton("POST /posts (create)") {
            scope.launch(Dispatchers.IO) {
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
            scope.launch(Dispatchers.IO) {
                client.newCall(
                    Request.Builder().url("https://jsonplaceholder.typicode.com/photos?_limit=5").build()
                ).execute().close()
            }
        }

        DemoButton("GET /404 (error)") {
            scope.launch(Dispatchers.IO) {
                Netstat.tag("error-test")
                client.newCall(
                    Request.Builder().url("https://jsonplaceholder.typicode.com/nonexistent").build()
                ).execute().close()
                Netstat.clearTags()
            }
        }

        DemoButton("GET image (PNG)") {
            scope.launch(Dispatchers.IO) {
                client.newCall(
                    Request.Builder().url("https://via.placeholder.com/150").build()
                ).execute().close()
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
