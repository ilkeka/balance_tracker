# Balance Tracker — AGENTS.md

## Project

Compose Multiplatform income/expense tracker. Targets: Android, Desktop (JVM), iOS, Web (Wasm/JS), with optional Ktor server for local development. Device-to-device sync is manual: the user pairs two devices and starts a sync from the sync screen (no cloud account required).

## Build & Run

```sh
./gradlew build                          # full build (CI)
./gradlew :server:build                  # server-only (for Docker)
./gradlew :server:run                    # start Ktor server on :9090
./gradlew :desktop:run                   # desktop app
```

- Gradle 9.6.1 wrapper, configuration cache enabled
- JDK: **24** for `:desktop`/`:server`, **21** for the Android build (`:android` + `shared/*` modules compile to JVM target 21, so F-Droid's JDK 21 build server works)
- `./gradlew test` runs `kotlin.test` tests (no instrumented tests)

## Module layout

| Module | Targets | Role |
|---|---|---|
| `:android` | Android | App entrypoint (`MainActivity`), Koin init in `MainApplication` |
| `:desktop` | JVM | Desktop entrypoint, Koin init in `main()` |
| `:web` | WasmJS | Web entrypoint, Koin init in `main()`, uses sql.js web worker |
| `:server` | JVM | Ktor server, `io.ktor.server.netty.EngineMain`, SQLDelight (`ServerDatabase`) |
| `:shared:app` | Android, iOS, JVM, WasmJS | Navigation shell (`CommonApp`), screen wiring, rememberManager |
| `:shared:common` | Android, iOS, JVM, WasmJS | `BalanceTrackerSDK`, SQLDelight (`Database`), `appModule` (expect/actual per platform) |
| `:shared:core` | Android, iOS, JVM, WasmJS | `Manager`/`State`/`Intent`/`SideEffect` base classes |
| `:shared:home` | Android, iOS, JVM, WasmJS | Home screen |
| `:shared:transaction` | Android, iOS, JVM, WasmJS | Transaction CRUD screens (list, add, edit, details) |
| `:shared:resources` | Android, iOS, JVM, WasmJS | Compose resources, theme, colors |

## Architecture

- **MVI pattern**: each screen has a `Manager` (scope + sendIntent), a sealed `State` / `Intent` / `SideEffect`
- **DI**: Koin, `appModule` is platform `expect`/`actual`. Server has its own `serverModule`.
- **Navigation**: Jetpack Navigation Compose with `@Serializable` type-safe route classes
- **Data**: `BalanceTrackerSDK` interface, SQLDelight for local DB with per-platform drivers (Android: `AndroidSqliteDriver`, iOS: `NativeSqliteDriver`, JVM: `SqliteDriver`, WasmJS: `web-worker-driver`)
- **Networking**: Ktor client in shared module (CIO engine)

## UI conventions

- Use **Compose Multiplatform** only — no platform-native UI (XML layouts, SwiftUI, etc.)
- Use the app's design system from `:shared:resources` for theme (`AppTheme`, `Colors.kt`) and Material 3 components (`material3`)
- No custom composables that reimplement existing Material 3 or theme primitives
- Never hardcode user-facing strings — always add them to `:shared:resources` `strings.xml` **and** provide translations for all defined languages (`values-*/strings.xml`)
- Always keep `strings.xml` entries sorted alphabetically by `name` attribute

## Key quirks

- JVM target: `JVM_24` everywhere
- Compiler flags: `-Xreturn-value-checker=full` on `:shared:common`, `-Xwasm-kclass-fqn` on wasm targets
- SQLDelight schemas live in `shared/common/src/commonMain/sqldelight/` (client) and `server/src/main/sqldelight/` (server, `ServerDatabase`)
- Compose resources: `shared:resources` uses `publicResClass = true`, generated class at `me.ilker.balance_tracker.resources.Res`
- iOS framework exported as `BalanceTracker`, SwiftExport's `flattenPackage = "me.ilker.balance_tracker"`
- Web uses `wasmJs` (not legacy JS), sql.js WASM copied via `copy-webpack-plugin`

## CI / Deploy

- **Build workflow**: `ubuntu-latest`, JDK 24 (zulu), on push to `main` and PRs
- **Deploy workflow**: manual trigger, builds `:server:build`, pushes `ilkeraslan0/balance_tracker:latest` Docker image to DockerHub

## Docker

- Multi-stage: `eclipse-temurin:24-jdk` (build), `eclipse-temurin:24-jre` (runtime)
- Builds via the Gradle wrapper: `./gradlew --no-daemon :server:buildFatJar`
- Runtime: jar at `/app/server.jar`, `WORKDIR /data`, SQLite `Database.db` written relative to `/data`
- Run: `docker run -d --name balance-tracker -p 9090:9090 -v /root/balance-tracker:/data --restart unless-stopped ilkeraslan0/balance_tracker:latest` — the volume must mount `/data` (not `/` or `/app`), otherwise it hides `server.jar`
