# Netstat -- Phase 4 Implementation Plan (WebSocket Support)

Reference: `TECHNICAL_ASSIGNMENT.md` section "Phase 4: WebSocket Support" (F4.1–F4.3).
Prerequisite: Phases 1–3 complete.

## Goal

Add WebSocket traffic capture alongside HTTP. WS frames are stored in the same Room database (new table), appear in the transaction list filterable by protocol, and have their own detail UI for the frame stream.

**Key constraints:**
- Chatty WebSocket connections (100+ frames/sec) must not overwhelm the UI or DB
- Frames are batched in memory and flushed every 500ms
- Frames link to a parent WS transaction (the connection itself)
- Frame list UI uses Paging 3, same as the transaction list

---

## Step 1: Data Model Changes

### 1.1 WebSocketFrameEntity — `internal/data/db/WebSocketFrameEntity.kt`

```kotlin
@Entity(
    tableName = "websocket_frames",
    foreignKeys = [ForeignKey(
        entity = TransactionEntity::class,
        parentColumns = ["id"],
        childColumns = ["transactionId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("transactionId")]
)
data class WebSocketFrameEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val transactionId: Long,
    val direction: String,      // "OUTGOING" / "INCOMING"
    val frameType: String,      // "TEXT", "BINARY", "PING", "PONG", "CLOSE"
    val payloadRef: String?,    // body file ref for large payloads
    val payloadPreview: String?,// first ~8KB for small/text frames
    val size: Long,
    val timestamp: Long,
    val closeCode: Int? = null,
    val closeReason: String? = null,
)
```

### 1.2 TransactionEntity changes

Add WS-specific fields (nullable):
- `wsConnectionStatus: String?` — "CONNECTING", "OPEN", "CLOSING", "CLOSED", "FAILED"
- `wsCloseCode: Int?`
- `wsCloseReason: String?`

For HTTP transactions, these stay null. The `type` column (already exists) distinguishes "http" vs "websocket".

### 1.3 DB Migration — `internal/data/db/NetstatDatabase.kt`

Bump database version (e.g., 2 → 3). Add migration:
```kotlin
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE transactions ADD COLUMN wsConnectionStatus TEXT")
        db.execSQL("ALTER TABLE transactions ADD COLUMN wsCloseCode INTEGER")
        db.execSQL("ALTER TABLE transactions ADD COLUMN wsCloseReason TEXT")
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS websocket_frames (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                transactionId INTEGER NOT NULL,
                direction TEXT NOT NULL,
                frameType TEXT NOT NULL,
                payloadRef TEXT,
                payloadPreview TEXT,
                size INTEGER NOT NULL,
                timestamp INTEGER NOT NULL,
                closeCode INTEGER,
                closeReason TEXT,
                FOREIGN KEY(transactionId) REFERENCES transactions(id) ON DELETE CASCADE
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX index_websocket_frames_transactionId ON websocket_frames(transactionId)")
    }
}
```

Register migration in the Room builder. Also add combined skip-migration (e.g., 1→3) if needed.

### 1.4 Add entity to `@Database`

Add `WebSocketFrameEntity::class` to the entities array in `NetstatDatabase`.

### 1.5 Verify

`./gradlew :netstat:assembleDebug` must compile. Run demo app — existing HTTP transactions must still load correctly with the new DB version.

---

## Step 2: DAO + Repository Methods

### 2.1 TransactionDao additions — `internal/data/db/TransactionDao.kt`

```kotlin
@Insert
suspend fun insertWebSocketFrame(frame: WebSocketFrameEntity): Long

@Insert
suspend fun insertWebSocketFrames(frames: List<WebSocketFrameEntity>)

@Query("SELECT * FROM websocket_frames WHERE transactionId = :transactionId ORDER BY timestamp ASC")
fun getFramesPaged(transactionId: Long): PagingSource<Int, WebSocketFrameEntity>

@Query("SELECT * FROM websocket_frames WHERE id = :id")
suspend fun getFrameById(id: Long): WebSocketFrameEntity?

@Query("SELECT COUNT(*) FROM websocket_frames WHERE transactionId = :transactionId")
fun getFrameCount(transactionId: Long): Flow<Int>

@Query("SELECT SUM(size) FROM websocket_frames WHERE transactionId = :transactionId AND direction = :direction")
fun getTotalFrameSize(transactionId: Long, direction: String): Flow<Long?>

@Query("UPDATE transactions SET wsConnectionStatus = :status, wsCloseCode = :code, wsCloseReason = :reason WHERE id = :id")
suspend fun updateWebSocketStatus(id: Long, status: String, code: Int?, reason: String?)
```

