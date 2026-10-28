# Aura — On-Device Voice Assistant & Local LLM Hub

Aura (`com.aura.assistant`) is a privacy-first, 100% on-device Android digital assistant and conversational AI hub that pairs a Siri-style voice overlay with local Speech-to-Text (**Whistle**), deterministic tool-calling (**Needle 3**), and open-ended GGUF chat (**llama.cpp**), backed by an integrated Hugging Face Model Hub.

---

### User Review & Critical Decisions

> [!IMPORTANT]
> Review the confirmed product and architectural decisions below before execution begins across Milestones M1 through M6.

- **Confirmed Decision 1 — One-Tap Starter Pack**: First launch features a single-tap **Starter Pack** (~46 MB total) that downloads the default ungated `needle3.cact` (~29 MB action/tool model) and `whistle.cact` (~17 MB speech-to-text model) from `Cactus-Compute/needle3` and `Cactus-Compute/whistle` so voice transcription and all 17 device actions work out of the box within seconds.
- **Confirmed Decision 2 — Curated GGUF Tiers by Device RAM**: The Hugging Face Hub's "Recommended for your phone" section dynamically inspects `ActivityManager.MemoryInfo` (`totalMem` and `availMem`) and surfaces curated GGUF models across **Qwen 2.5 / Qwen 3**, **Llama 3.2 (1B / 3B)**, and **Gemma 2 / Gemma 3**, badged with **Fits**, **Tight**, or **Too Big**.
- **Confirmed Decision 3 — Strict Milestone Scope (M1–M6)**: Execution focuses strictly on delivering production-grade implementations of Milestones **M1 through M6** (Core UI & Room, `llama.cpp` JNI engine, Hugging Face Hub & resumable downloads, Needle 3 + Whistle JNI engine & 17 device tools + Action Playground, `VoiceInteractionService` + Siri-style AGSL overlay + confidence router + TTS, and tests/CI/documentation) before any stretch goals.

> [!NOTE]
> **Power Button Long-Press & OEM Entry Points**: Android restricts raw hardware power-button interception to the active `ROLE_ASSISTANT` holder via `VoiceInteractionService`. Aura implements the full system assistant stack (`VoiceInteractionService`, `VoiceInteractionSessionService`, `VoiceInteractionSession`, `RecognitionService`, and `ACTION_ASSIST`), guided onboarding via `RoleManager`, and fallback triggers (Quick Settings Tile, Home Screen Widget, Launcher Shortcut, and in-app Mic) for OEMs with custom side-key mappings.

---

### 1. Overview & Core Concept

- **What It Does**:
  - **Instant Voice Overlay**: Long-pressing the power button (or tapping the Quick Settings tile / widget) invokes a translucent, edge-glowing overlay over any screen.
  - **Unified Fast-Path Audio-to-Action**: Captures 16 kHz mono PCM audio via `AudioRecord` with energy-based Voice Activity Detection (VAD, ~1 s silence endpointing, 15 s cap) and feeds it into the shared Cactus native engine (`Whistle` + `Needle 3`) to return both the transcript and grammar-constrained tool calls with a calibrated confidence score in a single pass.
  - **Confidence-Driven Router**: Evaluates Needle's confidence score and tool risk level:
    - *High confidence + low-risk tool*: Executes immediately and confirms via voice (TTS) and an interactive action card.
    - *Medium confidence OR high-risk tool (`call_contact`, `send_sms`, destructive actions)*: Prompts for on-screen tap or voice ("yes") confirmation before acting.
    - *Empty tool list (`[]`) or low confidence*: Routes the transcript to the loaded GGUF chat model via `llama.cpp`, streaming tokens to the UI and speaking sentences via `TextToSpeech` as they complete (or offering a one-tap model download if no chat model is installed).
