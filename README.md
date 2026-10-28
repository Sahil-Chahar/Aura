# Aura (`com.aura.assistant`)

**Aura** is a 100% on-device Android digital voice assistant and local LLM chatbot. Long-pressing the power button (or tapping the Quick Settings tile / home widget / chat mic) opens a Siri-style multicolor edge-glow overlay: **Whistle** (`whistle.cact`) transcribes your speech at 16 kHz, **Needle 3** (`needle3.cact`) converts your request into structured device actions with calibrated confidence routing, and anything outside the 17 built-in device tools streams through a local **GGUF** chat model (`Qwen`, `Llama`, `Gemma`, `Phi`, `SmolLM2`) downloaded directly from Hugging Face.

---

## 1. Architecture & Model Slots

Aura separates on-device intelligence into three clean Kotlin interfaces in `com.example.aura.engine`:

| Slot | Kotlin Interface | Default Engine & Format | Native Library | Role |
| :--- | :--- | :--- | :--- | :--- |
| **ACTION** | `ActionEngine` | Cactus Compute **Needle 3** (`needle3.cact`, ~29 MB) | `libaura_needle.so` (linked against official `android-arm64/libneedle.a`) | Tool calling across 17 device actions, structured extraction, and 64-dim embeddings |
| **SPEECH** | `SttEngine` | Cactus Compute **Whistle** (`whistle.cact`, ~17 MB) | `libaura_needle.so` | 16 kHz mono float PCM transcription + unified `needle_complete` audio-to-tools fast path |
| **CHAT** | `ChatEngine` | Local **GGUF** (`Q4_K_M`, `Q8_0`, etc.) | `libaura_llama.so` (isolated `.so` to avoid symbol collisions with `libneedle.a`) | Open-ended multi-turn chat streaming, `<think>` reasoning blocks, and spoken fallback answers |

### Key Native & Concurrency Rules
- **Single-Thread Serialization for Needle**: Because the Cactus C API (`needle_load`, `needle_init`, `needle_complete`, `needle_transcribe`, `needle_embed`, `needle_reset`) manages a process-global model and KV prefix cache, `CactusNeedleEngine` serializes all JNI calls onto a dedicated single-thread dispatcher (`Executors.newSingleThreadExecutor().asCoroutineDispatcher()`).
- **Unified Audio + Tool-Call Fast Path**: When both `needle3.cact` (`NEEDLE_TEXT=1`) and `whistle.cact` (`NEEDLE_SPEECH=2`) are loaded in `libaura_needle.so`, `needle_complete(nullptr, pcm, samples, max_new_tokens, out, cap)` transcribes the 16 kHz float audio and emits grammar-constrained tool calls (`function_calls`, `suppressed_calls`, `confidence`, `audio_text`, `audio_language`) in a single native pass.
- **16 KB Page Size Alignment**: Both `libaura_needle.so` and `libaura_llama.so` are compiled for `arm64-v8a` with `-Wl,-z,max-page-size=16384` for Android 15/16 compatibility.
- **Warm Start & Memory Pressure Handling**: `AuraVoiceInteractionService.onReady()` warm-loads `needle3.cact` and `whistle.cact` (~46 MB combined) so the power-button overlay responds immediately. The larger GGUF chat model is lazy-loaded only when a query routes to `FALLBACK_TO_CHAT` or direct chat, and automatically unloaded on `ComponentCallbacks2.onTrimMemory` or idle timeout.

---

## 2. Confidence Router & 17 Device Tools

Aura implements Cactus Compute's confidence routing specification (`ConfidenceRouter.kt`) over 17 compact `DeviceTool` declarations (`> 5` tools so Needle 3's internal tool retrieval activates automatically):

1. **`ACT` (Immediate Execution + Voice & Card Confirmation)**:
   - Triggered when `function_calls` is non-empty, `ungroundedFields` is empty, `confidence >= highConfidenceThreshold` (default `0.75`), and the tool is low-risk.
