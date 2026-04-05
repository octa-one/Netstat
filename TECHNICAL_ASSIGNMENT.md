# Netstat -- Technical Assignment

## Project Overview

Netstat is an on-device network debugging library for Android, inspired by Chucker but designed from scratch with a modern architecture. It provides developers with a powerful, extensible tool for inspecting, searching, filtering, and analyzing network traffic during development.

**Key differentiators from Chucker:**
- Jetpack Compose UI
- Multi-protocol support (HTTP, WebSocket, extensible for gRPC, SSE, custom)
- Tagging system with advanced filtering
- Virtualized rendering for large payloads with syntax highlighting
- Full-text search across all transactions
- Extensible response parsing (images, protobuf, custom formats)
- Modular architecture (core / interceptors / storage / UI)
- Not OkHttp-exclusive -- generic capture API with client-specific adapters

---

## UI Host: Separate Activity

Netstat UI is hosted in a **separate Activity** with its own task affinity.

**Design decisions:**
- Launched from notification, overlay bubble, or programmatically via `Netstat.show(context)`
- Separate `taskAffinity` -- appears as its own entry in Android Recents, does not pollute the host app's back stack
- `excludeFromRecents = false` -- developers can switch between their app and Netstat via recents
- Full-screen Compose Activity with Material 3 theming (DayNight), translucent system bars
- Multi-window / split-screen friendly (no extra work needed -- Activity gets this for free)
- The overlay bubble (F5.7) serves as a persistent in-app shortcut that launches this Activity on tap

**Why not alternatives:**
- Embedded Fragment/BottomSheet: requires host to use FragmentActivity, conflicts with host navigation, hard to launch from notification
- WindowManager overlay for full UI: requires SYSTEM_ALERT_WINDOW, complex input/back handling, no proper back stack
- Dialog-themed Activity: limits screen real estate, bad for reading JSON bodies and headers
- Note: the overlay bubble (F5.7) is a lightweight composable, not a WindowManager overlay -- it lives inside the app's Compose tree and requires no permissions

---

## Features

### Phase 1: Core Foundation

#### F1.1 -- Modular Architecture
- **Core module** (`netstat-core`): data models, capture API, storage interface, event bus, protocol extension point
- **Interceptor module** (`netstat-interceptor-okhttp`): OkHttp interceptor adapter
- **Storage module** (`netstat-storage`): Room-based persistence, retention policies
- **UI module** (`netstat-ui`): Compose-based inspection UI
- Modules are independently usable; UI module is optional
- Clean public API surface; internals are `internal`
- MVP only implements HTTP, but the data model and UI must not assume HTTP-only. Protocol extension interface to be designed in a future phase.

#### F1.2 -- Generic Capture API
- Not tied to OkHttp -- any HTTP client can feed data into Netstat
- Generic manual capture for any client:
  ```kotlin
  Netstat.logTransaction(
      request = NetstatRequest(method, url, headers, body),
      response = NetstatResponse(code, headers, body, duration)
  )
  ```
- OkHttp interceptor adapter as the primary convenience integration (Phase 1)
- Ktor plugin adapter (future phase)
- Retrofit annotation-based tagging (future phase)

#### F1.3 -- HTTP Transaction Capture (OkHttp Adapter)
- Capture full request: method, URL (scheme/host/path/query), headers, body, size, timestamp
- Capture full response: status code, headers, body, size, duration
- Capture TLS info: protocol version, cipher suite, certificate chain
- Capture timing breakdown: DNS lookup, TCP connect, TLS handshake, first byte, transfer
- Configurable max body size with truncation indicator
- Header redaction for sensitive values (Authorization, Cookie, etc.)
- Endpoint skipping via regex patterns on path or domain
- Support for both application-level and network-level interception

#### F1.4 -- Data Persistence
- Room database with normalized schema:
  - `Transaction` table (id, type, timestamp, tags, status)
  - `HttpRequest` table (method, url, headers, body_ref, body_preview, size)
  - `HttpResponse` table (status_code, headers, body_ref, body_preview, size, duration)
  - `WebSocketFrame` table (direction, opcode, payload_ref, timestamp)
  - `TransactionTag` table (transaction_id, tag)
  - FTS virtual table indexed on: URL, headers, body_preview (for transaction-level full-text search)
