# Nuke Development Conventions

These conventions apply to the whole repository. The user's current explicit request takes precedence over this file; for architecture and commands, the source, the build configuration and the latest verification results are authoritative. `CLAUDE.md` is a relative symlink to this file: edit `AGENTS.md` only.

The project is `Nuke`, an Xposed and Zygisk module for WeChat (`com.tencent.mm`). applicationId, base package and Magisk module id follow `me.dartcv.nuke`. The architecture is that of the author's project FuckQQ and is described in `docs/`, which source comments cite by number and section: keep that numbering.

## 1 Working principles

- Read the relevant code and the matching document in `docs/` before changing anything. Start with `docs/14-concepts.md`.
- Deliver changes that build and can be verified against the current request. Preserve unrelated changes made by the user or other tasks.
- Prefer simple, explicit interfaces. Do not build an abstraction before something uses it.
- Reply in the language the user writes in. `README.md` and `docs/` are Chinese; identifiers, code comments, logs and commit messages are English.
- Docs never describe reserved capabilities as implemented. Update the document in the same commit as the behavior it describes.

## 2 Git branches and commits

- The integration branch is `master`; branch from it as `feat/<name>`, `fix/<name>`, `refactor/<name>`. The code before the rewrite (Nuke 1.0.7, with QQ and Douyin too) is not in this repository.
- Check `git status --short` and the branch before changing anything. Never reset, clean, force push or rewrite history over the user's work unless asked for that operation. Push only when asked, and confirm the remote branch afterwards.
- Each commit covers one complete change. Stage by explicit path, review the staged diff and run `git diff --cached --check`.
- Commits follow Conventional Commits, in English: `<type>(<scope>): <description>`. Breaking changes use `!` and a `BREAKING CHANGE:` footer. `tools/check_commit_msg.py` checks this in CI and in `.githooks/commit-msg` (`git config core.hooksPath .githooks`).

## 3 Technology and size

- The module is Kotlin, the settings page React in a WebView, native code Rust. C++ is limited to the shim in `native/zygisk/shim` that LSPlant's interface needs. Build and check tools are Python or Gradle tasks in `build-logic`.
- The APK carries three runtime dependencies: the Kotlin standard library, DexKit and, for the module's own app only, the libxposed service. Compose, AndroidX, coroutines, serialization libraries, KavaRef and the like stay out (docs/13 section 2). A new runtime dependency needs the user's agreement, an entry in that table and the size report before and after.
- `size-budget.json` limits every part of the APK. Raise a limit only in the commit that needs it, and say why.
- Versions are pinned in `gradle/libs.versions.toml`, `native/*/rust-toolchain.toml`, `native/third_party.lock.json` and `ui/web/package-lock.json`.

## 4 Layers

- Queries (`:query`) find WeChat's code, capabilities (`:capability:*`) operate WeChat, features (`:feature`) change its behavior. The settings page, MCP and features call capabilities through one client and never each other. `docs/02-project-structure.md` has the dependency table; `checkBoundaries` enforces it.
- Use `HostClass`, `HostMethod` and `HostField` when the class name is known and a DexKit query when it is not. Every query says what it is anchored on. A query that finds nothing or too much locks what depends on it; never take the first match.
- Features, capabilities and queries register by annotation; KSP generates the catalog. Never edit generated files or keep a hand-written list.
- A feature declares every query, capability and event it uses in `@Requires` or `@Optional`, picks the narrowest Hook verb, and does not start threads or keep an Activity or View beyond its scope.
- Only the code of `:core:loader` uses framework APIs; `:app` has them as `compileOnly` for R8 alone (docs/13 section 3). The libxposed service, by which the module's own app reads its state, appears only in `:app`. WeChat's classes are never imported and there are no stubs of them: take classes, methods and fields from queries, and use `Members` only for objects whose class is not known before (docs/12).
- Visible text lives in `:i18n` in three languages: English in `values/`, Simplified Chinese in `values-zh/`, Traditional Chinese in `values-b+zh+Hant/`. Write all three together; `checkStrings` fails otherwise.
- Icons of the settings page come from Phosphor; do not draw your own. Reuse `ui/web/src/nukeui`.

### How the parts meet

