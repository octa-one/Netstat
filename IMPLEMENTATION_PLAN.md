# Netstat -- Implementation Plan

Reference: `TECHNICAL_ASSIGNMENT.md` for feature specs.
MVP = Phases 1 + 2 + 3.

## Project Context
 
- Fresh Android Studio project at `/Users/aam/AndroidStudioProjects/Netstat`
- Existing `app` module (demo/test app)
- Need to create `netstat` library module
- minSdk 28, targetSdk 36, Kotlin 2.2.10, Compose BOM 2026.02.01
- AGP 9.1.0, version catalog at `gradle/libs.versions.toml`
- Package: `aam.netstat`

---

## Step 1: Library Module Setup

**Goal:** Create the `netstat` Android library module with all dependencies.

### 1.1 Add required entries to `gradle/libs.versions.toml`

Add versions:
```toml
room = "<latest>"
paging = "<latest>"
pagingCompose = "<latest>"
navigationCompose = "<latest>"
okhttp = "<latest>"
ksp = "<latest>"
```

Add libraries:
```toml
# Room
androidx-room-runtime = { group = "androidx.room", name = "room-runtime", version.ref = "room" }
androidx-room-ktx = { group = "androidx.room", name = "room-ktx", version.ref = "room" }
androidx-room-compiler = { group = "androidx.room", name = "room-compiler", version.ref = "room" }
androidx-room-paging = { group = "androidx.room", name = "room-paging", version.ref = "room" }

# Paging
androidx-paging-runtime = { group = "androidx.paging", name = "paging-runtime", version.ref = "paging" }
androidx-paging-compose = { group = "androidx.paging", name = "paging-compose", version.ref = "pagingCompose" }

# Navigation
androidx-navigation-compose = { group = "androidx.navigation", name = "navigation-compose", version.ref = "navigationCompose" }

# OkHttp (compileOnly — consumer provides it)
okhttp = { group = "com.squareup.okhttp3", name = "okhttp", version.ref = "okhttp" }
```

Add plugins:
```toml
android-library = { id = "com.android.library", version.ref = "agp" }
ksp = { id = "com.google.devtools.ksp", version.ref = "ksp" }
```

### 1.2 Create `netstat/build.gradle.kts`

```kotlin
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "aam.netstat"
    compileSdk { version = release(36) { minorApiLevel = 1 } }
    defaultConfig { minSdk = 28 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures { compose = true }
}

dependencies {
    // Core
    implementation(libs.androidx.core.ktx)

    // Room
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.androidx.room.paging)
    ksp(libs.androidx.room.compiler)

    // Paging
    implementation(libs.androidx.paging.runtime)
    implementation(libs.androidx.paging.compose)

    // Compose
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)

    // Navigation
    implementation(libs.androidx.navigation.compose)

    // Activity (for NetstatActivity)
    implementation(libs.androidx.activity.compose)

    // Lifecycle
    implementation(libs.androidx.lifecycle.runtime.ktx)

    // OkHttp — compileOnly so consumer provides their own version
    compileOnly(libs.okhttp)
}
```

### 1.3 Add module to `settings.gradle.kts`

Add `include(":netstat")` alongside existing `include(":app")`.

### 1.4 Add dependency in `app/build.gradle.kts`

Add `implementation(project(":netstat"))` and `implementation(libs.okhttp)` to the app module so it can use Netstat during development.

### 1.5 Create package structure

Create the following directories under `netstat/src/main/java/aam/netstat/`:
```
api/                  -- Public API
internal/
  data/
    db/               -- Room database, entities, DAOs
    body/             -- File-based body storage
  interceptor/        -- OkHttp adapter
  ui/
    list/             -- Transaction list screen
    detail/           -- Transaction detail screen
    navigation/       -- Compose Navigation setup
    theme/            -- Netstat theme (Material 3)
  notification/       -- Notification manager
```

### 1.6 Verify

Run `./gradlew :netstat:assembleDebug` — must compile successfully.

---

## Step 2: Data Models & Public API

**Goal:** Define the public API surface and core data models.

### 2.1 Public API — `api/Netstat.kt`

