# Security Policy

## Reporting a Vulnerability

If you discover a security vulnerability in MediaHub (server, TV app, or mobile app), please do **not** open a public GitHub issue.

Instead, report it privately via GitHub's **Security Advisories** tab ("Report a vulnerability") on this repository. Include:

- Affected component (`server/`, `tv-app/`, or `mobile-app/`)
- Steps to reproduce or proof-of-concept
- Potential impact

We will acknowledge receipt and work on a fix promptly.

## Self-Hosting Security Best Practices

- Never commit `.env`, `keystore.properties`, or `*.keystore` files.
- Keep `PG_PASSWORD` and your admin account password strong and unique.
- If exposing MediaHub outside your LAN, place it behind a reverse proxy with HTTPS (Caddy, Nginx, Traefik) or a private mesh VPN (Tailscale, WireGuard).
- Keep `ENABLE_TV_API` and `ENABLE_MOBILE_API` disabled (`false`) if you do not use those companion apps.