### 2.2 TransactionRepository additions

- `suspend fun createWebSocketTransaction(request: NetstatRequest, tags: List<String>): Long` — creates the parent transaction row, returns ID
- `suspend fun updateWebSocketOpened(id: Long, response: NetstatResponse)` — stores the upgrade response headers, sets status to "OPEN"
- `suspend fun saveWebSocketFrames(frames: List<WebSocketFrameEntity>)` — batch insert (writes body files for large payloads, inserts rows in one Room transaction)
- `suspend fun updateWebSocketClosed(id: Long, code: Int, reason: String?)` — sets status to "CLOSED"/"FAILED"
- `fun getFramesPaged(transactionId: Long): PagingSource<Int, WebSocketFrameEntity>`

### 2.3 Verify

Write an instrumented test: create a WS transaction, insert some frames, query frames paged, verify order and count.

---

## Step 3: Frame Buffer (Throttled Writes)

### 3.1 WebSocketFrameBuffer — `internal/data/WebSocketFrameBuffer.kt`

Core problem: a chatty WS emits frames faster than the UI/DB can handle. Solution: buffer frames in memory, flush every 500ms to Room in a single transaction.

```kotlin
internal class WebSocketFrameBuffer(
    private val repository: TransactionRepository,
    private val scope: CoroutineScope,
    private val flushIntervalMs: Long = 500L,
) {
    private val pending = mutableMapOf<Long, MutableList<WebSocketFrameEntity>>()
    private val mutex = Mutex()
    private var flushJob: Job? = null

    fun enqueue(frame: WebSocketFrameEntity) {
        scope.launch {
            mutex.withLock {
                pending.getOrPut(frame.transactionId) { mutableListOf() }.add(frame)
                scheduleFlush()
            }
        }
    }

    private fun scheduleFlush() {
        if (flushJob?.isActive == true) return
        flushJob = scope.launch {
            delay(flushIntervalMs)
            flush()
        }
    }

    suspend fun flush() {
        val toFlush: List<WebSocketFrameEntity>
        mutex.withLock {
            toFlush = pending.values.flatten()
            pending.clear()
        }
        if (toFlush.isNotEmpty()) {
            repository.saveWebSocketFrames(toFlush)
        }
    }

    suspend fun flushForTransaction(transactionId: Long) {
        // Force-flush when connection closes so close frame is persisted immediately
    }
}
```

Owned by `NetstatDelegateImpl` (one instance, module-wide).

### 3.2 Verify

Unit test: enqueue 1000 frames, verify they're flushed in batches, not one-by-one.

---

## Step 4: OkHttp WebSocket Adapter

### 4.1 NetstatWebSocketListener — `internal/interceptor/NetstatWebSocketListener.kt`

Wraps a user-provided `WebSocketListener`. Captures lifecycle events into Netstat while passing them through.

```kotlin
internal class NetstatWebSocketListener(
    private val delegate: WebSocketListener,
    private val repository: TransactionRepository,
    private val frameBuffer: WebSocketFrameBuffer,
    private val scope: CoroutineScope,
    private val tagProvider: () -> List<String>,
) : WebSocketListener() {

    private val transactionId = CompletableDeferred<Long>()

    override fun onOpen(webSocket: WebSocket, response: Response) {
        scope.launch {
            val id = transactionId.await()
            repository.updateWebSocketOpened(id, captureResponse(response))
        }
        delegate.onOpen(webSocket, response)
    }

    override fun onMessage(webSocket: WebSocket, text: String) {
        scope.launch {
            val id = transactionId.await()
            frameBuffer.enqueue(buildFrame(id, "INCOMING", "TEXT", text.toByteArray()))
        }
        delegate.onMessage(webSocket, text)
    }

    override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
        scope.launch {
            val id = transactionId.await()
            frameBuffer.enqueue(buildFrame(id, "INCOMING", "BINARY", bytes.toByteArray()))
        }
        delegate.onMessage(webSocket, bytes)
    }

    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
        scope.launch {
            val id = transactionId.await()
            frameBuffer.flushForTransaction(id)
            repository.updateWebSocketClosed(id, code, reason)
        }
        delegate.onClosing(webSocket, code, reason)
    }

    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { /* similar */ }
    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { /* similar */ }

    internal suspend fun initTransaction(request: Request, tags: List<String>) {
        val id = repository.createWebSocketTransaction(captureRequest(request), tags)
        transactionId.complete(id)
    }
}
```