Singleton object with:
- `fun init(context: Context, config: NetstatConfig.() -> Unit = {})` — initializes DB, body storage, notification channel
- `fun okhttpInterceptor(): Interceptor` — returns the OkHttp interceptor
- `fun logTransaction(request: NetstatRequest, response: NetstatResponse)` — generic capture for any client
- `fun show(context: Context)` — launches NetstatActivity
- `fun tag(vararg tags: String)` — sets tags for subsequent calls (thread-local)
- `fun withTags(vararg tags: String, block: () -> Unit)` — scoped tagging
- `fun clearAll()` — deletes all captured data
- `fun addBodyRenderer(renderer: BodyRenderer)` — registers custom renderer
- Internal references to DB, body storage, config (accessible within the module via `internal`)

### 2.2 Config — `api/NetstatConfig.kt`

Data class / builder with fields:
- `maxBodySize: Long = 250_000L`
- `redactHeaders: Set<String> = emptySet()`
- `retentionPeriod: RetentionPeriod = RetentionPeriod.ONE_DAY`
- `showNotification: Boolean = true`
- `notificationImportance: Int = NotificationManager.IMPORTANCE_LOW`
- `errorOnlyNotification: Boolean = false`
- `skipPaths: List<Regex> = emptyList()`
- `skipDomains: List<Regex> = emptyList()`

### 2.3 Public data models — `api/` package

- `NetstatRequest(method: String, url: String, headers: Map<String, List<String>>, body: ByteArray?, contentType: String?)`
- `NetstatResponse(code: Int, headers: Map<String, List<String>>, body: ByteArray?, contentType: String?, durationMs: Long)`
- `RetentionPeriod` enum: `ONE_HOUR, SIX_HOURS, ONE_DAY, ONE_WEEK, FOREVER`
- `BodyRenderer` interface (see TECHNICAL_ASSIGNMENT.md F3.2)

### 2.4 Verify

Run `./gradlew :netstat:assembleDebug` — public API must compile. No implementations yet, just interfaces and data classes.

---

## Step 3: Room Database & Body Storage

**Goal:** Implement persistence layer — Room entities, DAOs, file-based body storage.

### 3.1 Room Entities — `internal/data/db/`

**`TransactionEntity.kt`:**
```kotlin
@Entity(tableName = "transactions")
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String,           // "http", "websocket", etc.
    val timestamp: Long,        // epoch millis
    val status: String,         // "pending", "complete", "error"
)
```

**`HttpRequestEntity.kt`:**
```kotlin
@Entity(
    tableName = "http_requests",
    foreignKeys = [ForeignKey(entity = TransactionEntity::class, parentColumns = ["id"], childColumns = ["transactionId"], onDelete = ForeignKey.CASCADE)]
)
data class HttpRequestEntity(
    @PrimaryKey val transactionId: Long,
    val method: String,
    val url: String,
    val host: String,
    val path: String,
    val scheme: String,
    val headers: String,        // JSON-serialized Map<String, List<String>>
    val bodyRef: String?,       // file name in body storage dir
    val bodyPreview: String?,   // first ~8KB of body text for FTS
    val contentType: String?,
    val size: Long,
)
```

**`HttpResponseEntity.kt`:**
```kotlin
@Entity(
    tableName = "http_responses",
    foreignKeys = [ForeignKey(entity = TransactionEntity::class, parentColumns = ["id"], childColumns = ["transactionId"], onDelete = ForeignKey.CASCADE)]
)
data class HttpResponseEntity(
    @PrimaryKey val transactionId: Long,
    val statusCode: Int,
    val headers: String,        // JSON-serialized
    val bodyRef: String?,
    val bodyPreview: String?,
    val contentType: String?,
    val size: Long,
    val durationMs: Long,
    // TLS info
    val tlsVersion: String?,
    val cipherSuite: String?,
)
```

**`TransactionTagEntity.kt`:**
```kotlin
@Entity(
    tableName = "transaction_tags",
    primaryKeys = ["transactionId", "tag"],
    foreignKeys = [ForeignKey(entity = TransactionEntity::class, parentColumns = ["id"], childColumns = ["transactionId"], onDelete = ForeignKey.CASCADE)]
)
data class TransactionTagEntity(
    val transactionId: Long,
    val tag: String,
)
```

**`TransactionFts.kt`:**
```kotlin
@Fts4(contentEntity = TransactionSearchView::class)  // or use FTS5 if Room version supports
@Entity(tableName = "transactions_fts")
data class TransactionFts(
    val url: String,
    val requestHeaders: String,
    val responseHeaders: String,
    val requestBodyPreview: String,
    val responseBodyPreview: String,
)
```

