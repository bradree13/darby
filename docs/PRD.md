# Darby — Product Requirements Document (PRD)

**Version:** 1.0 (Draft)  
**Date:** December 16, 2026  
**Platform:** Android (Kotlin + Jetpack Compose)  
**Backend:** Gotabot Server (`https://<host>:8443/api`)  
**Repository:** `darby`

---

## 1. Executive Summary

**Darby** is a native Android companion application for **Gotabot**. It enables a user on an Android phone—connected over local Wi-Fi/LAN or a private VPN—to interact smoothly with their Gotabot AI teams away from their desktop.

In v1, Darby focuses on two high-value mobile workflows:
1. **Team Meetings & Chat:** Select a team, open an existing meeting or start a new one, and hold clean, responsive conversations with streaming agent replies and native Android voice-to-text input.
2. **Team Task Board (Read-Only):** Inspect a team's Kanban board across all workflow stages and view ticket details on the go.

---

## 2. Target User & Context of Use

- **Primary User:** Single owner/operator running a self-hosted Gotabot server on their local network.
- **Network Context:** Phone connects to Gotabot over local Wi-Fi/LAN or via VPN (e.g., WireGuard/Tailscale) into the home/office network.
- **Primary Environment:** Mobile one-handed use (couch, walking, away from desk) where fast team switching, clear chat readability, and quick voice dictation matter most.

---

## 3. Product Goals & Non-Goals

### Goals (v1)
- Provide a fast, native Material 3 Android experience tailored to phone form factors.
- Seamlessly connect to a self-hosted Gotabot instance—including safe handling of Gotabot's self-signed TLS certificate and optional LAN authentication.
- Make starting or continuing a team meeting effortless (<= 2 taps from app launch to typing or speaking).
- Support reliable Android native speech-to-text dictation directly into the chat composer.
- Provide a clean, glanceable, read-only view of each team's Task Board across all stages with ticket detail inspection.
- Require **zero backend modifications** to Gotabot for v1 functionality.

### Non-Goals (Deferred Beyond v1)
- Creating, editing, moving, canceling, or streaming live logs for Task Board tickets (v1 board is read-only).
- Server-side Whisper STT (`/api/stt`) or Text-to-Speech voice playback (`/api/tts`) / hands-free voice mode.
- Managing Gotabot server configuration, teams, agents, skills, automations, memories, PII vault, or backups.
- Push notifications (FCM/UnifiedPush) or background WebSocket services.
- Multi-server switching profiles or multi-user accounts.
- iOS / desktop builds.

---

## 4. Core User Journeys

### Journey 1: First-Time Server Connection & Auth
1. User opens Darby for the first time and is presented with the **Connect to Gotabot** screen.
2. User enters the Gotabot server URL (e.g., `https://192.168.1.50:8443` or `https://mac-mini.local:8443`).
3. When connecting over HTTPS to Gotabot's self-signed certificate, Darby displays the certificate's SHA-256 fingerprint and host details, asking the user to explicitly trust and pin it (Trust-On-First-Use).
4. Darby checks `GET /api/auth/status`:
   - If LAN authentication is **disabled**, Darby proceeds directly into the app.
   - If LAN authentication is **enabled**, Darby lets the user authenticate with either a **Bearer API Token** (`gbt_...`, recommended for long-lived mobile access) or their **LAN Password**.
5. Credentials and server configuration are stored encrypted on-device so subsequent launches connect automatically.

### Journey 2: Team Selection & Meeting Chat
1. From the main screen, the user sees the currently selected team in the top bar (defaulting to the last-used team, or the first available team).
2. Tapping the team selector opens a clean bottom sheet listing all Gotabot teams (name, mission snippet) so the user can switch teams at any time.
3. On the **Meetings** tab, the user sees the selected team's existing meetings sorted newest-first, plus a **`+ New Meeting`** action.
4. User either taps an existing meeting or taps **`+ New Meeting`**, enters a meeting title, and immediately lands in the **Chat** screen.
5. In the Chat screen:
   - Previous messages load chronologically.
   - The user can optionally target a specific agent on the team (`All / Team` default vs specific agent chip).
   - The user types a message **or taps the microphone button** to dictate via Android native Speech-to-Text, reviews/edits the transcribed text, and taps **Send**.
   - Responses stream live over WebSocket with Markdown rendering, subtle collapsible indicators for agent reasoning and tool calls, peer consensus summaries (when present), and inline approval prompts if an agent requests command or PII security approval.