**Why CompletableDeferred:** the WS handshake happens async. `onOpen()` can fire before `createWebSocketTransaction()` finishes if we're not careful. Using `CompletableDeferred<Long>` ensures the frame handlers wait until the parent transaction ID is known.

### 4.2 Outgoing frames — `internal/interceptor/NetstatWebSocket.kt`

OkHttp's `WebSocket` interface has `send(text)` and `send(bytes)`. To capture outgoing frames, wrap the `WebSocket` returned from `client.newWebSocket()`.

```kotlin
internal class NetstatWebSocket(
    private val delegate: WebSocket,
    private val transactionId: Long,
    private val frameBuffer: WebSocketFrameBuffer,
) : WebSocket by delegate {

    override fun send(text: String): Boolean {
        frameBuffer.enqueue(buildFrame(transactionId, "OUTGOING", "TEXT", text.toByteArray()))
        return delegate.send(text)
    }

    override fun send(bytes: ByteString): Boolean {
        frameBuffer.enqueue(buildFrame(transactionId, "OUTGOING", "BINARY", bytes.toByteArray()))
        return delegate.send(bytes)
    }

    override fun close(code: Int, reason: String?): Boolean {
        // Capture close frame
        return delegate.close(code, reason)
    }
}
```

### 4.3 Public API — `api/Netstat.kt`

```kotlin
fun wrapWebSocketListener(listener: WebSocketListener): WebSocketListener
```

Consumer usage:
```kotlin
val listener = Netstat.wrapWebSocketListener(myListener)
val ws = client.newWebSocket(request, listener)
```

For outgoing frame capture, the wrapped listener's `onOpen` hands back a wrapped `WebSocket` — but OkHttp doesn't make that easy. Alternative: expose a helper `Netstat.wrapWebSocket(webSocket, transactionId)` that the consumer calls in their own `onOpen`, OR return a wrapped WebSocket from a helper factory. Pick whichever is less intrusive.

Simplest approach: consumer uses `Netstat.newWebSocket(client, request, listener)` helper that handles wrapping end-to-end.

### 4.4 Verify

In demo app, open a WS connection to `wss://echo.websocket.events`. Send a few text and binary messages. Verify:
- A WS transaction appears in the list with status OPEN
- Frames are captured (both directions)
- Closing the connection updates status to CLOSED

---

## Step 5: Transaction List — WS Display

### 5.1 List item rendering

In `TransactionListItem`, detect `type == "websocket"` and render differently:
- Protocol icon: WS vs. HTTP
- Show connection status ("OPEN", "CLOSED", etc.) instead of HTTP status code
- Show frame count instead of response size (query from `WebSocketFrameCountFlow`)
- Duration: for open connections, "ongoing"; for closed, actual duration

### 5.2 Filter: Protocol