Note: FTS setup may require a database view that joins the tables. Alternatively, create a denormalized `TransactionSearchContent` entity that is populated on insert. Choose the simpler approach at implementation time — a joined view is cleaner but Room FTS support for views can be tricky.

### 3.2 Combined query model — `internal/data/db/`

**`TransactionSummary.kt`** — used for the list UI (result of a JOIN query):
```kotlin
data class TransactionSummary(
    val id: Long,
    val type: String,
    val timestamp: Long,
    val status: String,
    val method: String?,
    val url: String?,
    val host: String?,
    val path: String?,
    val statusCode: Int?,
    val size: Long?,
    val durationMs: Long?,
    val tags: List<String>,     // populated separately or via GROUP_CONCAT
)
```

### 3.3 DAOs — `internal/data/db/`

**`TransactionDao.kt`:**
- `insertTransaction(entity: TransactionEntity): Long` — returns generated ID
- `insertHttpRequest(entity: HttpRequestEntity)`
- `insertHttpResponse(entity: HttpResponseEntity)`
- `insertTag(entity: TransactionTagEntity)`
- `insertTags(entities: List<TransactionTagEntity>)`
- `getTransactionsPaged(): PagingSource<Int, TransactionSummary>` — JOIN query across transactions + requests + responses, ordered by timestamp DESC
- `getTransactionById(id: Long): Flow<TransactionDetail>` — full detail for one transaction
- `searchTransactions(query: String): PagingSource<Int, TransactionSummary>` — FTS query
- `deleteAll()`
- `deleteOlderThan(timestamp: Long)`
- Filtered queries: accept filter parameters (method, statusCode range, host, tags, etc.) — use `@RawQuery` or multiple `@Query` methods with optional params. The simplest approach: build a `SupportSQLiteQuery` dynamically in a repository class.

**`TransactionDetail.kt`** — full data for detail screen:
```kotlin
data class TransactionDetail(
    val transaction: TransactionEntity,
    val request: HttpRequestEntity?,
    val response: HttpResponseEntity?,
    val tags: List<String>,
)
```

### 3.4 Room Database — `internal/data/db/NetstatDatabase.kt`

```kotlin
@Database(
    entities = [TransactionEntity::class, HttpRequestEntity::class, HttpResponseEntity::class, TransactionTagEntity::class],
    version = 1
)
@TypeConverters(...)
abstract class NetstatDatabase : RoomDatabase() {
    abstract fun transactionDao(): TransactionDao
}
```

Build with `Room.databaseBuilder(context, NetstatDatabase::class.java, "netstat-db")`.

### 3.5 Body Storage — `internal/data/body/BodyStorage.kt`

- Stores body files in `context.filesDir/netstat_bodies/`
- `fun write(id: String, inputStream: InputStream): String` — streams to file, returns file name
- `fun read(ref: String): File?` — returns the file
- `fun delete(ref: String)`
- `fun deleteAll()`
- `fun generateRef(): String` — UUID-based filename
- File naming: `{uuid}.body`
- For `body_preview`: read first 8192 bytes from the stream as text (detect charset from Content-Type, default UTF-8)

### 3.6 Repository — `internal/data/TransactionRepository.kt`

Orchestrates DAO + BodyStorage:
- `suspend fun saveHttpTransaction(request, response, tags)` — writes body files, inserts all entities in a single Room transaction
- `fun getTransactionsPaged(filters): PagingSource<Int, TransactionSummary>`
- `fun getTransactionDetail(id: Long): Flow<TransactionDetail>`
- `fun searchTransactions(query: String): PagingSource<Int, TransactionSummary>`
- `suspend fun clearAll()`
- `suspend fun deleteOlderThan(period: RetentionPeriod)`

### 3.7 Verify

Write a basic instrumented test: insert a transaction, query it back, verify fields. Run `./gradlew :netstat:connectedDebugAndroidTest`.

---

## Step 4: OkHttp Interceptor

**Goal:** Capture HTTP traffic from OkHttp and persist via repository.

### 4.1 `internal/interceptor/NetstatInterceptor.kt`

Implements `okhttp3.Interceptor`:

