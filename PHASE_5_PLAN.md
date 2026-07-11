# Netstat -- Phase 5 Implementation Plan (Advanced Features)

Reference: `TECHNICAL_ASSIGNMENT.md` section "Phase 5: Advanced Features".
Prerequisite: Phases 1–4 complete.

## Goal

Add the polish features that make Netstat competitive with desktop tools: export, TLS/cert inspection, cookie viewer, performance timeline, and the in-app overlay bubble.

**Scope:**
- F5.1 Export & Sharing (HAR, cURL, Postman, plain text, JSON)
- F5.2 Certificate & TLS Inspector
- F5.3 Cookie Viewer
- F5.4 Performance Timeline (lower priority)
- F5.5 Compose Overlay

Steps 1–3 are independent and can be done in any order. Step 4 (Timeline) is lower priority — ship Steps 1–3 + 5 first if time-constrained.

---

## Step 1: Export & Sharing (F5.1)

**Goal:** Export captured transactions in standard formats for sharing with backend devs, QA, or importing into external tools.

### 1.1 ExportFormat enum — `internal/export/ExportFormat.kt`

```kotlin
enum class ExportFormat(val mimeType: String, val extension: String) {
    HAR("application/json", "har"),
    CURL("text/plain", "sh"),
    POSTMAN("application/json", "json"),
    PLAIN_TEXT("text/plain", "txt"),
    JSON("application/json", "json"),
}
```

### 1.2 Exporter interface

```kotlin
internal interface Exporter {
    val format: ExportFormat
    suspend fun export(transactions: List<TransactionDetail>, output: OutputStream)
}
```

### 1.3 HarExporter — `internal/export/HarExporter.kt`

HAR (HTTP Archive) is a well-defined JSON spec. Reference: http://www.softwareishard.com/blog/har-12-spec/

Structure:
```json
{
  "log": {
    "version": "1.2",
    "creator": { "name": "Netstat", "version": "1.0.0" },
    "entries": [
      {
        "startedDateTime": "2026-04-15T10:00:00.000Z",
        "time": 120,
        "request": { "method": "GET", "url": "...", "headers": [...], "postData": {...} },
        "response": { "status": 200, "statusText": "OK", "headers": [...], "content": {...} },
        "cache": {},
        "timings": { "send": 0, "wait": 100, "receive": 20 }
      }
    ]
  }
}
```

Build with `org.json.JSONObject` or kotlinx.serialization. Handle body encoding (text vs. base64 for binary).

### 1.4 CurlExporter — `internal/export/CurlExporter.kt`

Each transaction → one cURL command:
```
curl -X POST 'https://api.example.com/users' \
  -H 'Content-Type: application/json' \
  -H 'Authorization: Bearer ***' \
  -d '{"name":"test"}'
```

- One command per line, blank line between transactions
- Skip redacted headers or mark them with `***`
- Escape single quotes in body and headers
- Use `--data-binary @file` hint for binary bodies

### 1.5 PostmanExporter — `internal/export/PostmanExporter.kt`

Postman Collection v2.1 JSON format. Reference: https://schema.getpostman.com/json/collection/v2.1.0/collection.json

Group by host → create folders. Each request becomes a Postman request item with method, URL, headers, body.

### 1.6 PlainTextExporter — `internal/export/PlainTextExporter.kt`

Human-readable format:
```
=== GET https://api.example.com/users ===
Time: 2026-04-15 10:00:00
Duration: 120ms
Status: 200 OK

--- Request Headers ---
Accept: application/json
...

--- Request Body ---
(body content)

--- Response Headers ---
Content-Type: application/json
...

--- Response Body ---
(body content)
```

### 1.7 JsonExporter — `internal/export/JsonExporter.kt`

Raw dump of Netstat's internal data model as JSON. For debugging or programmatic post-processing.

### 1.8 HeaderParser — `internal/export/HeaderParser.kt`

Shared utility: parses the JSON-serialized headers string from `HttpRequestEntity.headers` back into `Map<String, List<String>>`. Used by all exporters.

### 1.9 Export UI — `internal/ui/export/`

**Entry points:**
- Single transaction: share button in detail screen toolbar
- Multiple transactions: select mode in list screen (long-press to enter select mode, checkbox each item, "Export N" button in toolbar)
- All filtered: overflow menu in list screen → "Export all (respects current filter)"

