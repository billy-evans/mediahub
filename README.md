# MediaHub

A self-hosted, multi-user media streaming, discovery, and library platform with a **Web App**, a **Native Android TV / Google TV App**, and a **Native Android Monitoring App (Watchtower)** — all in one modular monorepo.

---

## Components

| Directory | Component | Platform |
|---|---|---|
| [`server/`](server/) | MediaHub Backend + Web App | Linux, macOS, Windows, Docker (Node.js 22 + PostgreSQL) |
| [`tv-app/`](tv-app/) | Native Android TV / Google TV Client | Android TV / Google TV (Kotlin + Jetpack Compose + Media3/libVLC) |
| [`mobile-app/`](mobile-app/) | Watchtower Server Monitor & Admin App | Android Phones / Tablets (Kotlin + Jetpack Compose) |

### Highlights
- **Multi-Device TV Control Studio (`/tv-control`):** Manage multiple Android TV / Google TV devices independently or via a Global Default profile, with grouped screen categories, instant search, live SSE telemetry, instant hot-reload layout switching, **unconstrained global + per-screen Design Customisability** (button sizes, padding, chip/card/text scale, preview panel ratio, spacing, grid columns), one-click **Open This Screen on TV**, custom saved presets, remote app restart (in-app self-restart + optional LAN ADB fallback), navigation/playback/profile remote controls, and activity logs.
- **104 Switchable TV Structural Layouts across 20 Screens & Sections:** Live-switch finalized layouts across **Home (6)**, **Search (7, including Full-Height Right Dossier)**, **Browse (7)**, **My List (5)**, **Downloads (8)**, **Sources (5)**, **Title Page Shell (5)** + individually mix-and-match **Episodes (6)**, **Suggested (6)**, **Cast & Crew (6)**, and **Details (5)** sections, plus **Season Episodes (5)**, **Full Credits (4)**, **Person (4)**, **Studio (4)**, **Settings (4)**, **Watch Party (4)**, **Welcome/Profiles (4)**, **Navigation Shell (5)**, and **Player HUD (4)** — all strictly preserving the exact MediaHub palette, single-line tags/labels, smooth TV-centred scrolling, exact edge alignment, and strict D-pad focus boundaries.
- **Downloads & Sources Overhaul:** Unused-storage drive bars, cached `ffprobe` video/audio/subtitle technical specs, multi-episode pack inspection, expand-in-place controls, safe permanent-pin-aware deletion, and rich parsed release tags on Sources.

---

## One-Click App Downloads (APKs)

Pre-built APKs are published separately on [**GitHub Releases**](../../releases/latest) so you don't need Android Studio just to use MediaHub:

- **Android TV / Google TV App (`mediahub-tv.apk`)** — Sideload onto your Google TV / Nvidia Shield / Android TV box, open **Settings → Change server**, and point it at your server URL (`http://<your-server-ip>:3000`).
- **Mobile Monitoring App (`mediahub-mobile.apk`)** — Install on your Android phone, enter your server URL, and sign in with your admin account to monitor streams, storage, downloads, and invites.

---

## Quick Server Setup (Modular)

MediaHub is designed to fit **any** server setup — from a fresh Raspberry Pi or headless Ubuntu box to a Windows PC or an existing homelab server that already runs PostgreSQL, reverse proxies, or other apps.

### Option 1: Interactive Installer (Recommended)

**Linux / macOS / Headless Server:**
```bash
git clone https://github.com/billy-evans/mediahub.git
cd mediahub
chmod +x install.sh
./install.sh
```

**Windows (PowerShell):**
```powershell
git clone https://github.com/billy-evans/mediahub.git
cd mediahub
.\install.ps1
```

The installer lets you pick **only what you want**:
- **Docker Compose** or **bare-metal Node.js 22+**
- **Bundled PostgreSQL** or **your existing PostgreSQL server**
- **Optional Torrent/Indexer stack** (Prowlarr + qBittorrent)
- **Optional Companion APIs** (`ENABLE_TV_API`, `ENABLE_MOBILE_API`)
- **Custom HTTP Port** (with automatic port-in-use detection so existing services are never disturbed)

For headless / automated deployments, run `./install.sh --help` to see all `--non-interactive` flags.

### Option 2: Direct Docker Compose

Copy `.env.example` to `.env`, edit your settings, and launch only the profiles you need:

```bash
cp .env.example .env
# Edit .env with your API keys and DB settings

# Server + bundled PostgreSQL (most common):
docker compose --profile postgres up -d --build

# Server ONLY (connecting to your existing PostgreSQL server):
docker compose up -d --build

# Full stack (Server + PostgreSQL + Prowlarr + qBittorrent):
docker compose --profile postgres --profile torrents up -d --build
```

---

## Getting Your Free API Keys

MediaHub never ships with hardcoded keys. You bring your own free personal keys in `.env`:

| Service | Required? | Cost | Where to Get It |
|---|---|---|---|
| **TMDB** (`TMDB_API_KEY`) | Recommended (catalog, posters, discovery) | Free | [themoviedb.org/settings/api](https://www.themoviedb.org/settings/api) |
| **OMDb** (`OMDB_API_KEY`) | Optional (IMDb / Rotten Tomatoes ratings) | Free tier | [omdbapi.com/apikey.aspx](https://www.omdbapi.com/apikey.aspx) |
| **OpenSubtitles** (`OPENSUBTITLES_API_KEY`) | Optional (automatic subtitle downloads) | Free tier | [opensubtitles.com/consumers](https://www.opensubtitles.com/consumers) |
| **Discord** (`DISCORD_WEBHOOK_URL` / `DISCORD_BOT_TOKEN`) | Optional (admin notifications) | Free | [discord.com/developers/applications](https://discord.com/developers/applications) |

Missing optional keys never crash the server — those integrations simply stay disabled until configured.

---

## Using With an Existing Server Setup

- **Custom Port:** Set `PORT=3080` (or any free port) in `.env`.
- **Existing PostgreSQL:** Omit `--profile postgres`, set `PG_HOST`, `PG_PORT`, `PG_DB`, `PG_USER`, `PG_PASSWORD` in `.env`, and apply `server/scripts/schema.sql` once.
- **Reverse Proxy (Caddy / Nginx / Traefik):** Proxy to `http://127.0.0.1:${PORT}` with standard HTTP/SSE pass-through (disable buffering on `/api/tv/control/events` and `/api/tv/remote/events` for live TV control).
- **Disable Unused APIs:** Set `ENABLE_TV_API=false` or `ENABLE_MOBILE_API=false` in `.env`.

---

## Building From Source

### Server
```bash
cd server
npm ci
npm test
npm start
```

### Android TV App (`tv-app/`)
```bash
cd tv-app
cp local.properties.example local.properties   # set sdk.dir
./gradlew testDebugUnitTest
./gradlew assembleRelease -PserverUrl=http://192.168.1.100:3000
```
*(Optional: copy `keystore.properties.example` to `keystore.properties` to sign with your own release key.)*

### Mobile Monitoring App (`mobile-app/`)
```bash
cd mobile-app
cp local.properties.example local.properties   # set sdk.dir
./gradlew testDebugUnitTest
./gradlew assembleRelease -PdefaultServerUrl=http://192.168.1.100:3000
```

---

## License

MIT — see [LICENSE](LICENSE).