### Journey 3: Inspecting a Team's Task Board (Read-Only)
1. User taps the **Board** tab in the bottom navigation bar (scoped to the currently selected team).
2. User views a mobile-optimized stage switcher (`To Do`, `In Progress`, `Waiting for Review`, `Completed`) with ticket counts per stage and horizontal swipe navigation between stages.
3. Each ticket card displays its title, priority badge, assigned agent (if any), and hierarchy indicator (if it is a subtask or has subtasks).
4. Tapping a ticket opens a **Ticket Detail** view showing the full title, stage, priority, assignee, prompt/description, model/provider metadata, timestamps, and the agent's rendered Markdown response (if available).
5. User can pull-to-refresh to sync the latest board state from Gotabot.

---

## 5. Functional Requirements

### FR-1: Connection, TLS Security & Authentication
- **FR-1.1 Server URL Configuration:** User can enter and later update the Gotabot base URL (defaults to `https://` scheme and port `8443` hint).
- **FR-1.2 Health Verification:** Darby verifies connectivity using `GET /api/health` before completing setup.
- **FR-1.3 Self-Signed TLS Handling (TOFU):**
  - Darby must support Gotabot's self-signed X.509 certificate without disabling TLS verification globally.
  - On first connection to an untrusted certificate, Darby prompts the user with the host and SHA-256 fingerprint to confirm trust, then persists the pinned fingerprint.
  - If the server's certificate fingerprint later changes (e.g., cert regenerated), Darby blocks the connection and displays a clear warning allowing the user to review and re-trust the new fingerprint.
- **FR-1.4 Authentication Modes:**
  - Support unauthenticated mode when `lan_auth_enabled == false`.
  - Support **Bearer API Token** (`Authorization: Bearer gbt_...`) validated against `GET /api/auth/status`.
  - Support **LAN Password Login** (`POST /api/auth/login`) with session cookie persistence, and automatic prompt to re-authenticate on HTTP `401`.
- **FR-1.5 Encrypted Storage:** Server credentials (Bearer token / session cookie) must be stored encrypted using Android Keystore-backed storage.

### FR-2: Team Selection & Context
- **FR-2.1 List Teams:** Fetch teams from `GET /api/teams` and display them in a quick-access team picker (top app bar dropdown / modal bottom sheet).
- **FR-2.2 Active Team Persistence:** Remember the last-selected team across app restarts.
- **FR-2.3 Team Roster Loading:** Fetch team agents (`GET /api/teams/{id}/agents`) for the selected team to power agent name/color badges, `@agent` chat targeting, and task assignee display.
- **FR-2.4 Empty State:** Handle the case where Gotabot has no teams configured with a clear informational state and refresh option.

### FR-3: Meeting Selection & Creation
- **FR-3.1 List Meetings:** Fetch meetings for the selected team via `GET /api/meetings?team_id={teamId}` ordered newest first.
- **FR-3.2 Meeting List Metadata:** Display meeting title, creation timestamp (relative or formatted), and a visual indicator if the meeting is concluded (`concluded_at != null`).
- **FR-3.3 Create Meeting:** Provide a prominent `+ New Meeting` button/FAB that opens a dialog to enter a title (with a sensible default suggestion or validation for non-empty input), calls `POST /api/meetings`, updates the list, and navigates directly into the new meeting's chat screen.
- **FR-3.4 Pull-to-Refresh:** Allow manual refresh of the meetings list.

### FR-4: Team Chat Interface
- **FR-4.1 Message History:** Load historical messages for a meeting via `GET /api/meetings/{id}/messages`. Render each persisted exchange (`user_prompt`, `agent_response`, optional `consensus_json` votes, and `target_agent_id` badge).
- **FR-4.2 Real-Time WebSocket Messaging:** Connect to `WSS /api/meetings/ws` using the active auth credentials. Send `WsRequest` payloads (`meeting_id`, `team_id`, `prompt`, `target_agent_id`, `message_id`, `voice_mode: false`).
- **FR-4.3 Live Streaming UX:**
  - Append incoming `StreamingChunk` deltas smoothly in real time with auto-scroll (pausing auto-scroll if the user scrolls up to read earlier messages, with a "Jump to bottom" affordance).
  - Render final and streaming agent messages with Markdown support (headings, lists, bold/italic, inline code, fenced code blocks with horizontal scroll, links, tables).