2. **`CONFIRM` (Interactive On-Screen Confirmation Card — Tap "Confirm" or Say "Yes")**:
   - Triggered when `confidence` is between `confirmConfidenceThreshold` (`0.35`) and `highConfidenceThreshold` (`0.75`), **or** when Needle placed a call in `suppressed_calls`, **or** when `ungroundedFields` is non-empty, **or** when the tool is high-risk (`call_contact`, `send_sms`).
3. **`FALLBACK_TO_CHAT` (Local GGUF Chat Model + Sentence-by-Sentence TTS)**:
   - Triggered when `function_calls` and `suppressed_calls` are empty (e.g., general knowledge questions) or `confidence < confirmConfidenceThreshold`.

### Built-in Tools (`BuiltInTools.kt`)
1. `set_alarm` (`AlarmClock.ACTION_SET_ALARM`)
2. `set_timer` (`AlarmClock.ACTION_SET_TIMER`)
3. `create_calendar_event` (`CalendarContract.Events`)
4. `open_app` (`PackageManager` fuzzy label match)
5. `call_contact` (**High-Risk**: `ContactsContract` lookup + `ACTION_DIAL`)
6. `send_sms` (**High-Risk**: `ContactsContract` lookup + `smsto:` composer)
7. `flashlight` (`CameraManager.setTorchMode` + Undo)
8. `volume` (`AudioManager.setStreamVolume` + Undo)
9. `do_not_disturb` (`NotificationManager.setInterruptionFilter`)
10. `open_wifi_settings` (`Settings.Panel.ACTION_WIFI`)
11. `open_bluetooth_settings` (`Settings.ACTION_BLUETOOTH_SETTINGS`)
12. `navigate_to` (`geo:0,0?q=...` maps intent)
13. `web_search` (`Intent.ACTION_WEB_SEARCH`)
14. `media_control` (`AudioManager.dispatchMediaKeyEvent`)
15. `take_note` (Room `NoteEntity` persistence + Undo)
16. `battery_status` (`BatteryManager` level, charging, temperature)
17. `current_time` (spoken localized time & date)

---

## 3. Building & Sideloading the APK

