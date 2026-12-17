# Darby — Technical Design & Architecture Document

**Version:** 1.0  
**Date:** December 16, 2026  
**Target Platform:** Android (Kotlin, Jetpack Compose, Material 3)  
**Min SDK:** 26 | **Target/Compile SDK:** 35

---

## 1. Architecture Overview

Darby uses a single-module (cleanly layered by package) **MVVM + Unidirectional Data Flow (UDF)** architecture built with Kotlin Coroutines, `StateFlow`, Jetpack Compose, OkHttp, Retrofit, and Kotlinx Serialization.

```mermaid
flowchart TD
    UI["Jetpack Compose UI (Material 3)<br/>Connect · Meetings · Chat · Board · Settings"]
    VM["ViewModels (StateFlow / SharedFlow)<br/>AppSessionVM · MeetingsVM · ChatVM · BoardVM"]
    Voice["VoiceController<br/>Android SpeechRecognizer Wrapper"]
    Repo["Repositories<br/>AuthRepo · TeamRepo · MeetingRepo · TaskRepo"]
    Rest["GotabotApi (Retrofit + OkHttp)<br/>REST over HTTPS"]
    WS["MeetingWebSocketClient (OkHttp WS)<br/>Streaming WSS /api/meetings/ws"]
    TLS["TofuTlsManager<br/>Scoped X509TrustManager + Pin Store"]
    Store["SecureStorage<br/>EncryptedSharedPreferences / Keystore"]
    Server["Gotabot Rust Server<br/>https://host:8443/api"]

    UI --> VM
    UI --> Voice
    Voice --> VM
    VM --> Repo
    Repo --> Rest
    Repo --> WS
    Rest --> TLS
    WS --> TLS
    Repo --> Store
    TLS --> Store
    Rest --> Server
    WS --> Server
```

### Guiding Design Principles
- **Zero Gotabot backend changes required** for v1—consume existing REST and WebSocket endpoints as-is.
- **Dynamic server base URL:** Because the Gotabot host/IP is user-configured at runtime, Retrofit/OkHttp requests resolve dynamically against the active server URL rather than a hardcoded build-time constant.
- **Fail-closed TLS with explicit TOFU:** Self-signed certificates are never blindly accepted; the app captures the leaf certificate's SHA-256 fingerprint and requires explicit user confirmation before persisting the pin.
- **Clean separation of streaming protocol & UI:** WebSocket frames are parsed into strongly-typed Kotlin sealed classes and folded into immutable Compose UI state by a pure, unit-testable reducer/accumulator.

---

## 2. Tech Stack & Core Libraries

| Layer | Technology | Rationale |
| :--- | :--- | :--- |
| **Language** | Kotlin 2.x | Standard modern Android language with coroutines & sealed classes. |
| **UI Toolkit** | Jetpack Compose (BOM) + Material 3 | Declarative UI, smooth keyboard insets (`imePadding`), `HorizontalPager` for task stages. |
| **Navigation** | Navigation Compose (type-safe routes) | Clean transitions between Connect, Main Tabs, Chat, Ticket Detail, and Settings. |
| **Async / State** | Kotlin Coroutines + `StateFlow` | Native structured concurrency for REST calls, WS streaming, and reconnection timers. |
| **Networking (REST & WS)** | OkHttp 4 + Retrofit 2 | Best-in-class custom `SSLSocketFactory` / `X509TrustManager` control and built-in WebSocket client. |
| **Serialization** | `kotlinx.serialization` (JSON) | Fast, null-safe, Kotlin-native polymorphic JSON parsing (`ignoreUnknownKeys = true` for forward compatibility with Gotabot updates). |
| **Markdown Rendering** | `multiplatform-markdown-renderer-m3` (or Markwon Compose) | Clean Material 3 rendering of headings, lists, links, and code blocks in chat and task responses. |
| **Secure Storage** | AndroidX `security-crypto` (`EncryptedSharedPreferences` / Keystore) or Tink + DataStore | Encrypted persistence for Bearer API tokens, session cookies, and pinned TLS fingerprints. |
| **Voice Input** | Android `android.speech.SpeechRecognizer` | Zero extra dependencies, on-device/Google STT with real-time partial results. |
| **DI** | Lightweight Manual `AppContainer` (or Hilt) | Simple constructor injection via an `AppContainer` keeps build times fast and tests trivial for v1; easy to migrate to Hilt later if needed. |
| **Testing** | JUnit 5/4, Coroutines Test, MockWebServer (OkHttp), Compose UI Test | High-confidence unit tests for WS state folding, TLS TOFU pinning, and ViewModels. |

---