```kotlin
class NetstatInterceptor(
    private val repository: TransactionRepository,
    private val config: NetstatConfig,
    private val tagProvider: () -> List<String>,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()

        // Check skip rules
        if (shouldSkip(request.url)) return chain.proceed(request)

        // Capture request
        val netstatRequest = captureRequest(request)

        // Execute
        val startMs = SystemClock.elapsedRealtime()
        val response: Response
        try {
            response = chain.proceed(request)
        } catch (e: IOException) {
            // Save failed transaction
            saveTransaction(netstatRequest, error = e)
            throw e
        }

        // Capture response
        val durationMs = SystemClock.elapsedRealtime() - startMs
        val netstatResponse = captureResponse(response, durationMs)

        // Save async (don't block the chain)
        saveTransactionAsync(netstatRequest, netstatResponse, tagProvider())

        return response
    }
}
```

Key implementation details:
- `captureRequest()`: read request body into byte array (up to `maxBodySize`), apply header redaction
- `captureResponse()`: **multicast** the response body — read it into a buffer while also forwarding to the original ResponseBody. Use `response.peekBody()` or a TeeSource approach so the app still receives the full response.
- `saveTransactionAsync()`: launch a coroutine on a dedicated IO dispatcher to write to DB + body files. Do NOT block the interceptor.
- `shouldSkip()`: check URL against `config.skipPaths` and `config.skipDomains`
- Header redaction: replace values of redacted header names with `**`
- Body reading: respect `maxBodySize` — if body exceeds it, read up to the limit and mark as truncated

### 4.2 TLS info capture

If using as network interceptor, extract from `chain.connection()`:
- `connection.protocol()` → TLS version
- `connection.handshake()?.cipherSuite()` → cipher suite
- `connection.handshake()?.peerCertificates()` → cert chain (store for later, Phase 5)

If using as application interceptor, TLS info is not available — store null.

### 4.3 Wire up in `Netstat.kt`

`Netstat.okhttpInterceptor()` creates and returns a `NetstatInterceptor` with the repository, config, and current tag provider.

### 4.4 Verify

In the demo `app`, add an OkHttpClient with the interceptor. Make a few API calls (e.g., to a public API like jsonplaceholder.typicode.com). Query the Room DB directly (via App Inspection in Android Studio) to verify transactions are stored correctly.

---

## Step 5: Basic UI — Transaction List

**Goal:** Display captured transactions in a scrollable list.

### 5.1 `NetstatActivity.kt` — `internal/ui/`

```kotlin
class NetstatActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            NetstatTheme {
                NetstatNavHost()
            }
        }
    }
}
```

Register in `netstat/src/main/AndroidManifest.xml`:
```xml
<activity
    android:name=".internal.ui.NetstatActivity"
    android:exported="true"
    android:taskAffinity="aam.netstat.ui"
    android:label="Netstat"
    android:theme="@style/Theme.Netstat" />
```

Wire `Netstat.show(context)` to launch this activity via Intent.

### 5.2 Navigation — `internal/ui/navigation/NetstatNavHost.kt`

```kotlin
@Composable
fun NetstatNavHost() {
    val navController = rememberNavController()
    NavHost(navController, startDestination = "list") {
        composable("list") { TransactionListScreen(navController) }
        composable("detail/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) {
            val id = it.arguments?.getLong("id") ?: return@composable
            TransactionDetailScreen(id, navController)
        }
    }
}
```

### 5.3 Transaction List Screen — `internal/ui/list/TransactionListScreen.kt`

- ViewModel: `TransactionListViewModel` — holds `Pager(PagingConfig(pageSize = 30)) { repository.getTransactionsPaged(filters) }.flow.cachedIn(viewModelScope)`
- UI: `LazyColumn` with `collectAsLazyPagingItems()`
- Each item: `TransactionListItem` composable showing method, path, status code (color-coded), duration, size
- Toolbar: app bar with title "Netstat", clear button
- Tap item → `navController.navigate("detail/${item.id}")`
- FAB or toolbar button for "clear all"
- Empty state when no transactions

### 5.4 Transaction List Item — `internal/ui/list/TransactionListItem.kt`

A `Card` or `ListItem` composable:
```
┌──────────────────────────────────────────┐
│ GET    /api/users              200  120ms│
│ api.example.com                    1.2KB │
│ [auth] [v2]                             │  ← tag chips (Phase 2, leave space)
└──────────────────────────────────────────┘
```