- **FR-4.4 Agent Metadata & Activity Visibility:**
  - Display the responding agent's name (and accent color/initials avatar).
  - Show `ReasoningChunk` and `ToolActivity` updates in compact, collapsible status pills/cards so the chat remains uncluttered on a phone screen while preserving visibility into what the agent is doing.
  - Show `FailoverNotice` as a subtle inline info tag if model failover occurs.
  - Display `ConsensusVoteUpdate` / `ConsensusData` peer votes in a compact expandable summary chip/card below the response.
- **FR-4.5 Target Agent Selection:** Provide an optional, lightweight selector above or beside the composer allowing the user to direct a message to the whole team (default) or a specific agent in the team.
- **FR-4.6 Inline Approval Handling:**
  - If Gotabot emits `SecurityApprovalRequest` (PII tags) or `CommandApprovalRequest` (shell/tool command) during an active meeting turn, Darby must display an explicit confirmation dialog showing the requested tags/command and reason, with **Approve** and **Deny** buttons that send the corresponding approval response back over the WebSocket.
- **FR-4.7 Connection Resilience & Error States:**
  - Display clear connection status (Connected / Connecting / Reconnecting / Offline).
  - Automatically attempt WebSocket reconnection with exponential backoff when returning to foreground or recovering from transient Wi-Fi/VPN drops.
  - Display `Error` frames cleanly inline without crashing or losing the user's unsent draft.
- **FR-4.8 Concluded Meetings:** If a meeting is concluded (`concluded_at != null`), indicate it clearly in the header (allow reading history; clearly communicate whether new messages can be sent or reopen behavior per backend).

### FR-5: Voice Input (Android Native Speech-to-Text)
- **FR-5.1 Microphone Button:** Place an accessible microphone button directly in the chat composer bar.
- **FR-5.2 Runtime Permissions:** Request `android.permission.RECORD_AUDIO` gracefully when the user first taps the mic, explaining why it is needed if denied and offering a link to app settings if permanently denied.
- **FR-5.3 Live Dictation Flow:**
  - Uses Android's built-in `SpeechRecognizer` (`RecognizerIntent.ACTION_RECOGNIZE_SPEECH` with `EXTRA_PARTIAL_RESULTS = true`).
  - While listening, show a clear visual listening state (animated mic indicator / waveform pulse + "Listening..." status) and a tap-to-stop control.
  - Stream partial recognition results live into the composer text field (appending cleanly to any existing draft text rather than silently wiping it).
  - When recognition completes, leave the final transcript in the composer so the user can quickly review, edit, or tap **Send** (avoiding accidental sends from misrecognized speech).
- **FR-5.4 Error & Availability Handling:**
  - If speech recognition is unavailable on the device, hide or disable the mic button with a clear tooltip/message.
  - Handle common `SpeechRecognizer` errors (no match, speech timeout, audio error, network error) gracefully with non-intrusive feedback and clean reset to idle state.
- **FR-5.5 Lifecycle Safety:** Cancel and release the `SpeechRecognizer` cleanly when navigating away or backgrounding the app.

### FR-6: Team Task Board (Read-Only v1)
- **FR-6.1 Fetch Team Tasks:** Load all tasks for the active team via `GET /api/teams/{id}/tasks`.
- **FR-6.2 Stage-Based Views:** Organize tickets into Gotabot's four canonical stages:
  1. `To Do`
  2. `In Progress`
  3. `Waiting for Review`
  4. `Completed`
  *(Any unexpected/custom status value should be surfaced safely in an "Other" bucket rather than silently dropped.)*
- **FR-6.3 Mobile Kanban Layout:**
  - Present stages via scrollable/fixed **Stage Tabs** showing each stage name and ticket count badge, paired with a horizontally swipeable pager (`HorizontalPager`) so each stage gets full screen width for readable ticket cards.
  - Include a clean empty state per stage when a stage has 0 tickets.
- **FR-6.4 Ticket Card Content:** Each card shows:
  - Ticket title (up to 2 lines)
  - Priority chip (color-coded, e.g., High / Medium / Low)
  - Assigned agent name/initials badge (resolved from team agents, or "Unassigned")
  - Subtask / parent indicator if `parent_task_id` is set or subtasks exist
  - Last updated relative timestamp