Add WebSocket option to the protocol filter chip (Phase 2's filter UI). Already specified in the technical assignment — add it to `FilterState.protocol`.

### 5.3 Verify

Make HTTP and WS calls in the demo app. Both show up in the list with distinct icons and info. Filter by protocol works.

---

## Step 6: WebSocket Detail Screen

### 6.1 WebSocketDetailScreen — `internal/ui/detail/websocket/WebSocketDetailScreen.kt`

Replaces the HTTP detail tabs when the transaction is WS-type. Layout:

```
┌────────────────────────────────────────┐
│  ← wss://echo.websocket.events         │
├────────────────────────────────────────┤
│ Overview | Headers | Frames | Analytics│
├────────────────────────────────────────┤
│ (selected tab content)                 │
└────────────────────────────────────────┘
```

- **Overview**: URL, connection status, open duration, close code/reason, tags
- **Headers**: upgrade request + response headers (from HttpRequestEntity + HttpResponseEntity linked to this transaction)
- **Frames**: the frame list (see 6.2)
- **Analytics**: frame counts, data transferred, etc. (see Step 7)

### 6.2 Frame List — `internal/ui/detail/websocket/FrameListTab.kt`

- Paged list via `getFramesPaged(transactionId)`
- LazyColumn with `collectAsLazyPagingItems()`
- Each item: `FrameListItem` showing:
  - Direction arrow (↓ incoming / ↑ outgoing) in distinct colors
  - Frame type badge (TEXT, BINARY, PING, PONG, CLOSE)
  - Payload preview (first line of text, or "[binary N bytes]")
  - Timestamp (relative)
  - Size
- Tap frame → frame detail (see 6.3)
- Auto-scroll to bottom for new frames (configurable, pauses when user scrolls up)

### 6.3 Frame Filtering

Small toolbar above the frame list:
- Direction filter: All / Incoming / Outgoing
- Type filter: All / Text / Binary / Control (ping/pong/close)
- Search field: content search within text frames

### 6.4 Frame Detail — `internal/ui/detail/WebSocketFrameDetailScreen.kt`

Full view of a single frame:
- Frame metadata (direction, type, size, timestamp)
- Payload rendered with `BodySection` (same component as HTTP body — reuses JSON viewer, syntax highlighting, renderers)
- Text frames use JSON renderer when content looks like JSON
- Binary frames use hex renderer

### 6.5 Live Updates

While the screen is open and the WS connection is still active, new frames should appear automatically. Since it's backed by Paging 3 + Room's InvalidationTracker, frame inserts auto-trigger UI updates. The throttled buffer (Step 3) ensures UI is updated at most twice per second.

### 6.6 Verify

Open a WS detail screen. Send messages from demo app. Verify new frames appear smoothly. Tap a frame → payload rendered correctly.

---

## Step 7: WebSocket Analytics Tab

### 7.1 AnalyticsTab — `internal/ui/detail/websocket/AnalyticsTab.kt`

Simple stat display (no fancy charts for MVP of this feature):
- Connection duration (live-updating for open connections)
- Frames sent / received (counts from Flow)
- Total bytes sent / received
- Average frame size
- Frame rate over last 10 seconds (computed in-memory from recent timestamps)

### 7.2 Sparkline (optional polish)

Small Compose Canvas showing frames-per-second over the last 60 seconds. Simple line chart, no axes. Skip if time-constrained.

### 7.3 Verify

Open analytics tab for an active WS connection. Send frames in bursts. Verify counts update. Close connection — duration freezes.

---

## Step 8: Demo App — WebSocket Examples

Add to the demo app:
- "Open WebSocket" button — connects to `wss://echo.websocket.events`
- "Send text" button — sends a JSON message
- "Send binary" button — sends random bytes
- "Close" button — closes the connection
- Show current connection state

### Verify

Full end-to-end: demo opens WS → list shows it → detail → frames tab → messages flow in real time → close → status updates.

---

## Phase 4 Completion Checklist

- [ ] DB migrated to new version with `websocket_frames` table
- [ ] TransactionRepository has WS methods
- [ ] WebSocketFrameBuffer batches writes at 500ms
- [ ] NetstatWebSocketListener captures handshake, frames, close
- [ ] Outgoing frames captured via WebSocket wrapper
- [ ] List shows WS transactions distinctly
- [ ] Protocol filter includes WebSocket
- [ ] Detail screen has Overview / Headers / Frames / Analytics tabs
- [ ] Frame list uses Paging, filters work, live updates
- [ ] Frame detail reuses BodySection for payload rendering
- [ ] Analytics shows counts and data transferred
- [ ] Demo app has WS buttons
- [ ] `./gradlew :netstat:assembleDebug` passes
