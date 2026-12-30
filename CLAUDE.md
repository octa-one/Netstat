# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project

Netstat is an on-device network inspection library for Android (a Chucker alternative): OkHttp interceptors capture HTTP/WebSocket traffic into Room + body files, and a bundled Jetpack Compose UI browses, searches, and exports it. Three Gradle modules:

- `:netstat` — client-agnostic core (storage, UI, generic capture API). Contains zero `okhttp3` references — keep it that way; okhttp is not even on its compile classpath.
- `:netstat-okhttp` — OkHttp adapter (interceptors, event listener, WebSocket wrappers). Public entry: `aam.netstat.okhttp.NetstatOkHttp` (`configure`, `interceptor`, `newWebSocket`, `webSocketFactory`, ...). Future adapters (Ktor, Cronet) follow this pattern as sibling modules.
- `:app` — demo app that exercises the library.

## Commands

```bash
./gradlew :netstat:assembleDebug          # build the core library
./gradlew :netstat-okhttp:assembleDebug   # build the OkHttp adapter
./gradlew :app:assembleDebug              # build the demo app
./gradlew :netstat:testDebugUnitTest      # run unit tests (JVM-only; currently the text-search engine)
./gradlew :netstat:testDebugUnitTest --tests "aam.netstat.internal.util.textsearch.FileTextSearcherTest"   # single test class
./gradlew :netstat:lint                   # Android lint
./gradlew :netstat-okhttp:connectedDebugAndroidTest   # capture accuracy tests (emulator)
./gradlew :netstat:connectedDebugAndroidTest   # storage tests (the repository's SQL on a real SQLite), the public connection API, UI smoke tests (emulator)
```

Toolchain: AGP 9.x + Kotlin 2.4 + KSP (Room, Moshi codegen, Dagger). Build files use the AGP 9 `compileSdk { version = release(37) }` DSL — keep that block form rather than the legacy `compileSdk = 37` int. Dependencies go through the version catalog (`gradle/libs.versions.toml`). The wrapper pins `distributionSha256Sum`; regenerate it with the checksum when bumping Gradle.

Instrumented tests that go through the public API share **one** `Netstat.init` per process, `TestNetstat.ensureInitialized()` (androidTest): every init builds a new component — a second Room instance on the same file, the startup repair run again — and the old one keeps running. Empty the capture with `TestNetstat.clear()`, never `Netstat.clearAll()`, which launches the wipe unordered against the next capture. The UI smoke tests (`TimelineUiTest`) launch the real `NetstatActivity` with `ActivityScenario` *after* seeding, each row confirmed in the database before the next (an HTTP row is timestamped when its write runs on the IO thread, a message when it is called, so an unconfirmed request can land after a message sent later), wait with `waitUntil` (Room and Paging run on threads Compose does not track), and find rows by payloads that appear nowhere else — labels and badges repeat in chips, menus and snackbars. Filter pills are `selectable`, which is how a test tells the "MQTT" chip from the "MQTT" badge (`hasText("MQTT") and isSelectable()`); there are no test tags. No `ui-test-manifest` in the library: it would ship a test activity in the debug variant of every app that depends on it.

## Architecture

### Public API vs internal

Package `aam.netstat.api` is the core public surface (`Netstat`, `NetstatConfig`, `NetstatRequest/Response`, `BodyRenderer`, `NetstatOverlay`, ...). Everything under `aam.netstat.internal` is Kotlin-`internal`, with one deliberate exception: a narrow set of classes is `public` + `@RestrictTo(LIBRARY_GROUP)` so `:netstat-okhttp` can reach them across the module boundary (`NetstatRuntime` — the bridge object exposing isInitialized, repository/bodyStorage/config/ioScope/notificationManager and isPaused/currentTags — plus `TransactionRepository`, `BodyStorage` (with its `Appender`), `NetstatNotificationManager`, `ConnectionRecorder`, `ConnectionPhase`, `PhaseTimingResult`, `PinningCapture` / `PinnedKeyCapture`, `CertificateSerializer`, `MockRule` (found through `NetstatRuntime.findMock`), and the top-level `runSuspendCatching`). When adding to this surface, keep members that adapters don't need marked `internal`.

