FROM node:22-slim

# Install ffmpeg/ffprobe for remuxing/media inspection and curl for healthchecks
RUN apt-get update \
    && apt-get install -y --no-install-recommends ffmpeg curl ca-certificates \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /app

# Install production dependencies first for optimal layer caching
COPY package*.json ./
RUN npm ci --omit=dev

# Copy application source
COPY . .

# Ensure writable runtime directories exist for non-root user
RUN mkdir -p /app/data/tmp /app/media /app/manual-subtitles /app/tmdb-exports \
    && chown -R node:node /app

USER node

EXPOSE 3000

HEALTHCHECK --interval=30s --timeout=5s --start-period=20s --retries=3 \
  CMD curl -fsS "http://127.0.0.1:${PORT:-3000}/" >/dev/null || exit 1

CMD ["node", "server.js"]