## 3. Proposed Project & Package Structure

```text
darby/
├── docs/
│   ├── PRD.md
│   └── TECHNICAL_DESIGN.md
├── app/
│   ├── build.gradle.kts
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   └── java/com/skullcreak/darby/
│       │       ├── DarbyApp.kt
│       │       ├── MainActivity.kt
│       │       ├── di/
│       │       │   └── AppContainer.kt
│       │       ├── data/
│       │       │   ├── local/
│       │       │   │   └── SecurePreferences.kt
│       │       │   ├── network/
│       │       │   │   ├── GotabotApi.kt
│       │       │   │   ├── DynamicBaseUrlInterceptor.kt
│       │       │   │   ├── AuthInterceptor.kt
│       │       │   │   ├── TofuTlsManager.kt
│       │       │   │   └── MeetingWebSocketClient.kt
│       │       │   ├── model/
│       │       │   │   ├── AuthModels.kt
│       │       │   │   ├── TeamModels.kt
│       │       │   │   ├── MeetingModels.kt
│       │       │   │   ├── WsModels.kt
│       │       │   │   └── TaskModels.kt
│       │       │   └── repository/
│       │       │       ├── SessionRepository.kt
│       │       │       ├── TeamRepository.kt
│       │       │       ├── MeetingRepository.kt
│       │       │       └── TaskRepository.kt
│       │       ├── voice/
│       │       │   └── AndroidSpeechToTextController.kt
│       │       └── ui/
│       │           ├── theme/
│       │           │   ├── Theme.kt
│       │           │   ├── Color.kt
│       │           │   └── Type.kt
│       │           ├── navigation/
│       │           │   └── DarbyNavHost.kt
│       │           ├── connect/
│       │           │   ├── ConnectScreen.kt
│       │           │   └── ConnectViewModel.kt
│       │           ├── main/
│       │           │   ├── MainShellScreen.kt
│       │           │   └── TeamSwitcherSheet.kt
│       │           ├── meetings/
│       │           │   ├── MeetingsListScreen.kt
│       │           │   ├── NewMeetingDialog.kt
│       │           │   └── MeetingsViewModel.kt
│       │           ├── chat/
│       │           │   ├── MeetingChatScreen.kt
│       │           │   ├── ChatViewModel.kt
│       │           │   ├── ChatStreamReducer.kt
│       │           │   └── components/
│       │           │       ├── MessageBubble.kt
│       │           │       ├── ToolActivityPill.kt
│       │           │       ├── ConsensusCard.kt
│       │           │       ├── ApprovalDialog.kt
│       │           │       └── ChatComposer.kt
│       │           ├── board/
│       │           │   ├── TaskBoardScreen.kt
│       │           │   ├── TaskDetailSheet.kt
│       │           │   └── TaskBoardViewModel.kt
│       │           └── settings/
│       │               ├── SettingsScreen.kt
│       │               └── SettingsViewModel.kt
│       └── test/
│           └── java/com/skullcreak/darby/
│               ├── data/network/TofuTlsManagerTest.kt
│               ├── data/model/WsModelsSerializationTest.kt
│               └── ui/chat/ChatStreamReducerTest.kt
├── build.gradle.kts
├── settings.gradle.kts
└── gradle/
    └── libs.versions.toml
```

---

## 4. Gotabot Backend API & WebSocket Contracts

All endpoints below are verified against the sibling `gotabot` backend (`src/api.rs`, `src/auth.rs`, `src/models.rs`, and `src/meeting_ws.rs`).

### 4.1 REST Endpoints

| Endpoint | Method | Purpose | Request / Query | Response Model |
| :--- | :--- | :--- | :--- | :--- |
| `/api/health` | `GET` | Connectivity check (exempt from auth) | — | `200 OK` |
| `/api/auth/status` | `GET` | Check whether LAN auth is enabled and if current credentials are valid | — | `{ enabled, has_password, authenticated }` |
| `/api/auth/login` | `POST` | Password login (returns `Set-Cookie: gotabot_session=...`) | `{ "password": "..." }` | `200 OK` + session cookie |
| `/api/auth/logout` | `POST` | Invalidate session cookie | — | `200 OK` |
| `/api/teams` | `GET` | List all teams | — | `List<TeamDto>` |
| `/api/teams/{id}/agents` | `GET` | List agents assigned to a team | Path `id` | `List<AgentDto>` |
| `/api/meetings` | `GET` | List meetings for a team (newest first) | Query `team_id` | `List<MeetingDto>` |
| `/api/meetings` | `POST` | Create a new meeting | `{ "team_id": "...", "title": "..." }` | `201 Created` -> `MeetingDto` |
| `/api/meetings/{id}/messages` | `GET` | Load persisted chat history for a meeting | Path `id` | `List<MeetingMessageDto>` |
| `/api/teams/{id}/tasks` | `GET` | List all tasks for a team (read-only board) | Path `id` | `List<TaskDto>` |