**Flow:**
1. User taps export → bottom sheet with format options (HAR / cURL / Postman / Plain text / JSON)
2. User picks format → exporter runs on IO dispatcher
3. Output written to `context.cacheDir/netstat_exports/export_{timestamp}.{ext}`
4. File shared via `FileProvider` + Android share sheet

### 1.10 FileProvider setup

Add to `netstat/src/main/AndroidManifest.xml`:
```xml
<provider
    android:name="androidx.core.content.FileProvider"
    android:authorities="${applicationId}.netstat.fileprovider"
    android:exported="false"
    android:grantUriPermissions="true">
    <meta-data
        android:name="android.support.FILE_PROVIDER_PATHS"
        android:resource="@xml/netstat_file_paths" />
</provider>
```

Create `netstat/src/main/res/xml/netstat_file_paths.xml`:
```xml
<paths>
    <cache-path name="netstat_exports" path="netstat_exports/" />
</paths>
```

### 1.11 Verify

- Single HAR export → import into Chrome DevTools Network tab, verify it loads correctly
- cURL export → copy command, run in terminal, verify it produces the same response
- Postman export → import into Postman, verify requests appear
- Share sheet opens, recipient apps can receive the file

---

## Step 2: Certificate & TLS Inspector (F5.2)

**Goal:** Show TLS connection details and server certificate chain in the transaction detail.

### 2.1 Capture during interception

In `NetstatInterceptor`, when used as network interceptor, extract from `chain.connection()`:
- `connection.protocol()` — TLS version
- `connection.handshake()?.tlsVersion()`
- `connection.handshake()?.cipherSuite()`
- `connection.handshake()?.peerCertificates()` — List<Certificate>

### 2.2 Certificate serialization — `internal/interceptor/CertificateSerializer.kt`

Certificates are not directly serializable to the DB. Approach:
- Extract relevant fields: subject DN, issuer DN, not-before, not-after, serial number, SHA-256 fingerprint, public key algorithm
- Serialize as JSON string
- Store as `certificateChain: String?` column in `HttpResponseEntity`

```kotlin
internal data class CertInfo(
    val subject: String,
    val issuer: String,
    val notBefore: Long,
    val notAfter: Long,
    val serialNumber: String,
    val fingerprintSha256: String,
    val publicKeyAlgorithm: String,
    val signatureAlgorithm: String,
)

internal fun serializeCerts(certs: List<Certificate>): String {
    // Convert each X509Certificate to CertInfo, then to JSON
}

internal fun deserializeCerts(json: String): List<CertInfo>
```

### 2.3 DB Migration

Add column:
```sql
ALTER TABLE http_responses ADD COLUMN certificateChain TEXT
```

Bump DB version, add migration, update `@Entity` class.

### 2.4 TLS Section — `internal/ui/detail/tls/TlsSection.kt`

Added to the `OverviewTab` when TLS info is present:

```
┌─ TLS ─────────────────────────────────┐
│ Protocol:     TLSv1.3                 │
│ Cipher:       TLS_AES_256_GCM_SHA384  │
│ [View certificate chain]              │
└───────────────────────────────────────┘
```

### 2.5 Certificate Chain Screen — `internal/ui/detail/tls/CertificateChainScreen.kt`

Navigation destination: `certChain/{transactionId}`

Shows a list of certificates (leaf first, then intermediate, then root):

```
┌─ Leaf ───────────────────────────────┐
│ Subject: CN=api.example.com          │
│ Issuer:  CN=Example CA               │
│ Valid:   2026-01-01 — 2027-01-01     │
│ SHA-256: ab:cd:ef:...                │
│ [Expand for more details]            │
└──────────────────────────────────────┘
```

Expiry warning: if `notAfter - now < 30 days`, show yellow warning. If expired, show red.

### 2.6 Verify

Capture an HTTPS call. Open detail. TLS section shows protocol + cipher. Tap "View certificate chain" → chain renders with all certs. Fingerprints are correct (compare to `openssl s_client -connect host:443`).

---

## Step 3: Cookie Viewer (F5.3)

**Goal:** Display cookies by domain, track cookie changes across requests.

### 3.1 Cookie parsing

