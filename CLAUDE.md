# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project

Netstat is an on-device network inspection library for Android (a Chucker alternative): OkHttp interceptors capture HTTP/WebSocket traffic into Room + body files, and a bundled Jetpack Compose UI browses, searches, and exports it. Three Gradle modules:

- `:netstat` — client-agnostic core (storage, UI, generic capture API). Contains zero `okhttp3` references — keep it that way; okhttp is not even on its compile classpath.
- `:netstat-okhttp` — OkHttp adapter (interceptors, event listener, WebSocket wrappers). Public entry: `aam.netstat.okhttp.NetstatOkHttp` (`configure`, `interceptor`, `newWebSocket`, ...). Future adapters (Ktor, Cronet) follow this pattern as sibling modules.
- `:app` — demo app that exercises the library.

Reference docs at repo root (`TECHNICAL_ASSIGNMENT.md`, `IMPLEMENTATION_PLAN.md`, `PHASE_4_PLAN.md`, `PHASE_5_PLAN.md`) are feature specs / plans, not current-state documentation.

## Commands

```bash
./gradlew :netstat:assembleDebug          # build the core library
./gradlew :netstat-okhttp:assembleDebug   # build the OkHttp adapter
./gradlew :app:assembleDebug              # build the demo app
./gradlew :netstat:testDebugUnitTest      # run unit tests (JVM-only; currently the text-search engine)
./gradlew :netstat:testDebugUnitTest --tests "aam.netstat.internal.util.textsearch.FileTextSearcherTest"   # single test class
./gradlew :netstat:lint                   # Android lint
```

Toolchain: AGP 9.x + Kotlin 2.2 + KSP (Room, Moshi codegen, Dagger). Note the AGP 9 `compileSdk { version = release(36) { minorApiLevel = 1 } }` DSL in build files — keep that form. Dependencies go through the version catalog (`gradle/libs.versions.toml`).

## Architecture

### Public API vs internal

Package `aam.netstat.api` is the core public surface (`Netstat`, `NetstatConfig`, `NetstatRequest/Response`, `BodyRenderer`, `NetstatOverlay`, ...). Everything under `aam.netstat.internal` is Kotlin-`internal`, with one deliberate exception: a narrow set of classes is `public` + `@RestrictTo(LIBRARY_GROUP)` so `:netstat-okhttp` can reach them across the module boundary (`NetstatRuntime` — the bridge object exposing repository/bodyStorage/config/ioScope/notificationManager and isPaused/currentTags — plus `TransactionRepository`, `BodyStorage`, `NetstatNotificationManager`, `WebSocketFrameBuffer`, `WebSocketFrameRecord`, `StreamRecorder`, `ConnectionPhase`, `PhaseTimingResult`, `CertificateSerializer`). When adding to this surface, keep members that adapters don't need marked `internal`.

The api package is bridged to internals by a delegate: `Netstat.init()` calls `NetstatDelegateImpl.install()`, which registers itself with `NetstatInitializer`; api-package code talks only to `NetstatInitializer`, never to internal classes directly. Keep new functionality internal unless it is explicitly part of the API.

### Dependency injection

Dagger 2 with a single `@Singleton` component, `internal/di/NetstatComponent`, created once in `NetstatDelegateImpl.onInit()` with the app `Context` and `NetstatConfig` bound. ViewModels are obtained from the component via factories (`di/ViewModelFactories.kt`) — there is no Hilt.

### Capture pipeline (`:netstat-okhttp`)