### 4.2 Core Data Models (Kotlin DTOs)

All DTOs are configured with `Json { ignoreUnknownKeys = true; isLenient = true }` so backend additions never break the mobile app.

- **`TeamDto`:** `id`, `name`, `mission`, `logo_svg?`, `created_at?`, `updated_at?`
- **`AgentDto`:** `id`, `name`, `job_title`, `personality`, `avatar_svg?`, `avatar_bg_color?`, `theme_color?`
- **`MeetingDto`:** `id`, `team_id`, `title`, `created_at?`, `concluded_at?`
- **`MeetingMessageDto`:** `id`, `meeting_id`, `target_agent_id?`, `user_prompt`, `agent_response`, `consensus_json?`, `failover_json?`, `created_at?`
- **`TaskDto`:** `id`, `team_id`, `assigned_agent_id?`, `parent_task_id?`, `depends_on_task_id?`, `okr_id?`, `key_result_id?`, `title`, `prompt`, `priority`, `status`, `provider?`, `model?`, `agent_response?`, `created_at?`, `updated_at?`

Canonical Task Board stages (matching Gotabot's Kanban board):
1. `"To Do"`
2. `"In Progress"`
3. `"Waiting for Review"`
4. `"Completed"`

### 4.3 Meeting WebSocket Protocol (`WSS /api/meetings/ws`)

#### Client -> Server (`ClientMessage`)
1. **Chat Prompt (`WsRequest`):**
   ```json
   {
     "meeting_id": "uuid",
     "team_id": "uuid",
     "prompt": "What are our top priorities today?",
     "voice_mode": false,
     "target_agent_id": null,
     "message_id": "client-generated-uuid"
   }
   ```
2. **Command Approval Response (`CommandApprovalResponse`):**
   ```json
   { "request_id": "uuid", "approved": true }
   ```
3. **Security (PII) Approval Response (`SecurityApprovalResponse`):**
   ```json
   { "approved": true, "original_request": { ... } }
   ```

#### Server -> Client (`WsResponse`, tagged via `"type"`)
- `StreamingChunk`: `{ chunk, agent_id?, agent_name?, meeting_id?, message_id? }`
- `ReasoningChunk`: `{ chunk, agent_id?, agent_name?, meeting_id?, message_id? }`
- `ToolActivity`: `{ agent_id?, agent_name?, tool_name, status, detail?, is_peer, meeting_id?, message_id? }`
- `FailoverNotice`: `{ agent_id?, agent_name?, from_provider, from_model, to_provider, to_model, reason, error_summary, is_peer, meeting_id?, message_id? }`
- `FinalResponse`: `{ text, agent_id?, conversation_id?, meeting_id?, message_id?, provider?, model?, failover_events }`
- `ConsensusVoteUpdate`: `{ meeting_id?, message_id?, vote: ConsensusVote }`
- `ConsensusData`: `{ meeting_id?, message_id?, votes: List<ConsensusVote> }`
- `SecurityApprovalRequest`: `{ pii_tags: List<String>, original_request: WsRequest }`
- `CommandApprovalRequest`: `{ request_id, agent_name, command, reason }`
- `Error`: `{ message, meeting_id?, message_id? }`

---

## 5. Networking, Self-Signed TLS & Authentication Design

### 5.1 Trust-On-First-Use (TOFU) TLS Pinning
Gotabot generates a self-signed certificate (`certs/cert.pem`) with SANs for `localhost`, `127.0.0.1`, and the host's LAN IP. To connect securely over Wi-Fi/LAN or VPN without disabling TLS validation:

1. **System Trust First:** `TofuTlsManager` first delegates certificate validation to Android's default system `X509TrustManager`. If the user fronts Gotabot with a real certificate (e.g., Tailscale HTTPS / Let's Encrypt), it passes automatically with no prompt.
2. **Pinned Fingerprint Check:** If system trust throws `CertificateException`, `TofuTlsManager` computes the SHA-256 fingerprint of the server's leaf certificate (`chain[0].encoded`):
   - If the stored pinned fingerprint for the configured host **matches**, the handshake succeeds.
   - If **no pin** exists yet, it throws a custom `UntrustedCertificateException(host, sha256Fingerprint, subject, validUntil)` caught by `ConnectViewModel`, which presents an explicit **"Trust this Gotabot server?"** confirmation dialog displaying the fingerprint.
   - If a pin exists and **does not match**, it throws `CertificateChangedException(host, expectedFingerprint, actualFingerprint)` and displays a high-visibility warning dialog so the user must explicitly approve re-pinning (e.g., after regenerating certs on the Gotabot machine).