- Status code colored: green (2xx), yellow (3xx), red (4xx/5xx), gray (pending)
- Method in bold monospace
- Duration right-aligned
- Timestamp as relative ("2s ago", "5m ago")

### 5.5 Theme — `internal/ui/theme/`

- `NetstatTheme.kt` — wraps `MaterialTheme` with Netstat-specific colors
- Support dark/light based on system setting
- Status code colors: define in theme (green, yellow, red, gray)
- Monospace font family for code/body content

### 5.6 Verify

Launch demo app, make API calls, tap the notification (or call `Netstat.show()`) to open the list. Verify transactions appear, scroll, and tap navigates to detail (detail screen can be a placeholder at this step).

---

## Step 6: Basic UI — Transaction Detail

**Goal:** Show full details of a single transaction.

### 6.1 Transaction Detail Screen — `internal/ui/detail/TransactionDetailScreen.kt`

- ViewModel: `TransactionDetailViewModel(id: Long)` — observes `repository.getTransactionDetail(id)` as Flow
- Three tabs using `TabRow` + `HorizontalPager` (or simple tab switching with state):
  - **Overview** — `OverviewTab.kt`
  - **Request** — `RequestTab.kt`
  - **Response** — `ResponseTab.kt`

### 6.2 Overview Tab — `internal/ui/detail/OverviewTab.kt`

Key-value list showing:
- URL (full, selectable/copyable)
- Method
- Protocol (HTTP/1.1, HTTP/2, etc.)
- Status code + status text
- Duration
- Request size / Response size
- TLS version + cipher suite (if available)
- Timestamp
- Tags (as chips)

Use a `LazyColumn` with `KeyValueRow` composable items.

### 6.3 Request Tab — `internal/ui/detail/RequestTab.kt`

- **Headers section**: collapsible list of header key-value pairs. Redacted headers show `**` as value.
- **Body section**: 
  - If no body: show "No request body"
  - If body exists: for MVP, show as plain text with monospace font in a scrollable `Text` composable
  - Body rendering will be enhanced in Step 9 (Phase 3)
- Copy body button in toolbar/FAB

### 6.4 Response Tab — `internal/ui/detail/ResponseTab.kt`

Same structure as Request tab but for response data.

### 6.5 Body viewer (basic) — `internal/ui/detail/BodyViewer.kt`

For now, a simple composable:
- Reads body content from file via `BodyStorage.read(ref)`
- Displays as `SelectionContainer { Text(content, fontFamily = FontFamily.Monospace) }`
- For large bodies (>1MB), show first 100KB with a "Body too large to display fully" message
- Will be replaced by virtualized viewer in Step 9

### 6.6 Verify

Tap a transaction in the list → detail opens with all three tabs populated. Verify headers, body, overview data is correct. Back button returns to list.

---

## Step 7: Notifications

**Goal:** Show a sticky notification during capture with counts and quick actions.

### 7.1 Notification Channel — `internal/notification/NetstatNotificationManager.kt`

- Create notification channel "netstat_capture" on init
- Importance level from config (default LOW)

### 7.2 Sticky Notification

- Updated on each transaction save (debounced — at most once per second)
- Title: "Netstat"
- Text: "42 requests · 3 errors"
- Tap: PendingIntent to launch NetstatActivity
- Actions:
  - "Pause" / "Resume" — toggles capture (interceptor skips saving when paused)
  - "Clear" — deletes all transactions
- Error-only mode: if `config.errorOnlyNotification`, only show notification when there are 4xx/5xx responses

### 7.3 Permission handling

- On Android 13+ (API 33), check POST_NOTIFICATIONS permission
- If not granted and notification is enabled, log a warning but don't crash
- The demo app should request the permission in its own code

### 7.4 Wire up

- `TransactionRepository.saveHttpTransaction()` calls `NetstatNotificationManager.onTransactionSaved()` after each save
- `Netstat.init()` creates the notification channel and posts initial notification (if enabled)
- `Netstat.clearAll()` resets notification counters

### 7.5 Verify

Make API calls → notification appears with correct counts. Tap → opens Netstat. "Clear" action works. Error count increments on 4xx/5xx responses.

---

## Step 8: Tags, Filtering & Search (Phase 2)

**Goal:** Add tagging, the hybrid filter UI, and two-tier search.

### 8.1 Tagging API