- **Target Audience / Persona**: Privacy-conscious Android users and AI enthusiasts who want instant hands-free device control and local LLM chat with zero cloud telemetry.
- **Key Value**: Sub-second device automation (~46 MB total footprint for speech + 17 tools) combined with open-weights GGUF chat models, complete offline capability after model download, and transparent latency/confidence inspection via the built-in Action Playground.

---

### 2. User Experience & Visual Design

- **Key User Flows**:
  1. **First-Launch & Assistant Onboarding**:
     - Welcomes the user with the **One-Tap Starter Pack** card (`needle3.cact` + `whistle.cact` with live progress, SHA-256 verification, and storage check).
     - Guides the user through **"Make Aura Your Assistant"**: checks `RoleManager.isRoleHeld(RoleManager.ROLE_ASSISTANT)`, deep-links to `Settings.ACTION_VOICE_INPUT_SETTINGS`, provides expandable Pixel & Samsung side-key instructions, clearly notes that replacing Gemini/Bixby is reversible, and automatically re-verifies status on `ON_RESUME`.
  2. **Hands-Free Voice Overlay Flow**:
     - Triggering Aura fires a crisp haptic pulse + soft audio cue and displays the translucent overlay in `< 300 ms`.
     - As the user speaks, the multicolor edge glow and central waveform orb pulse with real-time mic RMS amplitude.
     - Upon endpointing, the orb morphs into a swirling "thinking" state, then transitions to either an **Executed / Confirmation Action Card** (with tool icon, parsed arguments, confidence badge, and Undo / Run Again buttons) or a **Streaming Answer Card** with sentence-by-sentence TTS playback, a follow-up listening toggle, and an **"Open in Chat"** action.
  3. **Main Chat & Conversation Drawer**:
     - Material 3 chat workspace featuring a top model-picker chip, empty-state suggestion chips, live-streaming Markdown with syntax-highlighted code blocks (and one-tap Copy), collapsible `<think>` reasoning blocks, inline tool execution cards, message actions (Stop, Regenerate, Edit, Copy, Share), and a slide-out Room-backed conversation drawer with full-text search, rename, pin, and delete.
  4. **Hugging Face Model Hub & Library**:
     - Two dedicated browse/search tabs: **Action & Speech** (`.cact`, `cactus-needle` tag, Starter Pack, and community fine-tunes) and **Chat Models** (GGUF filter, sorted by downloads, plus curated RAM-matched tiers across Qwen, Llama, and Gemma).
     - Repository detail sheet displaying individual file sizes, quantization tags, RAM-fit badges (`Fits` / `Tight` / `Too Big`), direct URL paste, local SAF file import, OAuth 2.0 + PKCE sign-in (with Personal Access Token fallback and gated-repo 401/403 license acceptance deep-links), and a **Library** manager that reads GGUF header metadata (architecture, context length, quantization, embedded chat template) and assigns active slot defaults.
  5. **Action Playground & Settings**:
     - Dedicated diagnostic studio where users can type or speak a command and inspect the exact transcript, raw JSON tool calls, calibrated confidence score, router decision (`ACT` / `CONFIRM` / `FALLBACK_CHAT`), and per-stage latency breakdown (`STT ms` / `Needle ms` / `Execution ms` / `LLM t/s`).
     - Granular settings for enabling/disabling each of the 17 tools, tuning LLM sampling/performance parameters (temperature, top-p, top-k, min-p, repeat penalty, max tokens, context size, CPU threads, experimental GPU toggle), Wi-Fi-only downloads, and a one-tap **Wipe All Data** privacy reset.