3. **Scoped Hostname Verification:** The custom `HostnameVerifier` delegates to OkHttp's default verifier first; if the connection is using an explicitly pinned leaf certificate for the user's configured Gotabot host/IP (e.g., accessed over a VPN IP not listed in the original cert SAN), it allows the pinned host match only when the exact leaf certificate fingerprint matches the saved pin.

### 5.2 Authentication Flow
- **Preferred Mode (Bearer Token):** User pastes a Gotabot API token (`gbt_...`) generated from Gotabot Settings. `AuthInterceptor` injects `Authorization: Bearer <token>` on every REST request and on the OkHttp WebSocket upgrade request.
- **Alternative Mode (LAN Password):** User enters their Gotabot LAN password. `POST /api/auth/login` sets `gotabot_session`, which a persistent `SecureCookieJar` stores encrypted and sends on subsequent REST + WS requests.
- **Unauthenticated Mode:** If `GET /api/auth/status` reports `enabled = false`, no auth header is needed.
- **Session Expiry Handling:** Any `401 Unauthorized` response emits a session-expired event so the user is cleanly prompted to re-authenticate without losing their server URL.

---

## 6. Real-Time Chat State Machine

`ChatStreamReducer` is a pure Kotlin reducer managing `ChatUiState`:

```kotlin
data class ChatUiState(
    val meeting: MeetingDto? = null,
    val teamAgents: List<AgentDto> = emptyList(),
    val selectedTargetAgentId: String? = null,
    val turns: List<ChatTurnUiModel> = emptyList(),
    val wsStatus: WsConnectionStatus = WsConnectionStatus.Disconnected,
    val draftText: String = "",
    val voiceState: VoiceInputState = VoiceInputState.Idle,
    val pendingCommandApproval: CommandApprovalRequest? = null,
    val pendingSecurityApproval: SecurityApprovalRequest? = null,
    val errorBanner: String? = null
)
```

### Turn Lifecycle
1. **History Hydration:** `GET /api/meetings/{id}/messages` maps each `MeetingMessageDto` into a completed `ChatTurnUiModel` (parsing `consensus_json` and `failover_json` safely if non-null).
2. **Sending a Prompt:**
   - Generate a client `message_id = UUID.randomUUID().toString()`.
   - Optimistically append an in-flight `ChatTurnUiModel(id = message_id, userPrompt = text, isStreaming = true)`.
   - Send `WsRequest` over the active WebSocket.
3. **Folding Incoming Frames:**
   - Match frames to the active turn by `message_id` (falling back to the latest in-flight turn for the current `meeting_id`).
   - `StreamingChunk` -> append `chunk` to `streamingText`, capture `agentName`/`agentId`.
   - `ReasoningChunk` -> append `chunk` to `reasoningText` (rendered collapsed by default in a "Thinking" chip).
   - `ToolActivity` -> upsert tool item in `toolActivities` list by `(tool_name, agent_id)` so running tools transition cleanly to done.
   - `ConsensusVoteUpdate` / `ConsensusData` -> update peer consensus votes list.
   - `FinalResponse` -> replace text with final `text`, set `isStreaming = false`, attach provider/model and failover metadata.
   - `SecurityApprovalRequest` / `CommandApprovalRequest` -> populate modal dialog state; user action sends response frame and clears dialog.
   - `Error` -> mark active turn failed with error message and clear `isStreaming`.
4. **WebSocket Reconnect Policy:**
   - OkHttp `pingInterval(20, TimeUnit.SECONDS)` keeps NAT/VPN sockets alive.
   - On unexpected disconnect while the Chat screen is active, reconnect with exponential backoff (`1s -> 2s -> 4s -> 8s -> max 15s`) and refresh message history if a turn was in-flight during disconnect.

---

## 7. Voice Input Pipeline Design (Android Native STT)

`AndroidSpeechToTextController` wraps `android.speech.SpeechRecognizer`:

