# FCZCaster v2.0.1

Production-ready Android live broadcasting application for DJs, RJs, and radio hosts.

## Features

- Icecast and SHOUTcast streaming (MP3 / AAC) with saved server profiles
- Studio console: presenter photo + name, one-tap GO LIVE / END in the bottom bar
- Microphone with Studio / Voice modes, high-pass filter and smart voice ducking
- Music library with cover art, real track lengths, drag-to-reorder, playlists, Up next
- Repeat one / repeat all / shuffle, seekable player
- Guest calls (up to 5 browser guests) with per-guest mute and remove
- Auto show recording (WAV / AAC), broadcast limiter, real-time meters
- Light and Slate themes, compact layout for small phones

## Requirements

- Android 10 (API 29) or higher
- Android Studio Ladybug or newer
- JDK 17

## Build

```bash
./gradlew assembleDebug
```

## Architecture

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for diagrams, permission matrix, and risk analysis.

## Modules

| Module | Purpose |
|--------|---------|
| `app` | Application shell, service, navigation |
| `core:*` | Domain, data, audio, streaming |
| `feature:*` | Compose feature screens |

## Permissions

- `RECORD_AUDIO` — microphone and playback capture
- `READ_MEDIA_AUDIO` — music library (Android 13+)
- `POST_NOTIFICATIONS` — broadcast notification controls
- Screen capture — required for WebView audio capture (user prompt)

## Streaming

Configure host, port, mount point, and credentials in Setup › Broadcast server. Connect starts the foreground service and streams mixed audio from enabled sources.

**WebView audio capture is OFF by default** and only routes to the broadcast when explicitly enabled.