- **FR-6.5 Ticket Detail View (Read-Only):** Tapping any ticket opens a detail screen or modal sheet displaying:
  - Title, Status stage badge, Priority badge, Assigned Agent
  - Parent / Dependency / Subtask references (tappable to jump to related ticket if present in the team)
  - Full Prompt / Description
  - Agent Response (rendered as Markdown, if present)
  - Metadata: Provider/Model used, Created & Updated timestamps
  - Clear read-only presentation (no edit/move/delete controls in v1)
- **FR-6.6 Refresh:** Pull-to-refresh on the board re-fetches tasks and updates counts and cards.

### FR-7: Settings & Diagnostics
- **FR-7.1 Connection Settings:** View/edit Gotabot server URL, authentication mode (API token / password / none), and test connection (`GET /api/health` + `GET /api/auth/status`).
- **FR-7.2 TLS Certificate Management:** View currently pinned server certificate SHA-256 fingerprint and reset/forget trusted certificate.
- **FR-7.3 Sign Out / Clear Credentials:** Allow wiping stored auth credentials and returning to the setup screen.
- **FR-7.4 App Info:** Display Darby version and connected server status.

---

## 6. Non-Functional Requirements

- **Android Compatibility:**
  - Minimum SDK: **API 26 (Android 8.0)** — broad device support, standard modern crypto & Jetpack Compose support.
  - Target / Compile SDK: **API 35 (Android 15)**.
- **Performance & Responsiveness:**
  - Cold start to interactive team/meetings view < 1.5 seconds on local Wi-Fi.
  - Smooth 60fps scrolling in chat with active streaming chunks and Markdown content.
  - Zero network I/O on the main UI thread.
- **Security & Privacy:**
  - TLS verification never globally bypassed; self-signed certificates verified via explicit user-approved SHA-256 fingerprint pinning scoped to the configured Gotabot host.
  - Auth tokens/cookies never logged in Logcat in release builds and stored encrypted at rest.
  - Cleartext `http://` disallowed by default (HTTPS required to match Gotabot's Rustls server).
- **Usability & Accessibility:**
  - Material 3 design system with full **Light and Dark theme** support (following system theme by default).
  - Edge-to-edge display with proper IME (keyboard) inset handling in the chat screen so the composer stays smoothly docked above the keyboard.
  - Minimum 48dp touch targets and `contentDescription` labels for icons (mic, send, team switcher, stage tabs).
- **Reliability:**
  - Graceful handling of VPN reconnects, Wi-Fi handoffs, server restarts, and request timeouts without losing in-progress chat drafts.

---

## 7. Acceptance Criteria Summary (v1 Definition of Done)

1. User can configure a LAN/VPN `https://<host>:8443` Gotabot URL, approve its self-signed certificate fingerprint, and authenticate (or connect without auth if LAN auth is off).
2. User can switch between all teams fetched from Gotabot.
3. User can view existing meetings for the selected team and create a new meeting.
4. User can send text messages and receive live-streamed Markdown responses over `WSS /api/meetings/ws`, see collapsible tool/reasoning activity, and respond to approval prompts if triggered.
5. User can tap the microphone button, dictate a message via Android native Speech-to-Text with live transcript feedback, edit if desired, and send it to the team.
6. User can switch to the Task Board for the selected team, swipe/tab across `To Do`, `In Progress`, `Waiting for Review`, and `Completed`, see accurate ticket counts and cards, and tap any ticket to inspect its full details read-only.
7. Debug APK builds cleanly via Gradle on macOS and installs onto an Android phone via `adb`.

---

## 8. Future Roadmap (Post-v1 Ideas)

- **v1.1 — Task Board Interactions:** Move tickets across stages, create new tickets, cancel running tasks, and watch live SSE progress (`GET /api/tasks/{id}/stream`).
- **v1.2 — Enhanced Voice:** Optional Gotabot server-side Whisper STT (`/api/stt`) toggle and TTS playback (`/api/tts`) for hands-free meetings.
- **v1.3 — Approvals & Notifications:** Dedicated Approvals inbox (`/api/approvals`) and notification feed (`/api/notifications`), plus QR-code server pairing from the Gotabot desktop UI.
- **v1.4 — Offline Polish:** Local Room cache for reading recent meeting history and task boards while disconnected from the LAN/VPN.
