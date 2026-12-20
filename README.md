# Lexicon Lens

Lightweight Android floating overlay (`dev.lexiconlens`) for **Bookworm Adventures** that captures the screen via `MediaProjection`, sends the frame to any OpenAI-compatible vision endpoint, validates candidate words locally against the returned tile grid, and renders tactical play cards with custom vector heart-damage indicators.

## Features

- **Draggable floating search icon** with Messenger-style drag-to-close (`✕`) target and haptic feedback.
- **Tap vs. Scan workflow:**
  - Single-tap opens or hides your last result and **Scan Log** (up to 10 entries) without re-capturing.
  - Tap **Scan** in the panel header (or long-press the icon) to take a fresh screenshot.
- **OpenAI-compatible vision client:** Configure Base URL, optional API key (for local servers), model, max screenshot width, max tokens, and temperature.
- **Structured JSON cards + local validation:**
  - Parses strict JSON replies (stripping `<think>` blocks and markdown fences) with plain-text fallback.
  - Validates every word against the board grid (including indivisible `QU` tiles and gem-first matching) and drops impossible hallucinations.
  - Interactive mini color-coded tile grid (tap a word card to highlight its tiles, long-press to copy the word).
  - Editable default prompt with a **Reset JSON Prompt** button (`CURRENT_PROMPT_VERSION = 3`).
- **Quarter-heart damage meter:** Custom vector heart assets (`empty`, `1/4`, `1/2`, `3/4`, `full`) parsed from `"hearts"` (or explicit heart strings) with a clearly marked `~` fallback estimate when omitted.
- **Sent-image preview:** Collapsible `▶ View sent image` section showing the exact JPEG bytes sent to the LLM along with raw → sent dimensions, `trimmed` status, and file size.
- **Orientation-safe capture:** Handles portrait → landscape rotation, foldables, and single-app content resizes via `WindowMetrics` (`getMaximumWindowMetrics().getBounds()` on API 30+, `getRealMetrics()` fallback on API 26–29) with `Configuration.densityDpi`, `DisplayManager.DisplayListener` alongside `onConfigurationChanged`, `MediaProjection.Callback.onCapturedContentResize` serialized on the capture handler, `setSurface(null)` before `resize(...)`, pre-capture dimension sync, and row-by-row `rowStride`/`pixelStride` copying.

## Requirements (Building in Termux)

Tested on Android/Termux with no Gradle required:

- `aapt2`
- `javac` (OpenJDK 11+)
- `d8`
- `apksigner`
- `zip`
- `keytool`
- Official Android SDK `android.jar` (API 35) placed at `deps/android.jar`

## Build

```bash
bash build.sh
```

`build.sh` compiles resources with `aapt2`, compiles Java sources (`-source 11 -target 11`), dexes with `d8 --min-api 26`, generates a local `debug.keystore` if missing, and signs `LexiconLens.apk`.

## Install

```bash
adb install -r LexiconLens.apk
```

## Notes

- `debug.keystore`, `deps/`, `build/`, `*.apk`, and `*.idsig` are git-ignored.
- Settings are stored locally on-device in `SharedPreferences` (`lexicon_lens_prefs`).
- Default prompt is user-editable inside the app; after upgrading from older prompt versions, tap **Reset JSON Prompt** to adopt the `"hearts"` schema field.