### Option A: Build & Install via `adb` from a Computer
```bash
# 1. Run unit & Robolectric tests
gradle :app:testDebugUnitTest

# 2. Build the arm64-v8a debug APK
gradle :app:assembleDebug

# 3. Install onto a connected Android 10+ (arm64-v8a) phone
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### Option B: Sideload Directly on Your Phone (No Computer Required)
1. Download `app-debug.apk` from the **GitHub Actions** artifact (`aura-assistant-arm64-v8a-debug-apk`) or copy `app/build/outputs/apk/debug/app-debug.apk` to your phone.
2. Tap the `.apk` file in your phone's **Files** app or browser downloads.
3. If prompted, enable **Allow from this source** for your browser/file manager and tap **Install**.

---

## 4. Making Aura Your Default Assistant (Power-Button Long-Press)

Android does not allow third-party apps to raw-intercept `KEYCODE_POWER`. Instead, Aura registers a full `VoiceInteractionService`, `VoiceInteractionSessionService`, `RecognitionService`, and `ACTION_ASSIST` overlay activity so the OS launches Aura natively when you long-press the power button.

1. Open **Aura -> Settings -> Default Digital Assistant (Power Button)** and tap **Open Assistant Settings** (deep-links to `Settings.ACTION_VOICE_INPUT_SETTINGS`).
2. Select **Aura** as your **Default digital assistant app**.
3. Configure the power/side button gesture for your OEM:
   - **Google Pixel**: Go to *Settings -> System -> Gestures -> Press & hold power button* and select **Digital assistant**.
   - **Samsung Galaxy (One UI)**: Go to *Settings -> Advanced features -> Side button -> Press and hold* and select **Digital assistant** (or use Aura's **Quick Settings Tile** / **Home Screen Widget** on One UI versions that lock the side key to Bixby).
   - **OnePlus / Xiaomi / Nothing**: Go to *Settings -> Additional settings / Gestures -> Power button* and select **Voice assistant**.

---

## 5. Hugging Face Sign-In (OAuth 2.0 + PKCE or Personal Access Token)

Public repositories (`Cactus-Compute/needle3`, `Cactus-Compute/whistle`, `Qwen/*`, `Bartowski/*`, `HuggingFaceTB/*`) download without signing in. To download gated repositories (such as official `meta-llama` or `google/gemma` weights):

### Method 1: Personal Access Token (Fastest, Zero Setup)
1. In **Aura -> Model Hub**, tap **Sign In** and tap **Get Read Token on huggingface.co/settings/tokens**.
2. Create a token with `read` scope (`hf_...`) and paste it into Aura. It is verified via `/api/whoami-v2` and encrypted with Android Keystore (`AES/GCM/NoPadding`).

### Method 2: OAuth 2.0 + PKCE via Custom Tabs
1. Visit `https://huggingface.co/settings/applications/new` to create a developer OAuth application.
2. Set **Redirect URI** to:
   ```
   com.aura.assistant://oauth/callback
   ```
3. Enable scopes: `openid`, `profile`, `read-repos`.
4. Copy the generated **Client ID** into Aura's Sign-In dialog and tap **Launch OAuth 2.0 + PKCE**.

---

## 6. Report: What Works, What Is OEM-Dependent, and Known Limits

- **What Works End-to-End**:
  - Official `android-arm64/libneedle.a` (`needle.h`) C API linked into `libaura_needle.so` (`needle_load`, `needle_init`, `needle_complete`, `needle_transcribe`, `needle_embed`, `needle_reset`, `needle_last_error`).
  - One-Tap Starter Pack download (`needle3.cact` + `whistle.cact`), Hugging Face Hub search across `.cact` and `.gguf` repositories, RAM-fit calculation from `ActivityManager.MemoryInfo`, gated-repo license flow, resumable HTTP `Range` downloads via `WorkManager` + `ForegroundService`, SHA-256 verification, and SAF local file import.
  - All 17 device tools, `ConfidenceRouter` (`ACT`, `CONFIRM`, `FALLBACK_TO_CHAT`), Action Playground diagnostics, Siri-style AGSL/Canvas edge-glow overlay, 16 kHz `AudioRecord` + energy VAD, sentence-by-sentence `TextToSpeech`, Quick Settings Tile, AppWidget, and Launcher Shortcut.
- **What Is OEM-Dependent**:
  - **Power-button long-press**: Works natively on Pixel, AOSP, Motorola, Nothing, and Xiaomi devices when Aura is selected as the default digital assistant. Some Samsung One UI builds restrict the hardware side-key menu to Bixby or Power Off menu; for those devices, Aura includes a Quick Settings Tile, Home Screen Widget, and Launcher Shortcut.
  - **Alarm & Timer background start**: Standard Android `SET_ALARM` / `SET_TIMER` intents (`EXTRA_SKIP_UI = true`) work across Google Clock and Samsung Clock; if an OEM clock app does not implement `ACTION_SET_ALARM`, Aura gracefully opens the clock UI.
- **Known Limits**:
  - **Hotword ("Hey Aura")**: Intentionally omitted from Milestones M1–M6 per scope; Aura triggers via power-button long-press, Quick Settings Tile, Home Widget, Launcher Shortcut, or the in-app mic button.
  - **GGUF Context Window on Low-RAM Phones**: Devices with <= 4 GB total RAM should stick to sub-1.5B `Q4_K_M` models (`Qwen2.5-0.5B`, `SmolLM2-360M`, `Llama-3.2-1B`) marked with the green **Fits in RAM** badge in the Model Hub.
