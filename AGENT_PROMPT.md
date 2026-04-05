# Agent Prompt: Implement Netstat Library

You are implementing Netstat — an on-device network debugging library for Android. All design decisions have been made. Your job is to write code, not to redesign.

## Context Files (read these first)

1. **`TECHNICAL_ASSIGNMENT.md`** — feature specifications, data models, UI behavior, architecture decisions. This is the source of truth for *what* to build.
2. **`IMPLEMENTATION_PLAN.md`** — step-by-step build guide with specific files, classes, code snippets, and verification checkpoints. This is the source of truth for *how* to build it.

Read both files completely before writing any code.

## Current Project State

- Fresh Android Studio project at `/Users/aam/AndroidStudioProjects/Netstat`
- Existing `app` module (Compose-based, minSdk 28, targetSdk 36)
- Version catalog at `gradle/libs.versions.toml` (AGP 9.1.0, Kotlin 2.2.10, Compose BOM 2026.02.01)
- No library module yet — you will create it

## What to Implement

MVP = Phases 1 + 2 + 3 from the technical assignment. Follow the implementation plan steps 1 through 10 in order.

**Do not skip steps.** Each step builds on the previous one. After each step, verify it compiles before moving to the next.

## Implementation Rules

1. **Follow the plan.** The implementation plan specifies files, classes, package structure, and code patterns. Use them. Do not invent a different architecture.

2. **Single module.** All library code goes in the `:netstat` module. Package structure:
   ```
   aam.netstat.api          — public API
   aam.netstat.internal.*   — everything else (mark classes `internal`)
   ```

3. **Dependencies.** OkHttp is `compileOnly` — the consumer provides it. Room uses KSP for annotation processing. Check `IMPLEMENTATION_PLAN.md` Step 1 for the full dependency list.

4. **Verify after each step.** Run `./gradlew :netstat:assembleDebug` (or the test command specified in the step) before proceeding.

5. **Do not add features not in the technical assignment.** No extra abstractions, no speculative code, no "improvements" beyond what is specified.

6. **Key technical decisions (do not change these):**
   - Room + Paging 3 for transaction list (not Flow<List>)
   - Two-tier search: Room FTS for list, file scan for body viewer
   - Body storage: raw bytes on disk, decoded at render time by BodyRenderers
   - Renderer size threshold ~1-2MB: below → custom renderers, above → virtualized plain text
   - Compose Navigation within NetstatActivity (list → detail)
   - Separate Activity with `taskAffinity` for the UI
   - Hybrid filter UI: chip bar + bottom sheet
   - WebSocket frames throttled (500ms batch writes)
   - Overlay is a composable wrapper, NOT WindowManager

7. **Version catalog.** Add all new dependencies to `gradle/libs.versions.toml`. Use latest stable versions. Look up actual version numbers — do not guess.

8. **Kotlin conventions.** Use coroutines + Flow for async. No RxJava. No Dagger/Hilt — manual DI. Use `internal` visibility for non-public API classes.

## Step-by-Step Summary

For quick reference. See `IMPLEMENTATION_PLAN.md` for full details.

```
Step 1:  Create :netstat library module, add dependencies, verify build
Step 2:  Public API surface (Netstat object, config, data models, interfaces)
Step 3:  Room database (entities, DAOs, FTS), body file storage, repository
Step 4:  OkHttp interceptor (capture, body streaming, header redaction, async save)
Step 5:  Transaction list UI (Paging, LazyColumn, list items, theme)
Step 6:  Transaction detail UI (tabs: overview/request/response, basic body viewer)
Step 7:  Notifications (sticky notification, quick actions, error-only mode)
Step 8:  Tags, filtering, search (tagging API, hybrid filter UI, FTS, body search)
Step 9:  Body rendering (JSON tree viewer, syntax highlighting, custom renderers, virtualized viewer)
Step 10: Demo app + polish (sample API calls, error handling, performance verification)
```

## When You Get Stuck

- If a Room/Compose/Paging API has changed since the plan was written, adapt the implementation to the current API while keeping the same behavior.
- If the plan is ambiguous, prefer the simpler approach.
- If something in the plan conflicts with the technical assignment, the technical assignment wins.
- If you discover a genuine problem with the design, document it as a comment in the code and continue. Do not redesign on the fly.