**Thread-local tag storage in `Netstat.kt`:**
```kotlin
private val currentTags = ThreadLocal<MutableList<String>>()

fun tag(vararg tags: String) {
    currentTags.get()?.addAll(tags) ?: currentTags.set(tags.toMutableList())
}

fun clearTags() { currentTags.remove() }

fun withTags(vararg tags: String, block: () -> Unit) {
    val prev = currentTags.get()
    tag(*tags)
    try { block() } finally { currentTags.set(prev) }
}

internal fun getCurrentTags(): List<String> = currentTags.get()?.toList() ?: emptyList()
```

The interceptor calls `Netstat.getCurrentTags()` when saving a transaction and inserts them as `TransactionTagEntity` rows.

**Auto-tagging rules — `api/TagRule.kt`:**
```kotlin
data class TagRule(
    val tag: String,
    val pathPattern: Regex? = null,
    val method: String? = null,
    val statusCodeRange: IntRange? = null,
    val predicate: ((NetstatRequest, NetstatResponse?) -> Boolean)? = null,
)
```

Stored in `Netstat` config. Evaluated after capture, matching rules add tags to the transaction.

### 8.2 Tag UI

- `TransactionListItem`: show tags as small `AssistChip` composables in a `FlowRow`
- `OverviewTab` in detail: show tags as chips, with an "Add tag" button (opens a dialog with text input + suggestions from existing tags)
- Add/remove tags updates `TransactionTagEntity` table

### 8.3 Filter State — `internal/ui/list/FilterState.kt`

```kotlin
data class FilterState(
    val protocol: String? = null,
    val method: String? = null,
    val statusCodeRange: IntRange? = null,
    val minDuration: Long? = null,
    val maxDuration: Long? = null,
    val minSize: Long? = null,
    val maxSize: Long? = null,
    val host: String? = null,
    val pathContains: String? = null,
    val includeTags: Set<String> = emptySet(),
    val excludeTags: Set<String> = emptySet(),
    val timeRange: LongRange? = null,
    val contentType: String? = null,
    val hasError: Boolean? = null,
    val searchQuery: String? = null,
)
```

### 8.4 Dynamic Query — `internal/data/TransactionRepository.kt`

Add a method that builds a `RawQuery` or `SupportSQLiteQuery` from `FilterState`:
- Start with base SELECT JOIN query
- Append WHERE clauses for each non-null filter
- For tags: use EXISTS subquery on `transaction_tags` table
- For FTS search: JOIN with `transactions_fts` using MATCH
- Return as `PagingSource`

### 8.5 Hybrid Filter UI — `internal/ui/list/`

**`FilterChipBar.kt`:**
- Horizontally scrollable `LazyRow` of `FilterChip` composables
- Always-visible chips: Method, Status, Tags
- Each chip: tap → dropdown/popup with options
- Method dropdown: "All", "GET", "POST", "PUT", "DELETE", "PATCH", etc.
- Status dropdown: "All", "2xx", "3xx", "4xx", "5xx", or text input for specific code
- Tags dropdown: list of existing tags with checkboxes
- Last chip: "More filters" → opens bottom sheet

**`MoreFiltersSheet.kt`:**
- Modal bottom sheet with remaining filter controls
- Duration: two text fields (min ms — max ms)
- Size: two text fields (min — max)
- Domain: text field
- Path: text field
- Time range: date/time pickers
- Content-Type: dropdown (json, xml, image, text, other)
- Has error: checkbox
- "Apply" and "Reset" buttons
- Active filters from the sheet also appear as chips in the chip bar with an X to remove

**`SavedFilterPresets.kt`:**
- "Save current filter" option in the filter bar overflow menu
- Saved as JSON in SharedPreferences (simple key-value)
- "Load preset" dropdown shows saved presets by name

### 8.6 Search UI

**Transaction list search bar** (Tier 1):
- Search icon in the top app bar → expands to text field
- As user types (debounced 300ms), updates `FilterState.searchQuery`
- ViewModel re-creates PagingSource with FTS MATCH query
- Matching transactions shown in list (FTS handles ranking)

**Body search in detail** (Tier 2):
- Search icon in request/response tab toolbar
- Expands to text field with result count ("3 of 17") and prev/next buttons
- Implementation:
  1. Read body file sequentially, find all match offsets
  2. Map offsets to line numbers via line-offset index
  3. Scroll to current match via `lazyListState.animateScrollToItem(lineNumber)`
  4. Highlight current match and other matches with different colors
