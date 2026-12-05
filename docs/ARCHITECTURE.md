# FCZCaster Architecture Documentation

## 1. Architecture Diagram

```mermaid
graph TB
    subgraph Presentation
        UI[Jetpack Compose UI]
        VM[ViewModels]
        NAV[Navigation]
    end

    subgraph Domain
        UC[Use Cases]
        REPO_INT[Repository Interfaces]
    end

    subgraph Data
        REPO[Repository Implementations]
        DS[DataStore Preferences]
        ROOM[Room Database]
    end

    subgraph Core Services
        FGS[BroadcastForegroundService]
        MIX[AudioMixerEngine]
        STR[StreamingEngine]
        ENC[AudioEncoder]
        CAP[WebViewAudioCapture]
        MIC[MicrophoneCapture]
        MUS[MusicPlayerEngine]
    end

    UI --> VM
    VM --> UC
    UC --> REPO_INT
    REPO_INT --> REPO
    REPO --> DS
    REPO --> ROOM
    VM --> FGS
    FGS --> MIX
    MIX --> MIC
    MIX --> MUS
    MIX --> CAP
    MIX --> ENC
    ENC --> STR
```

## 2. Module Structure Diagram

```mermaid
graph LR
  APP[app]
  APP --> FD[feature:dashboard]
  APP --> FW[feature:webview]
  APP --> FM[feature:mixer]
  APP --> FMU[feature:music]
  APP --> FS[feature:settings]
  APP --> FL[feature:logs]

  FD --> CD[core:domain]
  FW --> CD
  FM --> CD
  FMU --> CD
  FS --> CD
  FL --> CD

  CD --> CDA[core:data]
  CD --> CM[core:model]
  CD --> CA[core:audio]
  CD --> CST[core:streaming]

  CDA --> CM
  CDA --> CC[core:common]
  CA --> CC
  CA --> CM
  CST --> CA
  CST --> CC
  CST --> CM
```

| Module | Responsibility |
|--------|----------------|
| `app` | Application entry, Hilt, navigation shell, foreground service host |
| `core:common` | Extensions, dispatchers, logging, result types |
| `core:model` | Domain models, enums, sealed classes |
| `core:data` | Room, DataStore, repository implementations |
| `core:domain` | Use cases, repository interfaces |
| `core:audio` | Mixer, mic capture, music engine, WebView capture, VU meters |
| `core:streaming` | Icecast/Shoutcast clients, encoders, reconnect logic |
| `feature:dashboard` | Home / broadcast dashboard |
| `feature:webview` | WebView browser + capture controls |
| `feature:mixer` | Professional mixer UI |
| `feature:music` | Music library, playlist, queue |
| `feature:settings` | Stream, audio, WebView, appearance settings |
| `feature:logs` | Log viewer |

## 3. Data Flow Diagram

```mermaid
sequenceDiagram
    participant User
    participant Dashboard
    participant ViewModel
    participant UseCase
    participant Service as BroadcastService
    participant Mixer as AudioMixerEngine
    participant Encoder
    participant Server as Icecast/Shoutcast

    User->>Dashboard: Connect + Start Broadcast
    Dashboard->>ViewModel: connectStream(config)
    ViewModel->>UseCase: StartBroadcastUseCase
    UseCase->>Service: startForeground()
    Service->>Mixer: start()
    Mixer->>Encoder: PCM frames (mixed)
    Encoder->>Server: encoded audio stream

    User->>Dashboard: Adjust mic gain
    Dashboard->>ViewModel: setMicGain(level)
    ViewModel->>Service: updateMixerLevels()
    Service->>Mixer: apply levels

    Server-->>Encoder: disconnect
    Encoder-->>Service: connection lost
    Service->>Service: auto-reconnect (if enabled)
```

## 4. Audio Routing Diagram

```mermaid
flowchart LR
    MIC[Microphone AudioRecord] --> PRE[Pre-Processing AGC/NR/EC]
    MUS[Media3 ExoPlayer PCM Tap] --> MUS_GAIN[Music Gain]
    WV[WebView AudioPlaybackCapture] --> WV_GAIN[WebView Gain]

    PRE --> MIC_GAIN[Mic Gain]
    MIC_GAIN --> MIXER[Real-Time Mixer]
    MUS_GAIN --> MIXER
    WV_GAIN --> MIXER

    MIXER --> MASTER[Master Volume + Clip Limiter]
    MASTER --> VU[VU / Peak Meters]
    MASTER --> SRC[Sample Rate Converter]
    SRC --> ENC[MP3 / AAC Encoder]
    ENC --> NET[Network Stream]
```

**Default routing policy:** WebView capture is OFF by default. When disabled, WebView audio is not connected to the mixer broadcast path (monitoring-only path optional).

## 5. Permission Matrix