Extract cookies from:
- **Requests**: `Cookie` header → list of name=value pairs
- **Responses**: `Set-Cookie` headers → full cookie attributes (domain, path, expires, secure, httpOnly, sameSite)

Parser in `internal/ui/detail/cookies/CookieParser.kt`:
```kotlin
internal data class Cookie(
    val name: String,
    val value: String,
    val domain: String?,
    val path: String?,
    val expires: Long?,
    val secure: Boolean,
    val httpOnly: Boolean,
    val sameSite: String?,
    val source: CookieSource,  // REQUEST or RESPONSE
    val transactionId: Long,
    val timestamp: Long,
)

internal fun parseRequestCookies(header: String, transactionId: Long, timestamp: Long): List<Cookie>
internal fun parseSetCookie(header: String, transactionId: Long, timestamp: Long): Cookie?
```

No DB schema changes needed — cookies are computed on-the-fly by scanning transactions' headers.

### 3.2 Cookie Screen — `internal/ui/detail/cookies/CookieScreen.kt`

Navigation destination: `cookies` (top-level, accessible from list screen toolbar menu)

UI:
```
┌────────────────────────────────────────┐
│ Cookies                                │
├────────────────────────────────────────┤
│ ▼ api.example.com (3 cookies)          │
│   session_id: abc123...                │
│   user_pref: dark                      │
│   csrf_token: xyz...                   │
│ ▼ cdn.example.com (1 cookie)           │
│   tracking: ...                        │
└────────────────────────────────────────┘
```

Grouped by domain (expandable sections). Tap a cookie → detail popup with all attributes.

### 3.3 Cookie Detail

Popup/sheet showing:
- Name, value (full, copyable)
- Domain, path
- Expires (absolute time + "in 7 days")
- Secure, HttpOnly, SameSite flags
- Source transaction (tap to navigate to the transaction that set this cookie)
- Change history: other transactions that set different values for this cookie name+domain

### 3.4 ViewModel

```kotlin
class CookieViewModel(private val repository: TransactionRepository) : ViewModel() {
    val cookies: StateFlow<Map<String, List<Cookie>>> = repository.allTransactionsFlow()
        .map { transactions -> extractCookies(transactions).groupBy { it.domain ?: "unknown" } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())
}
```

For performance: limit to the last N transactions (e.g., 1000) or the current time window (last 1 hour). Scanning all headers on every update is expensive otherwise.

### 3.5 Verify

Demo app makes a request that sets a cookie (or use a site that does, e.g., google.com). Open cookie viewer → cookies grouped by domain, attributes correct. Tap a cookie → detail shown.

---

## Step 4: Performance Timeline (F5.4 — Lower Priority)

**Goal:** Waterfall chart view of concurrent requests, like Chrome DevTools Network tab.

**Note:** This feature was flagged for UI exploration. Phone screens are too narrow for a full waterfall. Mitigation: landscape mode + horizontal scroll + minimap. Skip this step if time-constrained.

### 4.1 Timeline ViewModel

Loads transactions within a time window, computes for each:
- Start offset (ms from first transaction)
- Duration
- Phase breakdown: DNS / connect / TLS / waiting / transfer (from timing data captured in Phase 1)

### 4.2 TimelineScreen — `internal/ui/detail/timeline/TimelineScreen.kt`

Layout:
```
┌──────────────────────────────────────────────────┐
│ 0ms         500ms       1000ms        1500ms     │  ← time axis
├──────────────────────────────────────────────────┤
│ GET /users         ■■■■■                         │
│ POST /auth         ■                             │
│ GET /feed             ■■■■■■■■                   │
│ GET /image1                   ■■■                │
│ GET /image2                    ■■■■              │
└──────────────────────────────────────────────────┘
```

- Canvas-based rendering (Compose Canvas)
- Each row is a request, horizontally positioned by start time, width = duration
- Bar segments color-coded by phase
- Tap a bar → navigate to transaction detail
- Pinch-to-zoom on the time axis (`detectTransformGestures`)
- Vertical scroll through rows
- Minimap at bottom showing overall time range with a viewport indicator

### 4.3 Toggle

In list screen toolbar: button to switch between list view and timeline view.

### 4.4 Verify

Make 20+ concurrent requests from demo app. Open timeline. Bars align correctly. Tap → navigates. Zoom works.

---

## Step 5: Compose Overlay (F5.5)

