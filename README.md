# FCZCaster v2.2.0

Production-ready Android live broadcasting application for DJs, RJs, and radio hosts.

## Features

- Icecast and SHOUTcast streaming (MP3 / AAC) with saved server profiles
- Studio console: presenter photo + name, one-tap GO LIVE / END in the bottom bar
- Microphone with Studio / Voice modes, high-pass filter and smart voice ducking
- Music library with cover art, real track lengths, drag-to-reorder, playlists, Up next
- Repeat one / repeat all / shuffle, seekable player
- Guest calls (up to 5 browser guests) with per-guest mute and remove
- Auto show recording (MP3 / AAC / WAV), broadcast limiter, real-time meters
- Ice blue, Sand, Lilac and Slate themes, 3D page turns and live sound graphics (can be switched off)

## Requirements

- Android 10 (API 29) or higher
- Android Studio Ladybug or newer (for its JDK and the Android SDK)
- JDK 17

## Build

On Windows, double-click one of these (they build the folder they are in):

- `FCZ_Quick_Build_Install.bat` — debug build, installed on the connected phone
- `FCZ_Screenshots.bat` — debug build, then photographs every page into `screenshots\` and logs crashes
- `FCZ_Build_PlayStore_Release.bat` — signed bundle + APK (needs `keystore.properties`)

Or from a terminal: `gradlew.bat assembleDebug`

## Architecture

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for diagrams, permission matrix, and risk analysis.

## Modules

| Module | Purpose |
|--------|---------|
| `app` | Application shell, service, navigation |
| `core:*` | Domain, data, audio, streaming |
| `feature:*` | Compose feature screens |

## Permissions

- `RECORD_AUDIO` — microphone
- `READ_MEDIA_AUDIO` — music library (Android 13+)
- `POST_NOTIFICATIONS` — broadcast notification controls

## Streaming

Configure host, port, mount point, and credentials in Setup › Broadcast server. Connect starts the foreground service and streams mixed audio from enabled sources.