- **Visual Identity & Theme**:
  - **Aesthetic Direction**: *Luminous Obsidian & Prismatic Intelligence* — deep, high-contrast surfaces paired with iridescent cyan, violet, and coral accents that evoke a responsive, living audio waveform without visual clutter.
  - **Color Palette & Mood**:
    - `--background`: Deep Obsidian (`#0B0D13` dark) / Crisp Alabaster (`#F7F9FC` light), with Material You dynamic color support.
    - `--surface` / `--surface-container`: Layered slate surfaces (`#131722` / `#1C2230`) with subtle 1 dp specular borders for cards and tool chips.
    - `--primary`: Electric Cyan-Indigo (`#5CE1E6` dark / `#006874` light).
    - `--secondary`: Iridescent Violet (`#B388FF` dark / `#6200EE` light).
    - `--accent` / Edge Glow Gradient: 4-stop flowing spectrum (`#00E5FF` → `#7C4DFF` → `#FF4081` → `#00E676`).
  - **Typography & Hierarchy**:
    - Bundled locally via `font-util`: **Plus Jakarta Sans** (or **Space Grotesk**) for expressive headers and overlay prompts, **Inter** for high-legibility chat bubbles, and **JetBrains Mono** for code blocks, GGUF metadata, JSON tool payloads, and latency telemetry.
  - **Interactive Feedback & Motion**:
    - **Siri-Style Overlay Shader**: Uses `RuntimeShader` (AGSL on Android 13 / API 33+) with a smooth multi-stop `Canvas` sweep/radial gradient fallback on API 29–32, combined with `RenderEffect.createBlurEffect` (API 31+) backdrop scrim, running at 60–120 fps and honoring system `ANIMATOR_DURATION_SCALE` (reduced motion).

---

### 3. Key Product Decisions & Trade-Offs

- **Decision 1 — Dual Isolated Native Libraries (`libaura_needle.so` and `libaura_llama.so`)**
  - *Chosen Approach*: Compile the Cactus Needle/Whistle runtime (`libneedle.a` + JNI bridge) and `llama.cpp` (`ggml` + `llama` + JNI bridge) into two separate shared libraries with `-Wl,-z,max-page-size=16384` for 16 KB page alignment on `arm64-v8a`.
  - *Why*: Prevents symbol collisions between `libneedle.a` and `ggml`/`llama.cpp`, isolates memory lifecycles, and satisfies Android 15+ 16 KB page-size alignment requirements.
  - *Alternatives Considered*: Linking everything into a single monolithic `.so`, which risks symbol clashes and makes independent unloading harder.

- **Decision 2 — Single-Thread Executor Serialization for Needle + Whistle vs. Flow Streaming for `llama.cpp`**
  - *Chosen Approach*: Because `needle.h` maintains a process-global model and conversation state (`needle_init`, `needle_complete`, `needle_embed`, `needle_last_error`), all Needle/Whistle JNI calls are strictly serialized on a dedicated single-thread coroutine dispatcher (`Executors.newSingleThreadExecutor().asCoroutineDispatcher()`). Furthermore, Needle + Whistle remain warm-loaded in `AuraInferenceService` (`~46 MB`), whereas the multi-hundred-MB or multi-GB GGUF model is lazy-loaded on demand and unloaded on idle timeout or `onTrimMemory`.
  - *Why*: Guarantees thread safety for Needle's C state while keeping the power-button overlay warm (`< 300 ms` launch) and preserving device RAM when chat is idle.

- **Decision 3 — Compact Tool Schemas (> 5 Tools) & Calibrated Confidence Routing**
  - *Chosen Approach*: Register all 17 enabled device tools with concise, natural-language names and compact JSON schemas so Needle's contrastive tool retrieval activates (> 5 tools threshold) without bloating the context window, and gate execution through a 3-tier router (`High Confidence ≥ 0.78 & Low Risk → Auto-Execute`, `Medium Confidence 0.45–0.77 or High Risk → Interactive Confirm`, `< 0.45 or [] → Chat LLM Fallback`).
  - *Why*: Follows Cactus Compute's tool-design and confidence-calibration guidelines to eliminate false-positive tool executions while keeping everyday actions ("turn on flashlight", "set timer for 5 minutes") instantaneous.