| Permission | Android 10 | Android 11-12 | Android 13+ | Purpose |
|------------|------------|---------------|-------------|---------|
| `INTERNET` | Required | Required | Required | Stream to servers |
| `ACCESS_NETWORK_STATE` | Required | Required | Required | Connectivity checks |
| `RECORD_AUDIO` | Required | Required | Required | Microphone + playback capture |
| `MODIFY_AUDIO_SETTINGS` | Optional | Optional | Optional | Audio routing |
| `READ_EXTERNAL_STORAGE` | Scoped | Scoped | N/A | Legacy music scan |
| `READ_MEDIA_AUDIO` | N/A | N/A | Required | Music library |
| `FOREGROUND_SERVICE` | Required | Required | Required | Background broadcast |
| `FOREGROUND_SERVICE_MICROPHONE` | N/A | N/A | 14+ Required | Mic in background |
| `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | N/A | N/A | 14+ Required | Music in background |
| `POST_NOTIFICATIONS` | N/A | N/A | Required | Persistent controls |
| `WAKE_LOCK` | Required | Required | Required | Prevent sleep during stream |

| Feature | Permissions | Runtime Prompt |
|---------|-------------|----------------|
| Microphone broadcast | RECORD_AUDIO | Yes |
| Music playback | READ_MEDIA_AUDIO / READ_EXTERNAL_STORAGE | Yes (version-dependent) |
| WebView audio capture | RECORD_AUDIO + AudioPlaybackCapture | Yes + capability check |
| Background streaming | FGS + notifications | Yes (Android 13+) |

## 6. Risk Analysis

| Risk | Impact | Likelihood | Mitigation |
|------|--------|------------|------------|
| WebView audio not capturable on device | High | Medium | Runtime capability detection; graceful warning; other sources continue |
| Audio dropouts under CPU load | High | Medium | Dedicated audio thread, buffer tuning, priority boost |
| Battery drain | Medium | High | Efficient encoding, wake lock only while live, optimized mixer loop |
| Server disconnect | High | Medium | Auto-reconnect with exponential backoff |
| ANR from main thread I/O | High | Low | All I/O on IO dispatcher; StateFlow for UI |
| Clipping / distortion | High | Medium | Soft limiter on master bus, per-source gain staging |
| Android 14 FGS restrictions | High | Medium | Correct `foregroundServiceType` manifest + runtime checks |
| Storage permission denial | Medium | Medium | Graceful degradation; empty library state with guidance |
| Memory leaks (WebView, ExoPlayer) | High | Medium | Lifecycle-aware release in service teardown |
| OEM battery optimization kills service | High | High | User guidance to disable optimization; sticky FGS |

## 7. Streaming Flow Diagram

```mermaid
flowchart TD
    A[User taps Connect] --> B{Valid config?}
    B -->|No| C[Show validation error]
    B -->|Yes| D[Open socket / HTTP connection]
    D --> E{Protocol}
    E -->|Icecast| F[Send SOURCE / PUT headers]
    E -->|Shoutcast| G[Send password handshake]
    F --> H[Start encoder]
    G --> H
    H --> I[Start mixer pump loop]
    I --> J[Read mixed PCM]
    J --> K[Encode frame]
    K --> L[Write to server]
    L --> M{Connected?}
    M -->|Yes| J
    M -->|No| N{Auto-reconnect?}
    N -->|Yes| O[Backoff delay]
    O --> D
    N -->|No| P[State: Offline]
```

## 8. Technology Decisions

- **UI:** Jetpack Compose + Material 3 for responsive phone/tablet layouts
- **Architecture:** MVVM + Clean Architecture with unidirectional data flow
- **DI:** Hilt for service and repository injection
- **Persistence:** DataStore (preferences) + Room (playlists, tracks, logs)
- **Music:** Media3 ExoPlayer with custom audio processor for PCM tap
- **WebView:** Android WebView with cookie persistence, file upload, downloads
- **WebView capture:** AudioPlaybackCapture API targeting app UID (Android 10+)
- **Encoding:** MediaCodec AAC-LC primary; LAME MP3 via bundled encoder
- **Streaming:** Custom Icecast HTTP SOURCE and Shoutcast protocol implementations
- **Background:** Foreground service with MediaStyle notification controls

## 9. Layer Responsibilities

### Presentation (feature modules + app)
- Compose screens, ViewModels, UI state mapping
- No direct network or audio I/O

### Domain (core:domain)
- Business rules: connect, disconnect, mixer updates, playlist management
- Pure Kotlin, testable use cases

### Data (core:data)
- DataStore for settings/credentials
- Room for structured data
- Repository pattern hiding storage details

### Audio/Streaming (core:audio, core:streaming)
- Real-time audio thread management
- Protocol encoding and socket management
- Exposed via interfaces to domain layer