- `body_preview`: first ~8KB of body text stored in the DB, used for FTS indexing and list-level search. Enough for most API responses.
- `body_ref`: reference to full body file on disk. Used for body-level viewing and search in detail screen.
- **Body storage strategy**: store raw bytes after transport-encoding decompression (gzip/brotli/deflate). No format-level decoding (protobuf, msgpack, etc.) before storage — decoding happens at render time via BodyRenderers. This keeps stored data lossless, storage-efficient, and independent of decoder availability.
- Large body storage in files, referenced by ID (prevents OOM)
- Streaming body capture: bodies are written to file in chunks during transfer, never fully buffered in memory
- Configurable retention: 1 hour, 6 hours, 1 day, 1 week, forever
- Automatic cleanup via WorkManager
- Coroutine-based async data access throughout

#### F1.5 -- Transaction List UI
- Compose LazyColumn with transaction items
- Each item shows: protocol icon, method, URL path, status code (color-coded), duration, size, tags
- Color coding: green (2xx), yellow (3xx), red (4xx/5xx), gray (pending/cancelled)
- **Live updates via Room + Paging 3:**
  - DAO returns `PagingSource<Int, Transaction>`, not `Flow<List>`
  - Compose collects via `collectAsLazyPagingItems()` into LazyColumn
  - Room's `InvalidationTracker` fires on every write, invalidates the `PagingSource`
  - Only visible page + small buffer (~30-50 items) is re-queried — not the full table
  - Scrolling back loads older pages on demand
  - Filters/search change the DAO query (WHERE clause), same invalidation mechanism
- Auto-scroll to top for new transactions (configurable, can be paused when user scrolls up)
- Empty state with setup instructions
- Toolbar with search, filter, and clear actions

#### F1.6 -- Transaction Detail UI
- Tabbed layout: Overview / Request / Response
- **Overview tab**: URL, method, protocol, status, TLS info, timing breakdown, sizes, tags
- **Request tab**: collapsible headers list, body viewer with format detection
- **Response tab**: collapsible headers list, body viewer with format detection
- Copy individual values (URL, headers, body) to clipboard
- Share transaction as formatted text

#### F1.7 -- Notification System
- Sticky notification showing capture status: request count and error count
- Tap to open transaction list
- Quick actions: pause/resume capture, clear all
- **Error-only mode**: only post notifications on 4xx/5xx responses (reduces noise during normal development)
- Configurable importance: silent, low, default, high
- Android 13+ POST_NOTIFICATIONS permission handling
- Notification can be fully disabled via configuration

---

### Phase 2: Tags, Filtering & Search

#### F2.1 -- Tagging System
- Programmatic API to tag transactions:
  ```kotlin
  Netstat.tag("auth", "login-flow")  // tags applied to subsequent calls
  Netstat.withTags("checkout") { /* calls in this block are tagged */ }
  interceptor.addTagRule(PathPattern("/api/v2/auth.*"), "auth")
  ```
- Auto-tagging rules based on URL pattern, method, response code, or custom predicate
- Tags displayed as chips on transaction items and detail view
- Tag management: add/remove tags from detail view
- Color-coded tags (user-assignable or auto-generated)
- Tag suggestions based on existing tags

#### F2.2 -- Advanced Filtering
- **Hybrid filter UI:**
  - **Chip bar** (always visible, horizontally scrollable): most-used filters -- Method, Status, Tags
  - Tap a chip → dropdown/popup with options. Active filters show as filled chips with the selected value (e.g., "GET" instead of "Method")
  - **"More filters" chip** at the end of the bar opens a **bottom sheet** for remaining filters: Duration, Size, Domain, Path, Time range, Content-Type, Has error
  - Active filters from the bottom sheet also appear as chips in the bar, so all active filters are visible and individually removable