- **Permissions:** Manifest declares `<uses-permission android:name="android.permission.RECORD_AUDIO" />`. At runtime, `ActivityResultContracts.RequestPermission` handles permission requests prior to starting recognition.
- **State Machine:**
  - `Idle` -> User taps mic -> check availability & permission -> `Listening(partialText = "")`
  - `onPartialResults` -> emits live `partialText`; `ChatViewModel` renders `draftPrefix + partialText` live in the composer so the user sees words appear immediately.
  - `onResults` -> commits final recognized text into `draftText` (preserving any prior text separated by a space) and transitions back to `Idle`.
  - `onError` -> maps Android `SpeechRecognizer.ERROR_*` codes to friendly, brief Snackbar/inline hints (e.g., "Didn't catch that—try again") and returns to `Idle` without erasing existing draft text.
  - User tap while `Listening` -> calls `stopListening()` to finalize speech immediately.
- **Lifecycle:** Bound to the Chat screen's `DisposableEffect` / `LifecycleEventObserver` so `destroy()` is always called on `ON_STOP` or screen disposal.

---

## 8. UI Screens & Navigation

### Navigation Graph
- `ConnectRoute` (initial route if no server URL is saved or session requires setup)
- `MainShellRoute` (bottom navigation scaffold with shared **Top Bar Team Switcher** + Settings icon)
  - Tab 1: `MeetingsTab` (list of team meetings + `+ New Meeting` FAB)
  - Tab 2: `BoardTab` (swipeable 4-stage read-only Task Board)
- `MeetingChatRoute(teamId, meetingId)` (full-screen chat experience with bottom bar hidden, IME-aware composer)
- `SettingsRoute` (connection config, TLS pin info, sign out)

### Screen Highlights
- **Top Bar (Main Shell):** Displays active Team Name with chevron (opens `TeamSwitcherSheet`), small green/amber/red connectivity dot, and Settings gear icon.
- **Meeting Chat Screen:**
  - Top bar: Back arrow, Meeting title, team/WS connection subtitle, optional target-agent filter chip.
  - Message list: User bubbles right-aligned; Agent responses full-width or clean left-aligned cards with agent avatar/initials, Markdown rendering, collapsible "Reasoning & Tools" pill, and collapsible "Consensus" pill.
  - Composer: Multiline `OutlinedTextField`, prominent **Mic** icon button (morphing to pulsing red Stop button while listening), and **Send** icon button.
- **Task Board Screen (Read-Only):**
  - Top `ScrollableTabRow` / `TabRow`: `To Do (N)`, `In Progress (N)`, `Review (N)`, `Completed (N)`.
  - `HorizontalPager` synced with tab selection, each page containing a `PullToRefreshBox` + `LazyColumn` of ticket cards.
  - Tapping a ticket opens `TaskDetailSheet` (large modal bottom sheet with scrollable Markdown agent response and metadata chips).

---

## 9. Local Development, Testing & Sideloading Plan

### Toolchain Setup (macOS)
1. Install Android command-line tools (`sdkmanager`) and required SDK packages (`platforms;android-35`, `build-tools;35.0.0`) + Gradle Wrapper (`./gradlew`).
2. Verify existing `adb` (`/Users/brad/.local/bin/adb`) detects the target Android device over USB or Wireless Debugging.

### Testing Strategy
1. **Unit Tests (`./gradlew testDebugUnitTest`):**
   - `WsModelsSerializationTest`: Verify serialization/deserialization against real JSON fixtures matching Gotabot's Rust serde output.
   - `ChatStreamReducerTest`: Verify streaming chunks, tool updates, reasoning collapse, consensus votes, approvals, and error recovery.
   - `TofuTlsManagerTest`: Verify system-trusted pass-through, first-connect untrusted exception, matching-pin approval, and changed-pin rejection.
   - `TaskBoardGroupingTest`: Verify grouping across all 4 stages + fallback bucket and subtask counting.
2. **Build & Device Verification:**
   - `./gradlew assembleDebug`
   - `adb install -r app/build/outputs/apk/debug/app-debug.apk`
   - Smoke test against live local Gotabot server (`https://<lan-ip>:8443`).

### Phased Implementation Plan (Post-Approval)
1. **Phase 1 — Foundation:** Gradle/Android project scaffold, Material 3 theme, `SecurePreferences`, `TofuTlsManager`, `GotabotApi`, and `ConnectScreen`.
2. **Phase 2 — Teams & Meetings:** `MainShellScreen`, `TeamSwitcherSheet`, `MeetingsListScreen`, and `NewMeetingDialog`.
3. **Phase 3 — Live Chat & Voice:** `MeetingWebSocketClient`, `ChatStreamReducer`, `MeetingChatScreen` (Markdown, tool/reasoning pills, approval dialogs), and `AndroidSpeechToTextController`.
4. **Phase 4 — Task Board & Settings:** Read-only `TaskBoardScreen` (4-stage pager + `TaskDetailSheet`), `SettingsScreen`, unit tests, and APK build/install.
