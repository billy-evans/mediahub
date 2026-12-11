# MediaHub Watchtower

A native Kotlin/Compose Android console for this machine's MediaHub server. It
answers one question first — *is another AI running, which model, what is it
doing, is it healthy* — and then covers the whole web admin surface and more:
downloads, storage, warehouse, hydrator, catalogue quality, services, logs,
backups, users, invites, audit, settings, TV, builds, alerts, on-call, pairing,
profiles, diagnostics.

No WebView. No mock data. Every screen renders live server data or a visible
empty/error/offline state with a reason.

```
┌─────────────────────────────┐        ┌──────────────────────────────┐
│ S24 Ultra (emulator-5556)   │  HTTPS │ media-hub :3001 (staging)    │
│ 49 Compose screens          │ ─────► │  /api/mobile/*  (new module) │
│ 41 mobile routes consumed   │  cookie│  /api/admin/*   (existing)   │
│ 58 unit tests               │        │  OpenCode DB read-only       │
└─────────────────────────────┘        └──────────────────────────────┘
```

## What it does

**AI observatory.** Live agent state derived from OpenCode's own database
(`~/.local/share/opencode/opencode.db`, opened read-only): working / waiting /
idle / stalled / failed, the model and variant, current tool, files touched,
tokens, cost, elapsed time. A five-second server-side cache and SSE keep the
list current without hammering the host. Per-agent detail, automations, spend by
account and range, timeline, alerts with ack/snooze, and alert rules.

**Admin parity.** Downloads (list, filter, pause/resume, delete, add magnet),
drives, storage forecast, warehouse status and controls, hydrator, discovery
refresh, cached torrents, title lookup, quality report, services with guarded
restart, journal logs, network, backups, digest, users and roles, invites, audit,
settings, integrations (masked), TV remote and builds.

**Beyond the web console.** Incident triage, on-call rota, natural-language ops
assistant (offline, deterministic), runbooks, command palette, QR pairing,
device revocation, security posture, diagnostics export, storage watch, profiles,
Glance widget, quick-settings tile, ops-watch foreground service, offline cache
with age, deep links for every screen, share-sheet magnet import.

## Layout

```
app/                 Kotlin/Compose app
  src/main/java/local/mediahub/watchtower/
    ui/              screens, theme, components, navigation
    data/            ApiClient, repository, cache, session, diagnostics
    domain/          models, status engine, redactor, formatters, NlParser
    work/            workers, notifications, widget, tile, boot receiver
    di/              service locator
  src/test/          58 JVM unit tests
  src/androidTest/   Compose UI tests
tools/               emulator, build, install, screenshot, sweep, verify-writes
docs/                architecture, API, matrix, situation, plan, testing, security,
                     design, decisions, report
builds/              signed release APK
```

## Build

```bash
export ANDROID_SDK_ROOT="$HOME/android-sdk"
./gradlew :app:assembleDebug          # debug APK
./gradlew :app:testDebugUnitTest      # 58 unit tests
./gradlew :app:assembleRelease        # signed release (needs keystore.properties)
```

Toolchain: AGP 8.5.2, Kotlin 1.9.24, Compose BOM 2024.06.00, compileSdk 36,
targetSdk 34, minSdk 26. compileSdk is 36 because the instrumented suite runs on
the API 36 S24 Ultra image and needs the API 36 test stack (Espresso 3.7.0,
androidx.test 1.3.0); Espresso 3.6.1 and older crash there. The host has 9 GB, so
`tools/memguard.sh` stops the emulator before a build and refuses to boot the
emulator while a build lock is held. Turn-take between Gradle and the emulator;
never run both at once.

## Run on the emulator

```bash
bash tools/emu_boot.sh      # boots s24_ultra on emulator-5556, 4096 MB cgroup
bash tools/install.sh       # installs and starts the debug build
bash tools/shot.sh out.png  # screenshot
bash tools/sweep.sh         # screenshot every destination via deep links
bash tools/secure_proof.sh  # prove FLAG_SECURE: tree present, pixels withheld
bash tools/publish.sh       # copy APKs to the :8091 download page
bash tools/emu_stop.sh      # stop before the next build
```

Never touch `mh_tv` / `emulator-5554` or the TV device.

## Test

```bash
./gradlew :app:testDebugUnitTest          # 58 JVM tests, no device
bash tools/verify_api.sh                  # 46 mobile GETs against staging
bash tools/verify_writes.sh               # 16 write-path checks, audited
bash tools/test_on_device.sh              # 5 Compose UI tests on the phone
bash tools/test_on_device.sh emulator-5556   # …or on the AVD
```

`tools/test_on_device.sh` installs the debug app and the androidTest APK in place
(same signing key, so the session survives) and runs the instrumentation runner.
The phone target defaults to the paired wireless device; pass a serial to choose
another. The instrumented suite needs `compileSdk 36` and Espresso 3.7.0 because
the phone is API 37 and the AVD API 36.

## Updates

The app updates itself. `tools/publish.sh` writes `update.json` beside the APKs;
the server exposes it at `GET /api/mobile/app-update` and the app compares its own
`versionCode` to it. When the server is newer the app replaces its whole UI with
an **Update required** gate that downloads the APK (verifying its SHA-256) and
hands it to the Android installer — the app is unusable until the new build is
running.

```bash
bash tools/release.sh "Release notes shown on the update screen"
```

That one command bumps `versionCode`, builds debug + release + tests, publishes
the APKs and `update.json`, and sends a heads-up notification. A failed check
never gates, so an offline phone cannot lock itself out.

## Home and away

The production profile carries the public Funnel URL as a fallback
(`BuildConfig.FUNNEL_URL`). `ApiClient` tries the configured address first and,
only on a *network* failure, retries the Funnel and promotes it — so the app uses
the LAN at home and the public URL away, with no profile switching and no
re-login (the session cookie is host-agnostic). A reachable server that returns
4xx/5xx is never failed over.

## Server

The app talks only to media-hub. The mobile module is `~/media-hub/lib/mobile.js`
(41 routes), mounted in `server.js` behind `requireAdmin`. The OpenCode database
is opened with `readOnly: true` and `PRAGMA query_only=ON`; the module never
writes to it. See `docs/ARCHITECTURE.md` and `docs/API.md`.

## Secrets

Nothing sensitive lives in this repo. The session cookie is in
EncryptedSharedPreferences. The admin password is never stored. Signing material
is in `~/.config/watchtower/keystore.properties` (outside the repo). Staging
credentials are in `~/.config/watchtower/staging-admin` (mode 600).