`NetstatConfig` has **one way to set each option**: a property, assigned in the `Netstat.init { }` block. Built-in presets are the exception, added with `preset(name, filter)` (each is parsed and checked on its own; the list behind it is internal). Public types that may grow (`RenderParams`, `TagRule`) are plain classes, not `data class`es — `copy`/`componentN` would break with every added field. That alone does not make a new constructor parameter safe: a constructor with defaults compiles to a fixed signature (plus a synthetic `$default` one), so a type users construct (`TagRule`) keeps its old signature as a secondary constructor, `@Deprecated(level = HIDDEN)`, when it grows. `NetstatRequest`/`NetstatResponse` are built with `fromBody`; their constructor and `bodyRef` (a file in Netstat's storage) are `@RestrictTo` for adapters. Every capture path reports a written row through `NetstatNotificationManager.onCaptured`, which owns the status notification and the error-only one; don't post counts from an adapter.

Both library modules build in **Kotlin explicit API mode** (`kotlin { explicitApi() }`): every public declaration spells out `public` and its return type, so nothing becomes API by default. The library is unpublished but held to public-library standards — a change to `aam.netstat.api` or `NetstatOkHttp` is an API change and should be deliberate. There is **no ABI dump** yet: KGP's `abiValidation` is not wired under AGP built-in Kotlin (2.4.21 / 9.4.1) and produces an empty dump that passes on any change. Don't re-enable it without confirming `api/*.api` is non-empty and that adding a public function fails `checkKotlinAbi`.

The api package is bridged to internals by a delegate: `Netstat.init()` calls `NetstatDelegateImpl.install()`, which registers itself with `NetstatInitializer`; api-package code talks only to `NetstatInitializer`, never to internal classes directly. Keep new functionality internal unless it is explicitly part of the API.

### Dependency injection

Dagger 2 with a single `@Singleton` component, `internal/di/NetstatComponent`, created once in `NetstatDelegateImpl.onInit()` with the app `Context` and `NetstatConfig` bound. ViewModels are obtained from the component via factories (`di/ViewModelFactories.kt`) — there is no Hilt.

### Capture pipeline (`:netstat-okhttp`)

`aam.netstat.okhttp.internal` holds the OkHttp integration (all `internal` to that module, no Dagger — constructed manually by `NetstatOkHttp` from `NetstatRuntime` singletons per call; they're stateless so that's cheap and avoids stale-component capture):
- `NetstatInterceptor` — network interceptor; captures successful exchanges including TLS/certificate info.
- `NetstatErrorInterceptor` — application interceptor; captures connection failures (DNS, timeout, etc.).
- `NetstatEventListener` — per-phase timing (DNS/connect/TLS/etc.), correlated with the interceptors via `CallTimingRegistry`; fills core's `PhaseTimingResult`.
- `NetstatWebSocketListener` / `NetstatWebSocket` — WebSocket capture. They only translate OkHttp's callbacks into calls on core's `ConnectionRecorder` (plus the handshake's TLS/pinning details, written through `ConnectionRecorder.write`); ordering, batching and storage are the recorder's. `NetstatOkHttp.newWebSocket` and `webSocketFactory(client)` (an `okhttp3.WebSocket.Factory`, for clients such as a STOMP library that open their own sockets) build the listener with `recordsSends = true`: every callback is handed the recording `NetstatWebSocket` (`adopt`, one per socket), so a frame the app sends from inside `onOpen`/`onMessage` is recorded too — without it the callbacks would see OkHttp's raw socket and those sends would bypass capture (`CaptureAccuracyTest.aFactorySocketIsRecordedWithWhatItSendsFromInsideItsCallbacks`).

**Connections are recorded by `ConnectionRecorder`** (core, `TransactionRepository.openConnection`), one per connection, and any future connection adapter or the public connection API goes through it too. Rules it exists to keep:
- **One queue, one writer, call order.** Each call is timestamped and queued in one critical section (`ts = max(now, last)`), and a single drain writes the queue in order, so rows get rising ids in call order. Queries that list messages sort by `timestamp, id` — keep the `id` tie-break; without it frames within one millisecond come back in any order. The listener it replaced launched a coroutine per frame and stored a 200-frame burst shuffled (`CaptureAccuracyTest.everyFrameBeforeTheCloseIsStoredInOrder`).
- **Never blocks, never throws.** Payloads are copied at the call (clients reuse buffers), cut at `maxBodySize` bytes (text by UTF-8 bytes, never mid-character); a failed write is dropped. No timer: a recorder with nothing queued has no coroutine; the drain waits `batchWindowMs` before taking messages so a chatty socket is written a few times a second.
- **Bounded memory.** Queued *and in-flight* messages count against a byte and a message budget; past it messages are dropped and counted in `entries.droppedMessages`. Lifecycle calls (`write`, `closed`, `failed`) and close frames are never dropped, and with nothing held one message is always admitted, however large.
- **One writer at a time.** `draining` is handed back only by `drain()`, in the same locked section that finds the queue empty; never clear it anywhere else on the normal path — a second clear lets a call in between start a second writer (out-of-order commits, two row inserts). `ConnectionRecorderTest.aCallAtTheHandOffNeverStartsASecondWriter` pins it deterministically (through the `afterDrainForTest` seam and `maxWriters`); a timing-based stress test alone did not catch the broken version. The first terminal call ends the recorder; a failed insert whose row is gone (Clear all, delete) stops it.
- **Payload storage.** Text that fits the preview is the preview; anything larger gets a body file (capped); a small binary payload is kept in `entries.payload` (a BLOB) — its preview is only a `[binary, 12 B]` placeholder. Labels are decided in the writer, once per message, and only when the caller gave no label: first the host's `NetstatConfig.messageLabelers` (public `MessageLabeler` → one `ConnectionLabeler` per connection, from `forConnection(LabeledConnection)` — its URL, protocol and stored request headers), then the built-in `GraphQlWsLabeler` (`websocket` connections only; its first match also sets the row's `kind` to `graphql-ws`). The first `MessageLabel` with a label or a name wins (null, or one with neither, passes to the next); a caller's `name` still beats a labeler's. A labeler gives **label and name only** — never a kind, never display hints — sees a copy of the payload (`LabeledMessage.bytes` is copied lazily, so a labeler cannot reach the queued bytes), runs on the recorder's writer (one thread at a time per connection, so per-connection state needs no locking), and one that throws is dropped for that connection *before* it is logged, by class name — never by `toString()`, which is host code too — and loses no message (`ConnectionRecorderTest`). `MessageLabel` has two explicit constructors rather than a defaulted parameter, for the `$default` reason under Public API. graphql-ws envelopes are parsed by `GraphQlParser.parseWsEnvelope`: a tree up to `WS_TREE_LIMIT` (64 KB), past it a streaming scan for the top-level `type`/`id` only, so a result frame past the preview keeps its label and name.
- A connection URL is the caller's string: `ConnectionAddress.parse` never throws, and a URL without `scheme://host` is stored whole as the host, so it still gets its own mute key.

`ConnectionRecorderTest` (`:netstat:connectedDebugAndroidTest`) pins these; the WebSocket cases in `CaptureAccuracyTest` pin the OkHttp side.

`NetstatOkHttp.configure(builder)` wires all of these; `NetstatOkHttp.interceptor()` gives just the network interceptor (no error capture, no timings). `Netstat.logTransaction()` in core is the client-agnostic manual entry point for an exchange. Request tagging is ThreadLocal-based (`Netstat.tag` / `withTags`).

**`Netstat.openConnection(url, protocol, requestHeaders)`** is the one for a connection Netstat has no adapter for (MQTT, a socket.io client, a gRPC stream). It returns a `NetstatConnection` (`opened` / `sent` / `received` / `closed` / `failed`, each message with an optional `label`, its kind, and `name`, its subject), which is a thin handle over an internal `ConnectionSink`; `RecorderSink` maps that onto a `ConnectionRecorder`, so the public API gets every recorder rule above for free. The contract a host relies on: it never throws (every call is guarded), never blocks, and before `init` or while paused it hands back a connection that records nothing (`isRecording` says which). Request and response headers go through `redactHeaders` there, in `NetstatDelegateImpl.openConnection` / `RecorderSink.opened`. The protocol is stored trimmed and lower-cased (`"MQTT"` → `mqtt`) as the row's `protocol`; `websocket` is the one id the screens treat specially. Growing it follows the `TagRule` rule above: `@JvmOverloads` keeps the Java overloads, but a Kotlin caller that leaves out an argument compiles to the synthetic `sent$default(…)`, whose signature holds every parameter — so a new parameter, defaulted or not, breaks compiled callers. Add an overload and keep the old signature as `@Deprecated(level = HIDDEN)`. `ConnectionApiTest` (`:netstat:connectedDebugAndroidTest`) pins the behaviour, not the signatures. The demo's "MQTT session" buttons drive it, one of them from a `:svc` process; "graphql-ws subscriptions" reports a `websocket` connection through it, unlabelled, so the built-in labeler names it.

**Request bodies are captured only when that is free of consequences** (`RequestCapture`, shared by both interceptors). A request body is host code that *produces* bytes, so capturing it runs that code once more, ahead of the send. It is run only when it is not one-shot or duplex, declares its length, and is no larger than `max(maxBodySize, 8 MB)`; otherwise `http_requests.bodyOmitted` says why (`BodyOmitted`) and the body screen and exports repeat it. Unknown length counts as a stream on purpose: that is how an `InputStream` is usually wrapped, and the wrapper rarely overrides `isOneShot`. Everything there is guarded — host code, a full disk — because it runs inside the app's call; so are tag-rule predicates (one that throws does not match).

**Tags are read in `callStart`** (`NetstatEventListener.callerTags`), which OkHttp runs inside the app's `execute()` or `enqueue()`, on its thread. An interceptor of an enqueued call runs on a dispatcher thread, where the thread-local is empty. The listener also registers itself there, not on creation. It leaves `CallTimingRegistry` when its call ends, and the registry's keys are weak, because a body the app never closes never ends its call. No interceptor removes it: an app interceptor added before `configure` may proceed twice (a token refreshed on a 401), and the second pass, a row of its own, needs the tags too. Each pass takes only the phases that began after it did (`snapshot(since)`). An event listener factory set after `configure` loses both.

**Response bodies are teed, never read by the interceptor** (`ResponseBodyTee`). The bytes are copied into a capped `BodyStorage.Appender` as the *app* reads them, and the row completes exactly once, at end of stream, on close, or on a failed read. Reading the body up front, the way it used to be done, held all of it in memory, ignored `maxBodySize` and timed the call at its headers. Consequences that are easy to break:
- **A `text/event-stream` response is an ordinary body**, on purpose: one row, `Pending` until it ends, then everything the app read, in Raw. Until 2026-12-24 it was a subsystem of its own (a recorder that cut it into event rows, a list filter, a details screen, a joined "Full text" view), which was more than anyone needed. Don't bring it back; an app that wants its events one by one in the timeline reports them through `Netstat.openConnection`. A stream the process dies on keeps no body.
- `onEnd` runs inside the app's `read()`/`close()`. It notes the time and schedules the write with `launchCaptureWrite`, whose fair mutex runs writes whole and in the order they were scheduled. A single-threaded dispatcher alone would not: a write suspends inside its Room transaction, and the next one would start there. The order matters because every hop of a redirect completes the same row, and the last hop has to win. The end time is ignored if it comes before this hop started, since the call's event listener spans all hops.
- Only what the app reads is kept, so a body the app closes early, or never reads, is partial or empty. `http_responses.bodyClosedAt` records where the app let go, in decoded bytes, and the body screen says so rather than presenting an empty 200. The number is approximate: the tee sits under OkHttp's buffer, which reads ahead up to 8 KB, so a small body can count as complete after the app read a few bytes of it. Reading exactly Content-Length bytes counts as the whole body even though EOF was never seen. Draining on close, as Chucker's opt-in `alwaysReadResponseBody` does, was considered and left out: it blocks or extends the app's own `close()`.
- Known limit: a redirected call is one row that mixes hops. URL and method are the original request's, because the captured-request tag rides along. Headers, status and body are the final hop's. So after a cross-host redirect the Host header does not match the URL, and a 303 still shows POST. A body the app never reads *or* closes stays in progress, and is marked `interrupted` at the next launch.
- A response that cannot have a body (HEAD, 1xx, 204, 304, length 0) completes at header time. Apps often never close such a body, and waiting for it would leave the row in progress.
- `size` is always the bytes **stored**. A body cut by the cap is `truncated`, with `fullSize` when that is known. For gzip the Content-Length is the compressed one, so the tee keeps the body's last four bytes, past the cap too: the gzip trailer holds the inflated size (`CapturedBody.inflatedSize`). It stays unknown ("500 KB+") when the app did not read to the end. Show sizes through `bodySizeLabel()` and notices through `cutBodyNote`; never present a cut body as whole. A cut body is not indexed for search either.
- Pausing stops new calls only: one whose row is already open (it carries a `NetstatTransactionId`) is still completed.
- The network layer sees gzip before OkHttp inflates it, so the wire bytes are stored and inflated file to file at completion (`BodyStorage.inflateGzip`), capped again.
- The duration runs from the application layer's start (carried in `NetstatTransactionId`) to the listener's `responseBodyEnd`.
- Stored request headers are the network layer's, so they include Host, User-Agent and the other headers OkHttp adds.
- Completion writes run in one `withTransaction`, so a reader never sees a finished row without its response.
- WebSocket upgrades are skipped by `NetstatInterceptor`. The socket's own row records the handshake, redacted like any other headers.

`CaptureAccuracyTest` (instrumented, MockWebServer) pins all of this: `./gradlew :netstat-okhttp:connectedDebugAndroidTest` on an emulator.

**OkHttp is `compileOnly`** in `:netstat-okhttp` — the consumer supplies it. Don't change the scope, and never convert okhttp `Headers` with `toMultimap()` (it lowercases header names; use the `names()`/`values()` loop).

### Mocks

Rules made on the device answer a call, fail it or delay it (`internal/mock`, `NetstatMockInterceptor`, screens in `internal/ui/mock`). Off unless the host sets `NetstatConfig.mockingEnabled`; when off, saved rules are not even loaded.
- **An application interceptor, right after `NetstatErrorInterceptor`**, which already records answers that never touched the network and exceptions. A network interceptor must call `proceed`, so it cannot do this. Consequences: a mocked 3xx is not followed, a mocked 401 does not reach the authenticator, a mocked `Set-Cookie` is not saved (on purpose, see `docs/decisions.md`), and a client with only `NetstatOkHttp.interceptor()` has no mocks (it needs `errorInterceptor()` and `mockInterceptor()`). WebSocket upgrades are let through. An interceptor the app adds after `configure()` never sees a mocked call; one added before does, and gets the body as it came over the network, which is what the capture holds.
- Rules apply while capture is paused: pausing the record must not change what the app is sent.
- The first enabled rule that fits wins; a new one goes first. `*` is matched by hand, not by a regex, which could backtrack inside the app's call. The query is not compared. The request body is read only when a rule names a GraphQL operation, and only if it is replayable, of known length and small.
- A mocked call is marked in its row (`entries.mocked`, `TransactionRepository.markMocked`): its card starts with `MOCKED`, ahead of the type, in the type of the chips but without a box (a mask icon had to be learned, a quiet word after the host was overlooked, after the status it pushed the codes out of their corner; a mocked GraphQL row gives up its size for it), the details screen a "Mocked" banner, and every export but cURL and Postman, which repeat the request, says so. It used to be a tag; don't make it one again, a tag is the app's or the user's word. The list shows `MocksBanner` while any rule is in force; keep it, a forgotten mock is a bug hunted elsewhere.
- Rules and their bodies live in `filesDir/netstat_mocks.json`, apart from the capture, so Clear all, the storage cap and the orphan sweep cannot reach them. They are read once per process: a change reaches other processes at their next start.
- A mock made from a captured call says what it could not carry over (`MockEditorViewModel.fromCall`): cut bodies, redacted values, binary bodies, a failure no `MockFailure` repeats (`MockFailure.like`). A body past `MAX_EDITABLE_CHARS` is sent as it is but not put in a text field.

- A rule's card reads as the card of the call it catches on the main list (chips, a Roboto title, the host quiet; styles shared in `ui/common/EntryCard.kt`), then as what the call gets: "GET → 503". Its words are `MockRule.look()`. As one mono line with the method, host and path it read as code, and nothing in it stood out.

`MocksTest` (JVM) pins matching, the form and those words, `CaptureAccuracyTest` the interceptor, `TimelineUiTest.aCapturedCallBecomesAMock` the way through the UI.

### Storage

`TransactionRepository` is the single gateway between capture/UI and persistence. Two stores:
- Room (`internal/data/db/NetstatDatabase`) for transaction metadata, paged into the UI via Paging 3. Schema changes: bump `version` in `NetstatDatabase` — migrations are intentionally destructive (`fallbackToDestructiveMigration`), acceptable for a debug tool.
  - Everything the feed can show is **one table**, `entries` (`EntryEntity`), discriminated by `type` (`http` / `connection` / `message`) with messages hanging off `parentId`. A connection's wire protocol is its own column, `protocol` (`websocket` today), separate from `kind`, the application protocol (`graphql`, `graphql-ws`): the plain→graphql-ws upgrade (`setKindIfUnset`) relies on `kind` starting out null. Every protocol's messages are `message` rows, told apart by the connection they hang off (the feed projects its `protocol`); what they share is said in shared columns — `label` (a graphql-ws type, an MQTT `PUBLISH`), `name` (the operation, the topic), `isText` / `previewComplete` — and only protocol-only facts (the close code) keep their own. It used to be three tables stitched by a `UNION ALL` whose branches had to agree column-for-column across three query strings; they drifted and broke. The feed's projection lives once in `FEED_COLUMNS` / `FEED_FROM` — add columns there, never re-list them. Room checks column names in `@Query` but never string values, and nothing in a `@RawQuery`: write row types as `EntryType` constants, and run `StorageCharacterizationTest` (`:netstat:connectedDebugAndroidTest`) after touching any of it — a wrong type compiles and returns nothing. Nothing is stored as JSON: `json_extract` is not dependable at minSdk 28, so case-specific fields are plain nullable columns.
  - **Storage is capped** by `NetstatConfig.maxStorageSize` (100 MB). `StorageLimit` measures at start and at most every 30 s after a write (`TransactionRepository.onStored`), on its own coroutine, never inside the capture writes; `trimStorage` deletes the oldest finished rows down to four fifths. It measures pages in use plus body files, not the database file, which never shrinks. Live rows are not candidates, so it can end over the limit and must stop when nothing is left. A row can therefore vanish between two hops of a redirect: `completeHttpTransaction` checks it exists and drops the body file if not.
  - **Redaction of values** (`redactQueryParams`, `redactBodyFields`, `Redactor`) happens in the repository and the recorder, so every way in passes through it, `Netstat.logTransaction` included (header redaction is still the adapters' and `openConnection`'s). It edits text and never parses: a cut or malformed body loses its secrets too. A stored body is rewritten through a temp file and a rename, before its preview and search index are made. A JSON string ends at a raw line break, so a stray quote in one line cannot hide the fields of the next. If a rewrite fails the body is deleted.
  - Request URLs are split by `ConnectionAddress.ofRequest`, never `java.net.URI`, which refuses characters OkHttp lets through (`|`, `{`). The entry and its request are inserted in one transaction.
  - Whatever is typed goes into a `LIKE` through `containing()` with `$CONTAINS`, which escapes `%` and `_` and cuts the text at 10,000 characters: SQLite throws on a pattern over 50,000 bytes, and a pasted body crashed the app.
  - **Nothing is finished at shutdown.** Every terminal write lives in memory — an interceptor's completion, a socket's close callback — and no callback reliably arrives before a process is killed, so a row left running stays running in the database: `in_progress` HTTP, an `open` socket, both rendering as live traffic on the next launch with clocks ticking. Startup is the only place this can be repaired, and it is repaired exactly once, in `TransactionRepository.reconcileInterrupted` (`NetstatDelegateImpl.onInit`). Do not add a shutdown hook, and do not add a second UI-side guard — one owner.
    - Which rows are stale is decided by `sessionId` *and* `process` (`NetstatSession`: a random id per run, never persisted, and the process name), **not** by "everything live at startup": `Netstat.init` runs in every process of a multi-process app, and a second process starting must not terminate the rows the first is still writing. A row of another session is stale when its process is this one (Android runs one instance per process name, so it was a previous instance) or is not among `NetstatSession.runningProcesses`; a row of another process that is running is in flight and left alone. A different session alone is not enough — that was the old rule, and it did exactly what this paragraph forbids. It also keeps a row that is genuinely stuck *in this session* looking stuck, which is a real defect and should stay visible. Reconcile, retention and the orphan sweep are safe across processes, and so is live display: the database is built with `enableMultiInstanceInvalidation()`, so a list open in one process refreshes when another process writes — a connection is as likely to live in a `:service` process as in the one showing the inspector. Don't remove it to save the cross-process invalidation traffic.
    - The terminal status is `interrupted`, never `failed` — nothing went wrong on the wire, the capture just stops; it also warns that a body may be truncated. End times are the last thing actually seen (`MAX(timestamp)` of the sub-entries, else the row's own start), never `now`, which would claim a socket that lived for days. An HTTP row gets no end time at all: there never was one, and a guess reads as a duration the response never took.
    - `WsConnState.isLive` is the single liveness predicate on the WebSocket screens, for the same reason: the clocks used to key off `!= Closed && != Failed`, which silently treats any state added later as live (`WsConnStateTest`).
  - Free-text search is a substring scan over `transaction_search_content` — deliberately, not an FTS index. FTS3/4/5 all match whole terms and their prefixes; an inspector is searched for fragments (part of an id, part of a header value), which a term index cannot find, and the only fix (n-grams) costs CPU on the capture path. The scan is bounded instead: bodies go into the index **whole or not at all**, decided by `NetstatConfig.maxSearchableBodySize` (default 32 KB), because a match inside a 10 MB feed distinguishes nothing. `transaction_search_content.omittedBodies` records what was skipped so the no-results state can say so instead of implying it looked everywhere. Large bodies are searched per-transaction via `FileTextSearcher`. The search field is debounced in `TransactionListViewModel.settledFilter`, so the scan runs once per settled query rather than per keystroke.
    - Messages are searched too, by their own payload and never by their connection's URL (which would return every message of a socket). Same whole-or-nothing rule, as `SEARCHABLE_SUB_ENTRY` = `isText AND previewComplete`, two flags the capture path sets because only it knows the protocol: a binary frame's preview is a `[binary, 12 B]` placeholder that would match "binary" everywhere, and a text frame that outgrew the preview has a file. Oversized text messages count toward the omitted total. A `label` is not searched: it is a kind, and "next" would match every result frame of a graphql-ws socket. A message's `name` (a graphql-ws operation, an MQTT topic) is searched on every message, binary and oversized included — it is the protocol's own short word for the message, so the whole-or-nothing rule does not apply to it.
    - Search replaces the filter, except for a connection scope (search inside that socket) and the mutes.
  - The timeline is the default: messages interleave with requests, all in one layout. `rowLook` (`ui/list/RowLook.kt`, pure, pinned by `RowLookTest`) decides the words, in this order. Its type with a fact or two (`facts`) and its status, coloured, always in the two top corners (a call without an answer says `Pending` and how long it has waited); its title over the full width; right under it what happened, when there is something: an alert (red for a failure or a 4xx/5xx, amber for GraphQL errors), a payload; last and quiet, its place (host or address), then its tags as `OutlineChip`s, which wrap and are never cut to a count (a `#` before each was as loud as the word). `persisted` is not a tag and follows the host. The time ends the last quiet line, or the title when there is none; the list shows no milliseconds (it is still sorted by them, and the message screen and exports show them). The two chips stand out by their own padding, so that their text, not their box, lines up with the text below and the time (`MARK_PADDING`), and the card's vertical padding is what is left beside a chip, so the gap around it is even. What happened comes before the address because on a busy connection it is all that differs from row to row; the earlier order, address first and the payload under a hairline, buried it. A 4xx/5xx says what its code means and why: the message in its body (`jsonErrorMessage`), else the body's digest, never markup or binary; the feed carries `errorBody` for those rows only. A heartbeat without data has no place line, the shortest card. **Do not put everything on one line**: with type, host, duration and time together, a 320 dp phone cut the host. A title or an address wraps rather than giving way to a short text beside it (a path's end is what tells two requests apart). One left edge (a tag's box starts on it), and two filled chips only, of one size: the type and the status in their corners. Coloured tag chips beside them, mono lines among proportional ones, and a title starting after its badge made a card of four rows in four styles. A message's data is never its title: one without a name is titled by its connection (the last part of the address, else the host, which is then not repeated as the place); within one connection (scoped) that name would repeat on every row, so `title` is null and the type line comes first. A search never looks in a connection's name, so such a title is not highlighted and does not count as showing the hit (`titleIsSearched`). A JSON payload is said by its values (`jsonDigest`: wrappers opened, a title or message first, long ids, links and nested values last, `$` keys left out, cut previews tolerated; field names quiet, values not, which is why there is no punctuation between them), never as raw JSON, whose opening is the same on every row; the message screen shows it as it came. Quiet titles are for what carries no data: closes and heartbeats. A named GraphQL operation shows neither its method nor its path, so `searchMatch` explains a hit there. Colour is only for the type, the status and an alert. A denser two-line version was tried and dropped as hard to read (2026-12-22): keep the air, and leave further facts to the detail screens (the size of a response or a message is one of the `facts`, said by `bodySizeLabel` so that a cut body is never shown as whole). Rows have no tappable parts; a long press narrows the list to a connection, and on a request copies its URL or cURL command or keeps only its host. The header's counts are said shorter when they do not fit (`StatCounts`: whole words, short words, without the messages); the overflow button always keeps its place. A changed filter or search starts at the top of the list (`TransactionListViewModel.listChanged`), a rotation or a return does not. At its top the list follows new rows; scrolled away it holds still, and from a screen down until the first row is back (a latch: card heights differ, so a bare threshold blinked) `ToTopPill` offers the way back with how many arrived (`arrivedAbove`: a count of the rows the filter shows with an id past the newest at the time of leaving, not a difference of list sizes, which trimming and mutes would falsify). It is hidden while searching. The pager's `jumpThreshold` is what makes the way back one load instead of every page in between. A chatty connection is handled by **muting**, not grouping — `FilterState.mutedConnections` (keyed by `connectionKey` = host + path, so a preset can carry it) `mutedMessages` (by `messageLabel` = `COALESCE(label, subtype)`, a *kind* of message) and `mutedNames` (by `name`, one *subject* — a subscription, a topic — whatever kind its messages are), shown as `-conn:` / `-msg:` / `-name:` chips and written as `-conn=` / `-msg=` / `-name=` preset keys (not `-type`: `type` is the content type). A mute hides sub-entries only, never the connection's own row. It lives in `feedConditions` (the feed's joins, where a sub-entry's request row is its connection's), not in `httpConditions`, whose parent-only callers join the request on `e.id` and would never match. Generic labels (`text`, `binary`, `close`, `event`, `message`) are never offered for muting (`isMutableLabel`).
- `internal/data/body/BodyStorage` — request/response bodies stored as raw bytes in files under `filesDir/netstat_bodies`, streamed via Okio with a size cap and an inline preview; full bodies are never held in memory. DB rows reference bodies by file ref.
  - A ref is a string in a column and a body is a file, and **no foreign key spans the two** — every delete has to name the files itself, *before* the rows naming them are gone (`TransactionRepository.deleteTransaction` / `deleteOlderThan`, via `getBodyRefs` / `getBodyRefsOlderThan`; both include sub-entries, since a frame that outgrew its preview has a file too). Rows go first and files second, so a half-done delete leaves collectable orphans rather than rows pointing at nothing.
  - Orphans happen anyway: every capture path writes the body *then* inserts the row, and swallows the failure if the insert throws, so a DB error or a process death in that window strands bytes. `BodyStorage.pruneOrphans` collects them once per process start (`NetstatDelegateImpl.onInit`). It skips files modified less than `ORPHAN_GRACE_MS` (10 min) before the sweep began — a young body may just be waiting for its row, and that age rule is the only thing standing between the sweep and a capture in progress (`BodyStorageOrphanTest`). The margin, rather than "since this process started", is for the other processes of a multi-process app, which were capturing before this one existed.
- **Exports are written an item at a time** (`Exporter.open(sink)` → `add` → `finish`) into `cache/netstat_exports`, which holds one export; `Exporter.export()` returning a string is for small things and tests. Whether a body is text is decided by its bytes (`decodeText`: the declared charset or strict UTF-8), never by its content type; HAR says `encoding: base64`, JSON uses `bodyBase64`. A cURL command has to run again: headers curl computes are left out, and what cannot be reproduced is a comment above the command. The clipboard is limited to `MAX_CLIPBOARD_CHARS` in `rememberCopyAction`, since a larger clip crashes the process.
- **Exports carry messages.** `TransactionDetail.messages` (a connection's messages) is filled only by `TransactionRepository.getTransactionDetails`, the export path. JSON writes them all; HAR writes a socket as Chrome does (`_resourceType: "websocket"`, `_webSocketMessages`, data frames only) and leaves out any other connection, which HAR has no form for; plain text lists them for every connection. What a message's payload *is* — whole text, cut-off text, binary bytes, or nothing kept — is decided once in `export/ExportMessages.kt`: a binary message's bytes are its file or, when small, `entries.payload` — its preview is only a `[binary, 12 B]` placeholder, and no export may present that as its data (rows from before the payload column have no bytes at all). A file can be shorter than the message (cut at `maxBodySize`), which also counts as truncated. The export sheet's size estimate is a dry run of every format, so it is skipped past a message count or byte budget, not just a transaction count — one socket can carry any number of frames. `ExportMessagesTest` pins it.

The export provider is `NetstatFileProvider`, a subclass: the manifest merger keys providers by class name, so declaring androidx's own would clash with an app that does too.

### UI

Compose + Material 3, hosted in a dedicated Activity with its own `taskAffinity` (launched from notification, the overlay bubble, or `Netstat.show()`). Navigation in `internal/ui/navigation/NetstatNavHost.kt`; screens under `internal/ui/list` and `internal/ui/detail` (with sub-packages for renderers, json, tls, cookies). The overlay bubble (`NetstatOverlay`) is a plain composable inside the host app's tree — no `SYSTEM_ALERT_WINDOW`, no WindowManager. Large bodies render through `VirtualizedBodyViewer`.

**One set of connection screens for every protocol.** `ConnectionScreen` (route `connection/{id}`), its analytics and the message screen serve a WebSocket and any connection reported through `openConnection` alike; what differs is words, not layout. `ConnectionWords.of(protocol)` (`ui/common`) is the one place they are chosen — a WebSocket keeps "socket" / "frames" / `WS` / the 101 handshake and close codes, anything else gets "connection" / "messages", its upper-cased id as the badge, and neutral colours (graphql-ws colouring needs `kind == graphql-ws`, not just a socket). A null protocol means WebSocket: rows from before the column. The list's protocol chips filter on `FilterState.kinds`, where each value is either an application kind (`graphql`, `graphql-ws` — `TransactionKind.isApplicationKind`, matched on `KIND_EXPR`) or a connection protocol id (anything else, matched on `PROTOCOL_EXPR` = `COALESCE(e.protocol, p.protocol)`, so a message follows its connection); several are alternatives. An operation filter lives only while GraphQL is the one protocol picked (`withKindToggled`), or it would hide everything the added protocol was to show. The connection chips come from `observeCapturedProtocols()` (what was actually captured, plus the active values), minus any that collide with an application kind. The preset key `protocol=` is read the way `openConnection` stores a protocol — decoded, trimmed, lower-cased, anything non-blank — so every chip survives a preset's round trip. The list's scope (`FilterState.scopeProtocol`, carried by `ScopeTarget` from a row's long-press menu or "View all") gives the chip its prefix — `socket:`, `mqtt:`. Wording goes in `ConnectionWords`, not in an `if` in a screen; a screen branches on `words.isWebSocket` only for what exists in WebSocket alone — the 101 upgrade, RFC 6455's close-code names. A connection row's close code and reason are columns of the row itself (`ConnectionRecorder.closed(code, reason)`), since a protocol without close frames has nowhere else to put them; `markConnectionOpened` writes the handshake's status and headers as an ordinary response when the host reports any.

**Theme.** `NetstatColors`, `RolePalette`, `TimingColors`, `CodeSyntax` and `NetstatType` are no
longer objects — each is a `@Composable @ReadOnlyComposable` getter over `LocalNetstatPalette` /
`LocalNetstatType`, so `NetstatColors.Card` reads the same at a call site but resolves per theme.
Consequence, and the thing that breaks: **a token cannot be captured into a top-level `val`, a
`data class` default or an enum constructor** — that freezes one theme's value. Anything built
outside a composition (a `SpanStyle` in a syntax highlighter, `ListStat`'s tone defaults, the
banner tones) takes the colour as a parameter, and a helper called from inside `remember { }` has
to be handed it rather than reading it.

The dark set is transcribed from designs `8a`–`8f` ("Dark theme — palette and six proofs") plus the
adopted `9b`; it is not derived here, and `NetstatPalettePreview.kt` renders both palettes token by
token, each pair on the surface it is used against. Three rules that are easy to undo:

- **Red means something went wrong, never that capture is on.** The header's capture indicator
  (`TrafficBars`) is `Accent`; it was the design's fixed recording red, which beside the red error
  count read as a problem. It is a status and not a control: five bars of real traffic,
  counted by the step in the newest row id, always the whole capture whatever the filter, flat and
  costing no frames while nothing arrives, grey while paused. A filled tile (it read as a second
  button over the funnel) and a glowing orb were tried and dropped. The funnel is as quiet as the
  pills until a filter is on.
- **Filled accents become containers, never a light fill with white text.** `AccentFill` /
  `OnAccentFill` (and the `ErrorFill` / `SecureFill` siblings) are how a filled accent is spelled:
  light fills with the accent and sets white, dark fills with the container and puts the accent in
  the text. `onFill(fill)` — luminance-picked ink or white — is the *exception* the design names,
  for the one selected control per screen (design 9d) plus the fills that are neither accent nor
  semantic (the count badge, a disabled slab).
- **Three surface tiers, and elevation is tint, not shadow.** `CodeSurface` sits *below* `Screen`
  (code and hex viewers), `Card` and then `SurfaceHigh` (sheets, menus, dialogs) above it. Nothing
  gains a border. Hairlines are absolute, not relative — a rule scaled by the same ratio as the
  surfaces around it disappears.

Known divergence: the design puts light's `containerHigh` at `#EEEDF4` and its code surface at
`#0F1420` (dark in *both* themes); we ship both at page level, as the light theme was signed off.
Only the dark values of those two tiers are implemented.

**Edge-to-edge.** The window is the screen: content draws under the navigation bar and keeps
scrolling there, and what a screen adds is spacing *inside* the scroll. Three pieces, in
`ui/common/NetstatInsets.kt`, and new UI normally needs one of each — `NetstatContentInsets` on the
Scaffold (`…NoTopBar` for the list, which has no app bar to inset the status bar for it),
`systemBottomInset()` added to the innermost bottom padding of whatever scrolls, and
`aboveSystemBottom()` on chrome that floats instead of scrolling (FABs, the search cards, the
snackbar) — a union of the keyboard and the bar, never the sum. The system's contrast scrim stays
enforced: it is what keeps three-button navigation legible over a moving feed.

Sheets are the exception: `contentWindowInsets = SheetWindowInsets` (none) and `Modifier.sheetContent()` on the
content, which caps it at 92% of the window and pads it clear of the keyboard and the bar. Don't let a
`ModalBottomSheet` keep its default insets: they pad the top by what the sheet covers of the status bar *where it
is now*, so its height depended on its position and its position on its height, and after a fling to the top it
shook on every frame. They also padded the bottom a second time. A sheet is a bounded surface: its footer is the
thing being reached for, so it pads rather than draws under.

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

**Cards and chips.** Every detail card pads by `CardInset` (14 dp); cells side by side go in a
`StatRow`, which makes them one height; a `CopyIconButton` that ends a card's row is offset by
`CopyIconInset`, so its glyph, not its touch target, ends at the text edge. Every chip is JetBrains
Mono Bold and lives in `ui/common/Chips.kt`: a badge, count, status or qualifier is a `Pill`, which
differs only by its role (don't set its padding or size per screen), and `TagChip`, `OutlineChip` (a card's tags: Medium, not Bold, and 6 dp corners, to stay behind the filled chips), `DotPill`,
`TogglePill` and `IconToggle` are the ones that do more. A small button's label is
`NetstatType.Action` (Roboto), since it is an action. The rounded square with a glyph that starts a
row, a banner or a dialog is an `IconTile` (three sizes); a tappable card pads by `CardActionPadding`.
The three timing cards share one layout, `TimingCard` in `ui/detail/TimingCards.kt`. A body's preview on a card goes through
`bodyPreviewLine`: the stored preview is always decoded as text, so a binary one is only said to be
"Binary data", in Roboto, because in mono it would read as the body.

**Banners** are two components in `ui/common/StateBanner.kt`; a screen never builds its own.
- `VerdictBanner` says how the thing a screen is about turned out ("Request failed", "Connection failed", "Connection is
  secure", "Expires soon"): large, with a gradient and a solid tile, at most one per screen. What was captured about it goes
  in `detail` (mono), and `copyText` adds the copy button.
- `StateBanner` says something *about* the screen: how to read it (Mocked, Interrupted, messages not recorded) or what is
  switched on. Flat, a pale tile, at most one button (`BannerAction`), which acts on what the banner says, or a switch
  (`BannerToggle`): the Mocks screen's "Use mocks", which as a plain card looked like the first of the rules under it.
- Amber: what you see is not the whole or the real picture. Red: it failed. Green: it is fine. Grey: a fact.
- Always an icon; the dot is only for a connection's state. Text is a sentence in Roboto, mono only for captured data.
- The two over the list (`ui/list/ModeBanners.kt`: capture paused, mocks on) are amber and each has the button that ends it.
  They were two designs, one of them grey, which read as another row. "Turn off" keeps the rules; a tap on the rest opens them.

`BodyNoticeBanner`, the strip inside a body card, is part of that card and not one of these.

**A screen's main action** floats in the bottom right corner, where the search button is: `NetstatFab` (New mock; Save, with
its word, so that it is seen), with `NetstatFabRoom` ending what scrolls under it, and a form's viewport ended above it (`NetstatFabReach`) while the keyboard is up, or it lies on the field being typed in. The box that holds it is padded by the scaffold's insets, so that it clears a cutout at the side. Not in the app bar, where it was overlooked, and not in a
bar across the bottom, which no other screen has. A lone destructive action is an icon in the app bar that asks first.

**Scroll edge.** Content that scrolls under something fixed (an app bar, the filter chips, a sheet's
title, a pinned card) puts `Modifier.scrollEdge(state)` (`ui/common/ScrollEdge.kt`) on its viewport,
before `verticalScroll`: a hairline that appears only once something is above it. `NetstatCardColumn`
has it built in; the app bar draws no rule of its own. Code panes keep their fixed 1dp rule instead, and
put `CodeSurfaceInset` inside the scroll (`CodeSurface(scrolls = true)`) so lines are cut at the rule.
A host's `BodyRenderer` keeps that inset outside, since its scroll is unknown.
`NetstatType.Code` and `LineNumber` keep one line height untrimmed (`LineHeightStyle.Trim.None`): Compose's default
trims a one-line text, so rows came out lower than the lines of a row that wraps. Don't override it per view.

**Catching around suspending code** goes through `runSuspendCatching` (`internal/util`), which rethrows a
cancellation; plain `runCatching` swallows it and the cancelled coroutine carries on. Use
`runCatching` only where nothing inside suspends (parsing, host callbacks, file handles).

**A tap counts once.** Two guards, for two kinds of button. One that opens or closes a page goes through
`navController.from(entry)` in `NetstatNavHost`, which does nothing once that page is no longer on top: a page
sliding out can still be tapped, and the second tap opened another page or closed the one underneath. One that
does something (save, delete, copy, undo) wraps its `onClick` in `debounced` (`ui/common/Debounce.kt`), as the
shared buttons do. Switches, pills, "next match" and menu items are not debounced: they are tapped quickly on purpose.

**Page transitions** (`NetstatNavHost`). One page pushes the other out, both opaque, over a painted
background; a crossfade showed two half-transparent pages and the host's window behind them. Opening
waits 140 ms (`PageOpen`) so the page is composed before it moves; going back does not. The
`predictivePop*` pair has to be set too, or the back gesture plays the library's own shrink and fade.
A screen returned to must be whole in its first frame, so what it shows is a `StateFlow`
(`stateIn`) in its ViewModel, never a cold flow collected with an empty `initial`; and "nothing here"
is said only once `TransactionSections.loaded`. `NetstatDetailScaffold` shows its spinner after 400 ms.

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

A body's pills are what it was recognised as (`resolveBodyViews`); the "More" pill forces any other built-in
view (`otherBodyViews`), so every one of those has to survive a body it was not made for: it shows what it can, and with nothing to
draw it shows `UnreadableBodyState`, the same for every view. A forced view does not check the body beforehand. A host's
`BodyRenderer` that refused the body is never forced: one that throws while composing crashes the app.

The selected view follows the body's first view until the user picks one: a response in progress has
no type yet and offers Raw first (`BodyViewStateTest`).

The body screens keep both of the first two in `BodyViewState` (`ui/detail/BodyViewState.kt`), one
holder shared by `BodyDetailViewModel` and `WebSocketFrameDetailViewModel`. It owns the whole-file
passes — `ByteMatches` (byte-offset search hits) and `WrapIndex` (the display-row index) — because
those cost seconds on a large body. The split is deliberate: **offsets are a property of the file
and live in the ViewModel; rows are a property of the viewport and are re-derived in the composable**
(`MatchState.project`, a binary search per hit). `BodyDocuments` (`ui/detail/BodyDocuments.kt`), beside it in
both ViewModels, holds what the in-memory views decoded (`JsonDocumentState` with its folds,
a `Decoded<T>` for XML, GraphQL, form and image) and `DocumentSearch`, the search over the
one on screen. All of it runs on `Dispatchers.Default`. A search answer belongs to one document, query and options,
and while it is being looked for the count is left alone, never reported as 0: that would send the reader back to
the first match (`DocumentSearchTest`). A new view decodes into `BodyDocuments` and searches with `hitsOnScreen`.
**No `Text` ever gets a whole body**: 500 KB in one took four seconds to lay out and up to ten per letter searched.
JSON that does not parse to its end (any JSON cut by the cap) is not offered as JSON (`JsonRenderer.canRender`) and opens as Raw, a form or GraphQL value is `clipped()`. Several values in a row (NDJSON) are a tree each, one after another (`JsonNode.parseAll`); a tree of the first alone hid the rest. Styles a row's `remember` is keyed on are data
classes; a new instance per recomposition coloured every row again. `TransactionSections` for everything the detail screens decode out of one row
(headers, query string, cookies, GraphQL errors, X.509 chain), keyed on the raw columns so a row
re-emitted by another write does not re-decode its certificate chain.

Per-row lookups the feed fires from `produceState` (`countFor`, `matchFor`) are memoised in
`TransactionListViewModel` and cleared whenever `transactionCount` changes — so a cached answer is
never staler than the feed, which is the only reason caching them is allowed. Prefer not needing
one: a socket row's "7 frames" used to be a third such lookup and is now a column of
`FEED_COLUMNS`, measured only on the row that shows it.

The connection screens never load a connection's messages either: its counts, newest message,
close frame and the rate chart's window are aggregate queries (`getWebSocketStats`,
`getConnectionSummary`, `getMessageRate`). A chatty socket holds thousands of messages and every
write re-runs these queries; the list they replaced was every row, previews and payloads included.
They are not all bounded: the newest message and the rate window are range reads on the
`(parentId, timestamp)` index, but the stats and the close-frame lookup still walk the socket's rows
(no payload read, no row built) — O(messages) per write, which is what to measure before adding more.