`aam.netstat.okhttp.internal` holds the OkHttp integration (all `internal` to that module, no Dagger — constructed manually by `NetstatOkHttp` from `NetstatRuntime` singletons per call; they're stateless so that's cheap and avoids stale-component capture):
- `NetstatInterceptor` — network interceptor; captures successful exchanges including TLS/certificate info.
- `NetstatErrorInterceptor` — application interceptor; captures connection failures (DNS, timeout, etc.).
- `NetstatEventListener` — per-phase timing (DNS/connect/TLS/etc.), correlated with the interceptors via `CallTimingRegistry`; fills core's `PhaseTimingResult`.
- `NetstatWebSocketListener` / `NetstatWebSocket` — WebSocket frame capture (frames buffered in core's `WebSocketFrameBuffer`).

`NetstatOkHttp.configure(builder)` wires all of these; `NetstatOkHttp.interceptor()` gives just the network interceptor (no error capture, no timings). `Netstat.logTransaction()` in core is the client-agnostic manual entry point. Request tagging is ThreadLocal-based (`Netstat.tag` / `withTags`).

**OkHttp is `compileOnly`** in `:netstat-okhttp` — the consumer supplies it. Don't change the scope, and never convert okhttp `Headers` with `toMultimap()` (it lowercases header names; use the `names()`/`values()` loop).

### Storage

`TransactionRepository` is the single gateway between capture/UI and persistence. Two stores:
- Room (`internal/data/db/NetstatDatabase`) for transaction metadata, paged into the UI via Paging 3. Schema changes: bump `version` in `NetstatDatabase` — migrations are intentionally destructive (`fallbackToDestructiveMigration`), acceptable for a debug tool.
  - Everything the feed can show is **one table**, `entries` (`EntryEntity`), discriminated by `type` (`http` / `websocket` / `ws_frame` / `sse_event`) with sub-entries hanging off `parentId`. It used to be three tables stitched by a `UNION ALL` whose branches had to agree column-for-column across three query strings; they drifted and broke. The feed's projection lives once in `FEED_COLUMNS` / `FEED_FROM` — add columns there, never re-list them. Nothing is stored as JSON: `json_extract` is not dependable at minSdk 28, so case-specific fields are plain nullable columns.
  - **Nothing is finished at shutdown.** Every terminal write lives in memory — an interceptor's completion, a socket's close callback, a stream's last byte — and no callback reliably arrives before a process is killed, so a row left running stays running in the database: `in_progress` HTTP, an `open` socket, a stream with no `closedAt`, all rendering as live traffic on the next launch with clocks ticking. Startup is the only place this can be repaired, and it is repaired exactly once, in `TransactionRepository.reconcileInterrupted` (`NetstatDelegateImpl.onInit`). Do not add a shutdown hook, and do not add a second UI-side guard — one owner.
    - Which rows are stale is decided by `sessionId` (`NetstatSession`, random per process, never persisted), **not** by "everything live at startup": `Netstat.init` runs in every process of a multi-process app, and the other rule would have a second process terminate the rows the first is still writing. It also keeps a row that is genuinely stuck *in this session* looking stuck, which is a real defect and should stay visible.
    - The terminal status is `interrupted`, never `failed` — nothing went wrong on the wire, the capture just stops; it also warns that a body may be truncated. End times are the last thing actually seen (`MAX(timestamp)` of the sub-entries, else the row's own start), never `now`, which would claim a socket that lived for days. An HTTP row gets no end time at all: there never was one, and a guess reads as a duration the response never took.
    - `WsConnState.isLive` is the single liveness predicate on the WebSocket screens, for the same reason: the clocks used to key off `!= Closed && != Failed`, which silently treats any state added later as live (`WsConnStateTest`).
  - Free-text search is a substring scan over `transaction_search_content` — deliberately, not an FTS index. FTS3/4/5 all match whole terms and their prefixes; an inspector is searched for fragments (part of an id, part of a header value), which a term index cannot find, and the only fix (n-grams) costs CPU on the capture path. The scan is bounded instead: bodies go into the index **whole or not at all**, decided by `NetstatConfig.maxSearchableBodySize` (default 32 KB), because a match inside a 10 MB feed distinguishes nothing. `transaction_search_content.omittedBodies` records what was skipped so the no-results state can say so instead of implying it looked everywhere. Large bodies are searched per-transaction via `FileTextSearcher`. The search field is debounced in `TransactionListViewModel.settledFilter`, so the scan runs once per settled query rather than per keystroke.
- `internal/data/body/BodyStorage` — request/response bodies stored as raw bytes in files under `filesDir/netstat_bodies`, streamed via Okio with a size cap and an inline preview; full bodies are never held in memory. DB rows reference bodies by file ref.
  - A ref is a string in a column and a body is a file, and **no foreign key spans the two** — every delete has to name the files itself, *before* the rows naming them are gone (`TransactionRepository.deleteTransaction` / `deleteOlderThan`, via `getBodyRefs` / `getBodyRefsOlderThan`; both include sub-entries, since a frame that outgrew its preview has a file too). Rows go first and files second, so a half-done delete leaves collectable orphans rather than rows pointing at nothing.
  - Orphans happen anyway: every capture path writes the body *then* inserts the row, and swallows the failure if the insert throws, so a DB error or a process death in that window strands bytes. `BodyStorage.pruneOrphans` collects them once per process start (`NetstatDelegateImpl.onInit`). It skips files modified since the sweep began — a body younger than the sweep may just be waiting for its row, and that age rule is the only thing standing between the sweep and a capture in progress (`BodyStorageOrphanTest`).

### UI

Compose + Material 3, hosted in a dedicated Activity with its own `taskAffinity` (launched from notification, the overlay bubble, or `Netstat.show()`). Navigation in `internal/ui/navigation/NetstatNavHost.kt`; screens under `internal/ui/list` and `internal/ui/detail` (with sub-packages for renderers, json, tls, cookies). The overlay bubble (`NetstatOverlay`) is a plain composable inside the host app's tree — no `SYSTEM_ALERT_WINDOW`, no WindowManager. Large bodies render through `VirtualizedBodyViewer`.

**Edge-to-edge.** The window is the screen: content draws under the navigation bar and keeps
scrolling there, and what a screen adds is spacing *inside* the scroll. Three pieces, in
`ui/common/NetstatInsets.kt`, and new UI normally needs one of each — `NetstatContentInsets` on the
Scaffold (`…NoTopBar` for the list, which has no app bar to inset the status bar for it),
`systemBottomInset()` added to the innermost bottom padding of whatever scrolls, and
`aboveSystemBottom()` on chrome that floats instead of scrolling (FABs, the search cards, the
snackbar) — a union of the keyboard and the bar, never the sum. The system's contrast scrim stays
enforced: it is what keeps three-button navigation legible over a moving feed.

Sheets are the exception and use `sheetBottomSpacing()`, a raw Dp. A `ModalBottomSheet` **consumes**
its window insets for its content (`BottomSheetDefaults.modalWindowInsets`), so a
`windowInsetsPadding` inside one measures zero and the sheet's pinned footer lands under the bar —
verified on-device, the insets are reported (39px) but already spent. A sheet is a bounded surface
anyway: its footer is the thing being reached for, so it pads rather than draws under.

**One scroll, two owners (body screen).** The status strip and the headers card scroll away over the
body, but the body keeps its own scroll — it is a lazy list over a file too big for memory, and a
host-registered `BodyRenderer` brings a scroll container this screen has never seen, so neither can
become items of a shared list. They are joined by nested scroll instead (`CollapsingHeaderState` in
`BodyDetailScreen.kt`): an upward drag is spent on the header chunk first (`onPreScroll`) and only
the leftover reaches the body, while a drag over anything that does not scroll — an image body, a
204 — arrives through the `Modifier.scrollable` beside it.

The geometry is a custom `Layout` (`CollapsingHeaderLayout`), and it has to be: the header is
measured unbounded, the body at exactly one viewport, both placed at `-offset`, **in one pass**.
Expressed as a Column it takes two, because the chunk's height is what the column adds to the
screen — and the obvious way to close that loop, reporting the height back through
`onSizeChanged`, is wrong in a way that only shows up past one screenful: the size a layout node
reports is clamped to the constraints it was given, so a header taller than the slot reports its
own truncation, the body's weighted share comes out as zero, and the screen ends at the last header
row with nothing under it.

**Where state lives.** The Activity declares no `configChanges`, so a rotation recreates it and
anything left in a `remember` is gone. Three tiers, and new UI is expected to pick one deliberately:

- **Work over data** — file scans, parses, DB counts, body reads — goes in a ViewModel, keyed and
  idempotent, never in `produceState`/`remember` inside a composable. The screen re-enters the
  effect after a rotation and the ViewModel hands back what it already computed.
- **Answers the user gave** — search query and match cursor, selected view pill, wrap, JSON folds,
  which sheet is open, a half-built filter — also ViewModel. Losing them on a rotation loses the
  user's place. `rememberSaveable` is the exception for a leaf toggle or a dialog's text field.
- **Momentary chrome** — a dropdown's `expanded`, focus, a drag in progress — stays in `remember`.
  A menu that reopens itself after a rotation is a bug.

The body screens keep both of the first two in `BodyViewState` (`ui/detail/BodyViewState.kt`), one
holder shared by `BodyDetailViewModel` and `WebSocketFrameDetailViewModel`. It owns the whole-file
passes — `ByteMatches` (byte-offset search hits) and `WrapIndex` (the display-row index) — because
those cost seconds on a large body. The split is deliberate: **offsets are a property of the file
and live in the ViewModel; rows are a property of the viewport and are re-derived in the composable**
(`MatchState.project`, a binary search per hit). `JsonDocumentState` does the same for the parsed
tree and its folds; `TransactionSections` for everything the detail screens decode out of one row
(headers, query string, cookies, GraphQL errors, X.509 chain), keyed on the raw columns so a live
SSE row does not re-decode its certificate chain on every event.

Per-row lookups the feed fires from `produceState` (`countFor`, `matchFor`) are memoised in
`TransactionListViewModel` and cleared whenever `transactionCount` changes — so a cached answer is
never staler than the feed, which is the only reason caching them is allowed. Prefer not needing
one: the closing frame's "14 frames · 2m 41s" chip used to be a third such lookup and is now two
columns of `FEED_COLUMNS`, measured only on the row that shows it.

The two launch extras (`EXTRA_CONFIRM_CLEAR_ALL`, `Netstat.EXTRA_PRESET`) are removed from the
intent once read: the intent outlives the Activity, so a rotation would otherwise replay them.

### Filter presets

Presets are stored in `SharedPreferences` as Moshi JSON (`FilterPresets` / `FilterStateJson`, behind
the `PresetStore` interface) and shared as a readable one-liner (`PresetString.kt`, designs
3n/3o/3p):

```
netstat:1;name=Checkout+debugging;method=POST;status=4xx,5xx;tag=checkout,write;dur>500ms;host=api.example.com
```

Multi-value keys (`status`, `tag`, `-tag`) enumerate inside **one** clause, comma-separated. The
reader also accepts a repeated key — that is what strings written by older builds look like — but
nothing writes that form any more.

Both directions live in that one file and are pinned by `PresetStringTest`. Rules that are easy to
break: an unreadable **value** is an error that blocks the import, an unknown **key** is only a
warning and is dropped (that is what a preset from a newer build looks like); `statusBuckets` and
`statusCodeRange` are ANDed by the query, so a string naming both is refused rather than imported as
a filter that matches nothing, and a range is never abbreviated to its `Nxx` form because that would
read back as the other field.

`NetstatConfig.preset(name, filter)` lets the host app ship presets in code. They take the same
string (header optional — `parseConfiguredPreset` adds it), are parsed once in
`PresetsController.configured`, and are never persisted: they are read-only, listed under their own
"From this app" heading with a `built-in` badge and no trash, and a broken one is logged and skipped
rather than thrown from a constructor — an inspector must not crash its host over a config typo.

**A name identifies one preset**, case-insensitively (`reserves` / `notNamedIn` in `FilterState.kt`).
Saving under a taken name is refused by the naming dialog, with `PresetsController.save` as the
backstop — never overwritten, since a preset is reached for by name and swapping the filters behind
one is invisible until the list shows the wrong rows. The one clash the user cannot prevent is a new
build shipping a built-in named like something they already saved: **theirs wins**, the built-in is
dropped with a log line, and it comes back if they delete theirs (hence `builtIn` is recomputed from
the saved list, not fixed at construction).

The store, the naming policy and the built-ins live in `PresetsController` rather than in
`TransactionListViewModel`, which only exposes its flows — those rules are the subtlest thing in the
package and `PresetsControllerTest` runs them on the JVM against a `PresetStore` that is a map.

Two entry points, deliberately different: the **Import sheet** (3o/3p, opened from the Saved sheet)
parses and shows a pasted string before applying anything, since the user is looking at text they
did not write; `Netstat.show(context, preset)` / `Netstat.EXTRA_PRESET` applies the filter straight
to the list — the caller wrote that string — and saves nothing, opens nothing, with Undo on the
snackbar. Neither path applies a string it only half understood.

### Text search engine

`internal/util/textsearch/` is a self-contained, JVM-testable search engine over body files (byte-offset based, mmap for files ≥ 8 MB, custom case folding incl. Cyrillic). It has its own `README.md` in that directory — read it before touching this code; it documents invariants (single byte-offset space, no size-dependent match semantics) that are easy to break.