- Available filters:
  - **Protocol**: HTTP, WebSocket, Custom
  - **HTTP Method**: GET, POST, PUT, DELETE, PATCH, etc.
  - **Status code**: individual codes, ranges (2xx, 4xx), or custom range
  - **Duration**: faster than / slower than threshold
  - **Size**: request/response larger/smaller than threshold
  - **Domain**: specific host or pattern
  - **Path**: contains substring or matches regex
  - **Tags**: include/exclude specific tags (AND/OR logic)
  - **Time range**: from/to timestamps
  - **Content-Type**: json, xml, image, text, etc.
  - **Has error**: boolean
- Filters are composable (AND logic between different filter types)
- Save/load filter presets
- Filter state preserved across app restarts (within session)

#### F2.3 -- Full-Text Search (Two-Tier Architecture)

**Tier 1: Transaction-level search (Room FTS)**
- Search bar in transaction list filters across all transactions
- Backed by Room FTS5 virtual table indexed on URL, headers, and body_preview (~8KB)
- Fast across thousands of transactions
- Match highlighting in list items
- Sufficient for most API responses; huge bodies are covered by body_preview truncation

**Tier 2: Body-level search (file scan)**
- Search within transaction detail: search inside full request/response body on disk
- **Text-based bodies only** (JSON, XML, HTML, plain text, form data). Binary bodies (protobuf, images, msgpack, etc.) show "Search not available for binary content" hint in the detail view.
- Sequential scan of the body file (or memory-mapped for very large files)
- Pre-built line-offset index for virtualized rendering (LazyColumn shows only visible lines)
- Match positions mapped to line numbers via binary search
- Visible lines rendered with `AnnotatedString` highlight spans; non-visible lines pay zero cost
- Navigate between matches (previous/next) via `animateScrollToItem`
- Search result count indicator ("Hit 3 of 17")
- Handles 50MB+ bodies without OOM

**Shared:**
- Case-sensitive / case-insensitive toggle
- Regex search support (optional toggle)
- Search history (recent searches)

#### F2.4 -- Saved Filters (Bookmarks)
- Bookmark individual transactions for quick access
- Save current filter combination as a named preset
- Presets persist across app restarts
- Quick-switch between saved presets from the filter bar
- Keep it lightweight -- no collections/folders/notes, just bookmarks and filter presets

---

### Phase 3: Body Rendering & Syntax Highlighting

#### F3.1 -- JSON Viewer
- Syntax highlighting: keys, strings, numbers, booleans, null in distinct colors
- Collapsible/expandable nodes for objects and arrays
- Line numbers
- Path breadcrumb (e.g., `$.data.users[0].name`) on tap/selection
- Copy node value or subtree
- Virtualized rendering for large JSON (only visible lines are rendered)
- Handle JSON files up to 50MB without OOM or ANR
- Dark/light theme support
- Monospace font

#### F3.2 -- Custom Body Renderers
- **Size threshold (~1-2MB):** bodies below the threshold are loaded into memory as `ByteArray` and passed to custom renderers. Bodies above the threshold fall back to plain text with virtualized LazyColumn rendering (line-offset indexing, search still works). No streaming renderer API needed — most API responses are small.
- `BodyRenderer` interface:
  ```kotlin
  interface BodyRenderer {
      fun canRender(contentType: String, body: ByteArray): Boolean
      @Composable
      fun Render(body: ByteArray, modifier: Modifier)
  }
  ```
- Built-in renderers:
  - **JSON**: tree viewer with syntax highlighting (F3.1)
  - **Image**: inline image display (JPEG, PNG, WebP, GIF, SVG)
  - **XML/HTML**: syntax-highlighted text
  - **Plain text**: with line numbers
  - **Binary/Hex**: hex dump view with ASCII sidebar
  - **Form data**: parsed key-value table (application/x-www-form-urlencoded, multipart)
  - **Protobuf**: raw field display (without .proto schema), or decoded if schema provided
- Users register custom renderers:
  ```kotlin
  Netstat.addBodyRenderer(MyCustomRenderer())
  ```