- **Decision 4 — OAuth 2.0 + PKCE with Personal Access Token Fallback**
  - *Chosen Approach*: Support Hugging Face OAuth 2.0 Authorization Code Flow with PKCE (`S256`) via Custom Tabs and custom redirect scheme (`com.aura.assistant://oauth/callback`), paired with a direct Personal Access Token (`hf_...`) entry option and deep-link to `huggingface.co/settings/tokens`, stored in `EncryptedSharedPreferences` / Android Keystore.
  - *Why*: Works seamlessly out of the box whether the user signs in interactively or pastes a token directly without registering a custom OAuth client ID.

---

### 4. Technical Architecture & Data Strategy *(Technical Reference)*

#### Architecture & Component Diagram

```
┌───────────────────────────────────────────────────────────────────────────────────┐
│                              ENTRY POINTS & TRIGGERS                              │
│  ┌─────────────────────────┐  ┌──────────────────────┐  ┌──────────────────────┐  │
│  │ Power Button Long-Press │  │  Quick Settings Tile │  │  Main Activity UI    │  │
│  │ VoiceInteractionService │  │  Home Widget / Short │  │  Chat / Playground   │  │
│  └────────────┬────────────┘  └──────────┬───────────┘  └──────────┬───────────┘  │
└───────────────┼──────────────────────────┼─────────────────────────┼──────────────┘
                │                          │                         │
                ▼                          ▼                         ▼
┌───────────────────────────────────────────────────────────────────────────────────┐
│                        PRESENTATION LAYER (JETPACK COMPOSE)                       │
│  ┌────────────────────────────────────┐  ┌─────────────────────────────────────┐  │
│  │       Siri-Style Voice Overlay     │  │         Main App Workspace          │  │
│  │ • AGSL RuntimeShader / Canvas Glow │  │ • Chat Screen (Markdown, <think>,   │  │
│  │ • AudioRecord 16kHz + Energy VAD   │  │   Code Copy, Action Cards, Drawer)  │  │
│  │ • Confirm / Action / Stream Card   │  │ • HF Model Hub & Library Manager    │  │
│  │ • Sentence-by-Sentence TTS Speaker │  │ • Action Playground & Settings      │  │
│  └─────────────────┬──────────────────┘  └──────────────────┬──────────────────┘  │
└────────────────────┼────────────────────────────────────────┼─────────────────────┘
                     │                                        │
                     └───────────────────┬────────────────────┘
                                         ▼
┌───────────────────────────────────────────────────────────────────────────────────┐
│                    SHARED DOMAIN & ORCHESTRATION SERVICE LAYER                    │
│  ┌─────────────────────────────────────────────────────────────────────────────┐  │
│  │                         AuraInferenceCoordinator                            │  │
│  │  ┌────────────────────┐   ┌─────────────────────┐   ┌────────────────────┐  │  │
│  │  │  SttEngine +       │   │  ConfidenceRouter   │   │  ChatEngine        │  │  │
│  │  │  ActionEngine      │──▶│  • Act (≥0.78, Safe)│──▶│  • Token Flow      │  │  │
│  │  │  (Single-Thread    │   │  • Confirm (Risky/  │   │  • Chat Template   │  │  │
│  │  │   Serialized Pool) │   │    Med Confidence)  │   │  • Context Trim    │  │  │
│  │  └─────────┬──────────┘   │  • Fallback (<0.45) │   │  • Thermal Throttle│  │  │
│  │            │              └──────────┬──────────┘   └─────────┬──────────┘  │  │
│  └────────────┼─────────────────────────┼────────────────────────┼─────────────┘  │
│               │                         ▼                        │                │
│               │            ┌─────────────────────────┐           │                │
│               │            │   ToolRegistry (17x)    │           │                │
│               │            │ • Alarm, Timer, Cal,    │           │                │
│               │            │   Flash, Vol, DND, App, │           │                │
│               │            │   Call, SMS, Nav, Web,  │           │                │
│               │            │   Media, Note, Bat, etc.│           │                │
│               │            └─────────────────────────┘           │                │
└───────────────┼──────────────────────────────────────────────────┼────────────────┘
                ▼                                                  ▼
┌───────────────────────────────────────┐  ┌────────────────────────────────────────┐
│       NATIVE JNI: libaura_needle.so   │  │       NATIVE JNI: libaura_llama.so     │
│ • Prebuilt libneedle.a + needle.h     │  │ • llama.cpp (ggml + llama arm64-v8a)   │
│ • needle_init / needle_complete       │  │ • GGUF Header Parser (arch/ctx/quant)  │
│ • needle_embed / needle_last_error    │  │ • KV-Cache Reuse & Streaming Sampler   │
│ • Unified Whistle (.cact) + Needle 3  │  │ • 16 KB Page-Aligned Native Library    │
└───────────────────────────────────────┘  └────────────────────────────────────────┘
                ▲                                                  ▲
                └─────────────────────────┬────────────────────────┘
                                          │
┌─────────────────────────────────────────┴─────────────────────────────────────────┐
│                     DATA, STORAGE & HUGGING FACE NETWORK LAYER                    │
│  ┌─────────────────────────┐  ┌──────────────────────┐  ┌──────────────────────┐  │
│  │ Room Database           │  │ ModelDownloadManager │  │ HuggingFaceHubClient │  │
│  │ • Conversations & Msgs  │  │ • WorkManager + FGS  │  │ • OAuth2 PKCE + PAT  │  │
│  │ • Tool Execution Logs   │  │ • HTTP Range Resume  │  │ • Keystore Token     │  │
│  │ • Local Notes & Models  │  │ • SHA-256 & Storage  │  │ • RAM-Fit Evaluator  │  │
│  └─────────────────────────┘  └──────────────────────┘  └──────────────────────┘  │
└───────────────────────────────────────────────────────────────────────────────────┘
```

