# Contributing to MediaHub

Thank you for your interest in contributing to MediaHub!

## Repository Layout

- `server/` — Node.js (Express) backend + web frontend + PostgreSQL schema
- `tv-app/` — Native Android TV / Google TV app (Kotlin + Jetpack Compose)
- `mobile-app/` — Native Android server monitoring & admin app (Kotlin + Jetpack Compose)

## Development Guidelines

1. **No secrets or personal data**: Never commit `.env`, API keys, keystores, private LAN IPs, or personal hostnames.
2. **Colour scheme**: Keep the existing MediaHub dark palette (`#07080C` background, `#0F1219` surface, `#E50914` accent) consistent across all clients.
3. **Tests before PRs**:
   - Server: `cd server && npm test`
   - TV App: `cd tv-app && ./gradlew testDebugUnitTest`
   - Mobile App: `cd mobile-app && ./gradlew testDebugUnitTest`

## Pull Requests

- Fork the repository and create a feature branch from `main`.
- Keep PRs focused and include a clear summary of what changed and how it was tested.