- Renderer selection: auto-detect from Content-Type, with manual override dropdown
- Raw view toggle (always show raw bytes regardless of renderer)

---

### Phase 4: WebSocket Support

#### F4.1 -- WebSocket Connection Capture
- Capture WebSocket lifecycle: opening handshake, frames, close
- OkHttp WebSocketListener adapter:
  ```kotlin
  val listener = Netstat.wrapWebSocketListener(myListener)
  client.newWebSocket(request, listener)
  ```
- Capture metadata: URL, request/response headers, close code/reason
- Connection status indicator: connecting, open, closing, closed, failed

#### F4.2 -- WebSocket Frame Inspector
- Frames are stored as transactions in the same Room DB table, filterable by protocol type
- **Throttled writes for chatty connections:** frames are batched (e.g., collected for 500ms, then flushed to DB in a single Room transaction). UI updates at most twice per second, not per-frame.
- Chronological list of frames (sent and received)
- Direction indicator (outgoing / incoming) with distinct colors
- Frame type: text, binary, ping, pong, close
- Payload display with appropriate renderer (JSON highlighting for text frames)
- Frame size and timestamp
- Frame filtering: by direction, type, content search
- Live streaming: new frames appear in real-time while connection is open

#### F4.3 -- WebSocket Analytics
- Connection duration
- Frame count (sent/received)
- Total data transferred (sent/received)
- Frame rate over time (simple sparkline chart)
- Latency estimation (ping/pong round-trip)

---

### Phase 5: Advanced Features

#### F5.1 -- Export & Sharing
- Lives in the UI module
- Export formats:
  - **HAR** (HTTP Archive): standard format, importable by Chrome DevTools / Charles
  - **cURL**: copy as cURL command
  - **Postman Collection**: importable by Postman
  - **Plain text**: human-readable formatted text
  - **JSON**: raw transaction data
- Batch export: selected transactions or all matching current filter
- Share via Android share sheet

#### F5.2 -- Certificate & TLS Inspector
- View server certificate chain (subject, issuer, validity, fingerprint)
- Certificate pinning status indicator
- TLS protocol version and cipher suite
- Warning indicators for weak ciphers or expired certificates
- Accessible from transaction detail Overview tab

#### F5.3 -- Cookie Viewer
- Display cookies per domain
- Cookie attributes: name, value, domain, path, expires, secure, httpOnly, sameSite
- Track cookie changes across requests (added, modified, removed)
- Cookie timeline

#### F5.4 -- Performance Timeline (lower priority)
- Alternative view mode for the transaction list (toggle in toolbar: list / timeline)
- Horizontal time axis, each request is a bar
- Bar segments show phases: DNS / connect / TLS / waiting / transfer (color-coded)
- Concurrent requests stacked vertically
- Pinch-to-zoom on time axis
- Tap a bar to navigate to transaction detail
- Useful for spotting: sequential chains that should be parallel, slow DNS, TLS overhead
- **Note**: UI design for this feature needs further exploration -- the challenge is fitting a meaningful waterfall into a phone screen. Consider landscape mode or a horizontally scrollable view with a minimap.

#### F5.5 -- Compose Overlay
- A composable wrapper that the developer places around their app content:
  ```kotlin
  NetstatOverlay {
      MyApp() // app content
  }
  ```
- Renders a floating bubble inside the Compose tree (no SYSTEM_ALERT_WINDOW, no WindowManager)
- Bubble is draggable within the app window
- Shows live request count; turns red when errors occur
- Long-press bubble: tooltip with summary ("12 calls, 2 errors, last: GET /feed 200")
- Tap bubble: opens full-screen Netstat Activity
- No mini-list in the overlay -- the bubble is just a quick-access shortcut
- Configurable: enabled/disabled, initial position
- No special permissions required
- Limitation: only visible within the Activity that hosts the composable (multi-activity apps would need to add it to each Activity). Acceptable trade-off for simplicity.

---

## Non-Functional Requirements