#### Data Model & State

1. **Room Database (`AuraDatabase`)**:
   - `ConversationEntity`: `id`, `title`, `isPinned`, `createdAt`, `updatedAt`, `activeModelId`, `systemPrompt`.
   - `MessageEntity`: `id`, `conversationId`, `role` (`USER`, `ASSISTANT`, `TOOL`), `content`, `thinkingContent`, `toolCallJson`, `toolResultJson`, `confidence`, `latencyMetricsJson`, `timestamp`.
   - `InstalledModelEntity`: `id`, `repoId`, `fileName`, `slot` (`ACTION`, `SPEECH`, `CHAT`), `filePath`, `sizeBytes`, `sha256`, `quantization`, `architecture`, `contextLength`, `chatTemplate`, `isDefault`, `installedAt`.
   - `DownloadTaskEntity`: `id`, `repoId`, `fileName`, `slot`, `url`, `destinationPath`, `downloadedBytes`, `totalBytes`, `expectedSha256`, `status` (`QUEUED`, `DOWNLOADING`, `PAUSED`, `VERIFYING`, `COMPLETED`, `FAILED`, `GATED_AUTH_REQUIRED`), `errorMessage`.
   - `NoteEntity`: `id`, `title`, `content`, `createdAt` (used by the `take_note` device tool and viewable/editable inside the app).
2. **Encrypted Credentials & Preferences**:
   - Android Keystore-backed encryption for the Hugging Face OAuth / Personal Access Token.
   - Preferences store for enabled/disabled tool flags, router confidence thresholds, LLM generation parameters (`temperature`, `topP`, `topK`, `minP`, `repeatPenalty`, `maxTokens`, `contextSize`, `threads`, `gpuEnabled`), and Wi-Fi-only download setting.

#### Interactive Component & State Mapping

- **Siri-Style Voice Overlay (`AuraVoiceInteractionSession` / `AssistantOverlayActivity`)**:
  - `OverlayState`: `Idle` → `Listening(rmsLevel, partialDurationMs)` → `Thinking(transcript)` → `ConfirmingAction(toolCall, confidence, riskReason)` → `ExecutedAction(toolCall, result, canUndo)` → `StreamingChat(partialText, PartialTtsQueue)` → `Dismissing`.
  - Tap-outside, swipe-down, or Back button cleanly cancels ongoing `AudioRecord` / TTS / token streaming and dismisses the window; "Open in Chat" persists the session turn to `AuraDatabase` and launches `MainActivity` navigated directly to that conversation.