- This requires the virtualized body viewer from Step 9 — implement the search mechanism alongside it

### 8.7 FTS Setup

Room FTS requires careful setup. Pragmatic approach:
- Create a `TransactionSearchContent` table (denormalized, populated via trigger or manual insert)
- Columns: `transactionId`, `url`, `requestHeaders`, `responseHeaders`, `requestBodyPreview`, `responseBodyPreview`
- Create FTS4/FTS5 virtual table on top of it
- On each transaction insert, also insert into `TransactionSearchContent`
- Search query: `SELECT transactionId FROM transactions_fts WHERE transactions_fts MATCH :query`

Alternative simpler approach if FTS proves complex: use LIKE queries with INSTR() for MVP. Slower but works. Graduate to FTS later if performance is a problem.

### 8.8 Verify

- Add tags programmatically → visible on list items and detail
- Filter by method/status/tags → list updates correctly
- Multiple filters compose correctly
- Search finds transactions by URL, header, body content
- Saved filter presets work

---

## Step 9: Body Rendering & Syntax Highlighting (Phase 3)

**Goal:** Rich body viewing with JSON tree, syntax highlighting, custom renderers.

### 9.1 Virtualized Body Viewer — `internal/ui/detail/VirtualizedBodyViewer.kt`

This replaces the basic body viewer from Step 6.

**For text-based bodies (any size):**
1. On open, build line-offset index: scan file for `\n` positions → `LongArray`
2. `LazyColumn` with `items(lineCount)` — each item reads its line from file by seeking to `lineOffsets[index]` and reading until `lineOffsets[index+1]`
3. Use `remember` + `derivedStateOf` to cache recently-read lines
4. Line numbers in a gutter column (fixed width, gray, right-aligned)
5. Monospace font throughout

**For bodies below size threshold (~1MB):**
- Load into memory, pass to `BodyRenderer` for rich rendering
- If no renderer matches, fall back to virtualized text

**For bodies above size threshold:**
- Always use virtualized plain text viewer
- Skip custom renderers

### 9.2 JSON Viewer — `internal/ui/detail/json/JsonViewer.kt`

For JSON bodies under the size threshold:

1. **Parse** JSON into a tree model: `JsonNode` sealed class with `ObjectNode`, `ArrayNode`, `StringNode`, `NumberNode`, `BooleanNode`, `NullNode`. Use `org.json` (built into Android) or kotlinx.serialization's `JsonElement`.

2. **Flatten** tree into a list of `JsonLine` items for `LazyColumn`:
   ```kotlin
   data class JsonLine(
       val depth: Int,            // indentation level
       val text: AnnotatedString, // syntax-highlighted content
       val path: String,          // JSON path e.g. "$.data.users[0]"
       val nodeId: String,        // unique ID for collapse state
       val isCollapsible: Boolean,
       val childCount: Int?,      // shown when collapsed: "{3 items}"
   )
   ```

3. **Collapse/expand** state: `mutableStateMapOf<String, Boolean>()` tracking which nodes are collapsed. When collapsed, skip children in the flattened list.

4. **Syntax highlighting** via `AnnotatedString.Builder`:
   - Keys: themed color (e.g., Material primary)
   - Strings: green
   - Numbers: blue
   - Booleans: orange
   - Null: gray
   - Punctuation ({, }, [, ], :, ,): default text color

5. **Path breadcrumb**: on tap/long-press of a line, show a small popup/snackbar with the JSON path. "Copy path" action.

6. **Copy subtree**: long-press a collapsible node → context menu with "Copy value" (serializes the subtree back to JSON string).

For large JSON (above threshold): fall back to virtualized text viewer with basic syntax highlighting per-line (just colorize tokens on visible lines using regex, no tree parsing).

### 9.3 Built-in Body Renderers — `internal/ui/detail/renderers/`

Each implements `BodyRenderer` interface.

**`ImageRenderer.kt`:**
- `canRender`: checks Content-Type starts with `image/`
- `Render`: use `BitmapFactory.decodeByteArray()` or Coil's `AsyncImage` to display inline
- Show image dimensions and size as metadata below

**`XmlRenderer.kt`:**
- `canRender`: Content-Type is `application/xml`, `text/xml`, or `text/html`
- `Render`: syntax-highlighted text (tags in one color, attributes in another, values in a third)
- Regex-based token highlighting on `AnnotatedString` — no need for a full XML parser for display