### Performance
- Transaction list must render smoothly at 60fps with 10,000+ transactions
- JSON viewer must handle 50MB files without OOM or ANR
- Body capture must not add more than 5ms overhead per request
- Database operations must never run on the main thread
- Memory footprint of the library < 10MB (excluding captured data)
- Large response bodies streamed to disk, never fully held in memory

### Compatibility
- minSdk 28 (Android 9)
- Kotlin-first API, Java-compatible where practical
- OkHttp 4.x and 5.x support
- Compose BOM alignment with consumer app (no version conflicts)

### Security
- No captured data leaves the device (no cloud sync, no analytics)
- Header redaction is applied before storage (redacted values never touch disk)
- Database is stored in app-internal storage (not accessible without root)

### Testing
- Unit tests for core data models and filtering logic
- Integration tests for interceptor capture accuracy
- UI tests for critical flows (list, detail, search, filter)
- Screenshot tests for body renderers

---

## Module Structure

**MVP: single `netstat` library module.** Split into sub-modules (core, storage, interceptor, ui) later when boundaries are proven.

```
Netstat/
  app/                   -- Sample/demo app for development and testing
  netstat/               -- Library module (single module for MVP)
    api/                 -- Public API: Netstat object, config, capture interfaces
    internal/
      data/              -- Room DB, DAOs, entities, file-based body storage
      interceptor/       -- OkHttp adapter
      ui/                -- Compose screens: list, detail, search, filters, renderers
      notification/      -- Notification manager
```

**Initialization:**
```kotlin
// in Application.onCreate()
Netstat.init(this) {
    maxBodySize(250_000)
    redactHeaders("Authorization", "Cookie")
    retention(RetentionPeriod.ONE_DAY)
    showNotification(true)
}

// in OkHttpClient setup
val client = OkHttpClient.Builder()
    .addInterceptor(Netstat.okhttpInterceptor())
    .build()
```

**In-app navigation:** Compose Navigation within the single Netstat Activity (list → detail with back stack).

---

## MVP Scope

**MVP = Phases 1 + 2 + 3.** This delivers a complete, usable inspector with capture, filtering, search, tags, and rich body rendering.

## Phase Summary

| Phase | Focus | Key Deliverables | MVP |
|-------|-------|-------------------|-----|
| 1 | Core Foundation | Generic capture API, OkHttp adapter, persistence, list/detail UI, notifications | Yes |
| 2 | Tags & Search | Tagging system, advanced filters (hybrid chip bar + bottom sheet), full-text search, saved filter presets | Yes |
| 3 | Body Rendering | JSON tree viewer, syntax highlighting, custom renderers (with size threshold for large bodies) | Yes |
| 4 | WebSocket | WS lifecycle capture, frame inspector (throttled writes), analytics | No |
| 5 | Advanced | Export, TLS inspector, cookies, timeline*, overlay | No |

\* = lower priority within phase

---

## Future Plans (not in MVP scope)

Features deferred for post-MVP consideration:

- **API Analytics Dashboard** -- aggregate per-endpoint stats (P50/P95/P99 response time, error rate, call frequency), top slow/error endpoints, simple charts, time-windowed views. Needs design decisions on computation strategy (on-the-fly SQL vs. pre-computed aggregates).
- **Response Mocking** -- mock rules (URL pattern + method -> fake response), intercept at interceptor level, "create mock from captured response" flow, delay simulation. Needs design for how mock engine integrates with the generic capture API for non-OkHttp clients.
- **Protocol Extension Interface** -- formal plugin API for adding new protocol types (gRPC, SSE, custom). Data model and UI should not assume HTTP-only, but the extension interface itself is deferred.
- **Ktor Plugin Adapter** -- client adapter for Ktor HTTP client.
- **Retrofit Annotation-based Tagging** -- `@Tag("auth")` annotations on Retrofit service methods.

---

## Technology Stack

- **Language**: Kotlin
- **UI**: Jetpack Compose + Material 3
- **Storage**: Room + file-based body storage
- **Async**: Kotlin Coroutines + Flow
- **DI**: Manual (no framework dependency imposed on consumers)
- **Build**: Gradle KTS, version catalog
- **Min SDK**: 28