**Goal:** A draggable floating bubble inside the host app showing live capture state. Composable wrapper, no WindowManager.

### 5.1 NetstatOverlay composable — `api/NetstatOverlay.kt`

```kotlin
@Composable
fun NetstatOverlay(
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    Box {
        content()
        if (enabled && Netstat.isInitialized) {
            NetstatBubble()
        }
    }
}
```

Consumer usage:
```kotlin
setContent {
    NetstatOverlay {
        MyApp()
    }
}
```

### 5.2 NetstatBubble — `internal/ui/overlay/NetstatBubble.kt`

```kotlin
@Composable
internal fun NetstatBubble() {
    val context = LocalContext.current
    val stats by Netstat.statsFlow().collectAsState(initial = BubbleStats.EMPTY)

    var offset by remember { mutableStateOf(IntOffset(100, 300)) }

    Box(
        modifier = Modifier
            .offset { offset }
            .size(56.dp)
            .clip(CircleShape)
            .background(if (stats.errorCount > 0) Color.Red else Color.Blue)
            .pointerInput(Unit) {
                detectDragGestures { _, delta ->
                    offset = offset.copy(
                        x = (offset.x + delta.x.toInt()).coerceIn(0, maxX),
                        y = (offset.y + delta.y.toInt()).coerceIn(0, maxY),
                    )
                }
            }
            .combinedClickable(
                onClick = { Netstat.show(context) },
                onLongClick = { showTooltip(stats) },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stats.totalCount.toString(),
            color = Color.White,
            fontWeight = FontWeight.Bold,
        )
    }
}
```

### 5.3 Netstat.statsFlow()

Add to public API:
```kotlin
fun statsFlow(): Flow<BubbleStats>
```

Returns `Flow<BubbleStats(totalCount, errorCount, lastTransaction)>` backed by repository counts. Lightweight query, updated at most every 500ms.

### 5.4 Long-press tooltip

Show a small popup with:
- "N calls, M errors"
- "Last: GET /api/feed 200"
- Auto-dismiss after 2s

### 5.5 Drag snap-to-edge

After drag ends, animate the bubble to the nearest screen edge (like chat head bubbles):
```kotlin
val snappedX = if (offset.x < screenWidth / 2) 0 else screenWidth - bubbleSize
```

### 5.6 Configuration

```kotlin
NetstatConfig:
  overlayEnabled: Boolean = true
  overlayInitialPosition: Offset = Offset(100f, 300f)
```

### 5.7 Verify

Demo app wraps its content with `NetstatOverlay`. Bubble appears. Shows correct count. Turns red on errors. Drag works. Tap opens Netstat. Long-press shows tooltip. Bubble stays visible across navigation within the host app's single Activity.

---

## Phase 5 Completion Checklist

**Export (F5.1)**
- [ ] 5 exporter classes (HAR, cURL, Postman, PlainText, JSON)
- [ ] HeaderParser utility shared across exporters
- [ ] Export UI: format bottom sheet, single + batch + "all filtered"
- [ ] FileProvider + share sheet integration
- [ ] HAR imports into Chrome DevTools
- [ ] cURL commands reproduce requests
- [ ] Postman Collection imports into Postman

**TLS Inspector (F5.2)**
- [ ] `certificateChain` column added via migration
- [ ] CertificateSerializer captures cert info in interceptor
- [ ] TLS section in OverviewTab
- [ ] Certificate chain screen with expiry warnings

**Cookie Viewer (F5.3)**
- [ ] CookieParser for Cookie and Set-Cookie headers
- [ ] Cookie screen grouped by domain
- [ ] Cookie detail with all attributes
- [ ] Navigation from list toolbar menu

**Timeline (F5.4) — optional**
- [ ] Canvas-based waterfall render
- [ ] Zoom and scroll
- [ ] Tap navigates to detail
- [ ] Toggle in list toolbar

**Overlay (F5.5)**
- [ ] NetstatOverlay public composable wrapper
- [ ] NetstatBubble with drag, tap, long-press
- [ ] statsFlow in public API
- [ ] Snap-to-edge after drag
- [ ] Error state (red)

**General**
- [ ] DB migrations register correctly (HTTP and WS from earlier phases still work)
- [ ] `./gradlew :netstat:assembleDebug` passes
- [ ] Demo app exercises all Phase 5 features