The two launch extras (`EXTRA_CONFIRM_CLEAR_ALL`, `Netstat.EXTRA_PRESET`) are removed from the
intent once read: the intent outlives the Activity, so a rotation would otherwise replay them.

A feed card is skipped when its row did not change, which every stored message depends on (each reloads the page):
what `TransactionListScreen` hands a card (`onClick`, `actions`) is remembered per row. List keys come from `itemKey`,
which peeks; reading `pagingItems[index]` there loaded pages nobody scrolled to.

### Filter presets

Presets are stored in `SharedPreferences` as Moshi JSON (`FilterPresets` / `FilterStateJson`, behind
the `PresetStore` interface) and shared as a readable one-liner (`PresetString.kt`, designs
3n/3o/3p):

```
netstat:1;name=Checkout+debugging;method=POST;status=4xx,5xx;tag=checkout,write;dur>500ms;host=api.example.com
```

Every filter that is a choice is a set, its values OR-ed, filters AND-ed; only the frame direction and the
typed-in host are single. "Errors only" is not a field: `error=true` is still read, as the buckets
`4xx,5xx,failed` (`narrowedToErrors`), and never written. `FilterStateJson` keeps the old one-value fields
for reading presets saved before.

Multi-value keys (`protocol`, `method`, `op`, `type`, `status`, `tag`, `-tag`, `-conn`, `-msg`, `-name`) enumerate inside **one** clause, comma-separated. The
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