**`PlainTextRenderer.kt`:**
- `canRender`: Content-Type starts with `text/` or is unknown text
- `Render`: monospace text with line numbers (delegates to virtualized viewer for large bodies)

**`HexRenderer.kt`:**
- `canRender`: binary content types, or manual selection
- `Render`: classic hex dump — offset | hex bytes | ASCII. 16 bytes per line.
  ```
  00000000  48 54 54 50 2f 31 2e 31  20 32 30 30 20 4f 4b 0d  |HTTP/1.1 200 OK.|
  ```

**`FormDataRenderer.kt`:**
- `canRender`: `application/x-www-form-urlencoded` or `multipart/form-data`
- `Render`: parsed key-value table. For multipart, show each part with its headers and body.

### 9.4 Renderer Selection — `internal/ui/detail/BodySection.kt`

```kotlin
@Composable
fun BodySection(bodyRef: String?, contentType: String?, bodySize: Long) {
    // 1. Try custom renderers (user-registered first, then built-in)
    // 2. If body > SIZE_THRESHOLD, use VirtualizedBodyViewer
    // 3. Load body bytes
    // 4. Find matching renderer
    // 5. Render, with "Raw" toggle to switch to hex/plain text
    // 6. Dropdown to manually override renderer selection
}
```

- "Raw" toggle button in the toolbar switches to plain text / hex view regardless of Content-Type
- Dropdown menu lists all renderers that `canRender` returns true for, plus "Raw"

### 9.5 Body Search Integration

The virtualized body viewer (9.1) supports search:
- Search bar above the body content
- On search: scan file for matches, build match list with line numbers
- Highlight matches in rendered lines via `AnnotatedString` spans (yellow background for matches, orange for current match)
- Prev/next buttons + "Hit 3 of 17" counter
- Only available for text-based bodies; binary bodies show "Search not available for binary content"

For JSON viewer (9.2): search operates on the raw JSON text (not the tree), but highlights are shown on the rendered tree lines. Collapsed nodes that contain matches show a match indicator (e.g., a small dot or count badge).

### 9.6 Verify

- Open a JSON response → tree viewer with colored syntax, collapsible nodes
- Tap a node → path breadcrumb appears
- Collapse/expand works
- Open an image response → image displayed inline
- Open a large response (>1MB) → virtualized text, no OOM
- Search within body → highlights, prev/next navigation
- "Raw" toggle switches to plain text
- Manual renderer override via dropdown

---

## Step 10: Demo App & Polish

**Goal:** A functional demo app that exercises all features + polish pass.

### 10.1 Demo App — `app/`

- Simple app with buttons that trigger various API calls:
  - GET request (JSON response)
  - POST request with body
  - Request that returns an image
  - Request that returns a large JSON
  - Request that returns 404/500
  - Request with custom tags
- Display the Netstat overlay bubble (future, skip for MVP)
- Button to open Netstat UI
- Show how to initialize Netstat in Application class

### 10.2 Polish

- Error handling: graceful handling of corrupted body files, malformed JSON, etc.
- Edge cases: empty bodies, binary bodies with text Content-Type, very long URLs
- Memory: verify no leaks with LeakCanary in demo app
- Performance: profile with large datasets (insert 10,000 transactions, verify list scrolls at 60fps)
- Theme: verify dark mode works
- ProGuard/R8: add consumer proguard rules in `netstat/consumer-rules.pro` to keep Room entities, etc.

### 10.3 Verify

Full end-to-end: init → make calls → list shows them → filters work → search works → detail shows rich rendering → notifications work → clear all works.

---

## Implementation Order Summary

```
Step 1: Module setup + build verification
  │
Step 2: Data models + public API (no implementations)
  │
Step 3: Room DB + body storage + repository
  │
Step 4: OkHttp interceptor
  │  ← At this point, the library captures and stores data (no UI)
  │
Step 5: Transaction list UI (Paging + LazyColumn)
  │
Step 6: Transaction detail UI (basic text body viewer)
  │  ← At this point, MVP is functional as a basic inspector
  │
Step 7: Notifications
  │
Step 8: Tags, filters, search (Phase 2)
  │
Step 9: Body rendering + JSON viewer (Phase 3)
  │
Step 10: Demo app + polish
```

Each step should compile and be independently verifiable before moving to the next.