- Start: an entry in `:core:loader` loads `ApplicationLoaderProfile` (`:app`, package `assembly`) by name. It is the only place that wires storage, queries, capabilities, features, MCP and the page together. The stages are ATTACH, CRITICAL, EARLY (the default of features) and DEFERRED, which follows the first frame.
- Scan: DexKit runs only in the main process, in the background after the first frame, for the queries the cache lacks; until then what needs them is `PENDING`. The cache is keyed by the identity of WeChat's code. After changing what a DexKit query matches, raise its `version` by one, or release builds keep the old result. Debug builds scan again after every build and hide the mistake. `HostClass`, `HostMethod` and `HostField` derive their version.
- Call: `caps.newCall` passes availability, permission and rate limit before it reaches the handler, which answers its `Reply` exactly once. Calls are typed inside the process and JSON only at the edges, MCP and the page.
- Page: it speaks JSON-RPC over one bridge (`ui/bridge` in Kotlin, `ui/web/src/bridge` in TypeScript). Managing the module goes through `cap.call` to the `module.*` endpoints, most of them in `ManagementEndpoints.kt`, not through new bridge methods.
- Catalog: KSP writes an index per module, and `:app` merges them into `ModuleCatalog` and `app/build/generated/ksp/debug/resources/catalog.json`, which shows what each query locks.
- Adding something: docs/02 section 6 lists the files. String keys follow from ids with dots as underscores: `feature_<id>_title` and `_desc`, `cap_<id>_title` and `_desc`. The page shows features and their options, and MCP offers `PUBLIC` capabilities, without further code.

## 5 Hooks and lifecycle

- One target has one underlying Hook; the shared scheduler runs all subscriptions on it. Disabling a feature must not break calls in flight.
- A callback that fails is skipped, its feature stops and leaves a failure record. WeChat goes on as if the callback were not there.
- A Hook frame is valid only in the current synchronous callback, on its thread.
- ClassLoaders, processes, accounts and code identities are boundaries. Never key a reflection cache by class name alone and never persist a `Method` or `Class`.
- The scope is WeChat alone: the main process and its child processes that are not isolated. `app/host-scope.properties` is the single source. A feature runs in the main process unless it declares another kind.
- Whichever entry arrives first owns the process (docs/04 section 3); a failed owner keeps it.
- When something is unavailable, say so with its reason. No placeholder success and no silent fallback.

## 6 Rust

- Every `unsafe` needs an adjacent `// SAFETY:` comment. No panic may cross the FFI boundary.
- `:app:testNative` runs the tests of all crates and Clippy with `-D warnings`; `:app:buildNative` checks exports, dependencies and alignment.

## 7 Comments

- Comments explain reasons, constraints, threading and lifecycle, not what a line does. KDoc on declarations is short, usually one or two lines. Delete stale comments and TODOs.
- Keep third-party sources and license texts as published.

## 8 Verification

```bash
./gradlew check                    # tests, boundaries, strings, page, native; with a key also the release APK
./gradlew :app:assembleDebug       # debug APK with all three entries
./gradlew :app:apkSizeReport       # app/build/reports/apk-size.md, needs a key

# One test class. The task is `test` in the JVM modules (:core:runtime, :protocol:codec, :capability:api,
# :capability:runtime, :mcp, :ksp, :build-logic) and `testDebugUnitTest` in the Android ones, :app included.
./gradlew :core:runtime:test --tests '*HookDispatcherTest'
./gradlew :feature:testDebugUnitTest --tests '*TabletModeTest'

# Single checks
./gradlew checkBoundaries checkStrings          # no native build; checkStrings runs KSP of all modules
./gradlew :app:testNative                       # Rust tests and Clippy
python3 tools/check_commit_msg.py --range origin/master..HEAD

# Page, in ui/web after `npm ci`
npx vitest run src/state.test.ts                # one test file; `npm test` runs all
npm run dev                                     # in a browser with a simulated bridge, docs/10 section 10
npm run build                                   # needs keys.gen.ts from ./gradlew :i18n:generateWebStringKeys
```

- The toolchain is in the build section of `README.md`. The SDK comes from `sdk.dir` in `local.properties` or `ANDROID_HOME`. Every APK, debug too, needs the NDK, CMake and Rust; `-Pnuke.webui.skip=true` replaces the page by a placeholder where Node is missing.
- Run one Gradle build at a time. Pure document changes need no build.
- New behavior and fixes come with tests; Hook semantics, concurrency and rollback always do. JVM tests use the fakes in the modules' test sources, not Robolectric: `FakeBackend` for Hooks, `FakeScope` for features, compiled fixtures for KSP. WeChat's classes that a test needs are small stand-ins in its own test sources.
- What only a phone can show is listed in `docs/testing-phase1.md` to `docs/testing-phase4.md`.
- A release build runs only when signed with the project's own key (docs/04 section 9), so without that key only debug builds exist. A fork changes `CERTIFICATE` in `native/guard/src/lib.rs`.
- Report JVM tests, compilation, artifact checks, installation and behavior in real WeChat separately; one never stands for another. Without a device, say which steps were not done.
- Install test builds with `adb install -r`. Never uninstall, clear data or change the scope on your own.

## 9 Sensitive material

- Never commit `local.properties`, credentials, keystores, APKs, build output, real account data or user content. Deliverables go to the ignored `artifacts/`.
- Logs and the diagnostics report never contain chat text, tokens, option values or complete user ids.
- The project is MIT (`LICENSE`, `NOTICE`). Do not paste source whose license does not fit. A third-party component added to the APK also goes into `ui/web/src/licenses/index.ts`.
