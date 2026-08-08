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

Package `aam.netstat.api` is the core public surface (`Netstat`, `NetstatConfig`, `NetstatRequest/Response`, `BodyRenderer`, `NetstatOverlay`, ...). Everything under `aam.netstat.internal` is Kotlin-`internal`, with one deliberate exception: a narrow set of classes is `public` + `@RestrictTo(LIBRARY_GROUP)` so `:netstat-okhttp` can reach them across the module boundary (`NetstatRuntime` — the bridge object exposing repository/bodyStorage/config/ioScope/notificationManager and isPaused/currentTags — plus `TransactionRepository`, `BodyStorage`, `NetstatNotificationManager`, `WebSocketFrameBuffer`, `WebSocketFrameEntity`, `ConnectionPhase`, `PhaseTimingResult`, `CertificateSerializer`). When adding to this surface, keep members that adapters don't need marked `internal`.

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
- `internal/data/body/BodyStorage` — request/response bodies stored as raw bytes in files under `filesDir/netstat_bodies`, streamed via Okio with a size cap and an inline preview; full bodies are never held in memory. DB rows reference bodies by file ref.

### UI

Compose + Material 3, hosted in a dedicated Activity with its own `taskAffinity` (launched from notification, the overlay bubble, or `Netstat.show()`). Navigation in `internal/ui/navigation/NetstatNavHost.kt`; screens under `internal/ui/list` and `internal/ui/detail` (with sub-packages for renderers, json, tls, cookies). The overlay bubble (`NetstatOverlay`) is a plain composable inside the host app's tree — no `SYSTEM_ALERT_WINDOW`, no WindowManager. Large bodies render through `VirtualizedBodyViewer`.

### Text search engine

`internal/util/textsearch/` is a self-contained, JVM-testable search engine over body files (byte-offset based, mmap for files ≥ 8 MB, custom case folding incl. Cyrillic). It has its own `README.md` in that directory — read it before touching this code; it documents invariants (single byte-offset space, no size-dependent match semantics) that are easy to break.