- **17 Device Tools (`ToolRegistry` & `DeviceTool` Implementations)**:
  - Each tool implements `val name: String`, `val description: String`, `val parametersSchemaJson: String`, `val isHighRisk: Boolean`, and `suspend fun execute(args: JSONObject): ToolExecutionResult`:
    1. `set_alarm` (`AlarmClock.ACTION_SET_ALARM`)
    2. `set_timer` (`AlarmClock.ACTION_SET_TIMER`)
    3. `create_calendar_event` (`Intent.ACTION_INSERT` on `CalendarContract.Events`)
    4. `open_app` (fuzzy match installed launcher packages via `PackageManager`)
    5. `call_contact` (high-risk; resolves contact via `ContactsContract` or number and launches `Intent.ACTION_DIAL`)
    6. `send_sms` (high-risk; launches `Intent.ACTION_SENDTO` with `smsto:` and prefilled body)
    7. `flashlight` (`CameraManager.setTorchMode` with Undo toggle)
    8. `volume` (`AudioManager.setStreamVolume` across media/ring/alarm streams with Undo)
    9. `do_not_disturb` (`NotificationManager.setInterruptionFilter` with policy access check)
    10. `open_wifi_settings` (`Settings.Panel.ACTION_WIFI` / `Settings.ACTION_WIFI_SETTINGS`)
    11. `open_bluetooth_settings` (`Settings.ACTION_BLUETOOTH_SETTINGS`)
    12. `navigate_to` (`Intent.ACTION_VIEW` with `geo:0,0?q=...` / `google.navigation:q=...`)
    13. `web_search` (`Intent.ACTION_WEB_SEARCH` / browser fallback)
    14. `media_control` (`AudioManager.dispatchMediaKeyEvent` for play/pause/next/previous)
    15. `take_note` (persists to `NoteEntity` in Room with Undo deletion)
    16. `battery_status` (reads `BatteryManager` level, charging state, and temperature)
    17. `current_time` (formats current local time, date, timezone, and day of week)
- **Milestone Execution Sequence**:
  - **M1**: Project configuration (`com.aura.assistant`, `minSdk 29`, 16 KB page alignment), custom fonts, Room database, and complete Material 3 navigation shell + Chat UI + Conversation Drawer + Notes & Settings screens.
  - **M2**: Native `libaura_llama.so` (CMake + `llama.cpp` GGUF engine), GGUF binary header parser, local `.gguf` SAF import, streaming inference service, thermal throttling, and live token/sec telemetry.
  - **M3**: Hugging Face OAuth 2.0 + PKCE & Token auth, Hub API search/browse (`.cact` and `.gguf`), RAM-fit badges, gated repo handling, resumable HTTP `Range` downloads with SHA-256 verification via WorkManager foreground service, and the One-Tap Starter Pack.
  - **M4**: Native `libaura_needle.so` (`libneedle.a` + `needle.h` JNI wrapper), unified Whistle + Needle 3 pipeline, all 17 device tools with permission flows, confidence router, and the interactive Action Playground.
  - **M5**: `VoiceInteractionService` + `VoiceInteractionSessionService` + `RecognitionService`, RoleManager assistant onboarding, Quick Settings Tile, Home Widget, Launcher Shortcut, AGSL/Canvas Siri-style overlay, energy-based VAD audio capture, and sentence-by-sentence TTS playback.
  - **M6**: Unit & Robolectric test suites (Hub API parsing, HTTP Range resume, router thresholds, tool argument validation, and assistant service smoke test), `.github/workflows/build-apk.yml` CI workflow, `README.md`, and `PROGRESS.md`.
