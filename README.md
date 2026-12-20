# Lexicon Lens

Lightweight Android floating overlay (`dev.lexiconlens`) for **Bookworm Adventures** — best used with [eendor's Android port of Bookworm Adventures](https://github.com/eendor/bookworm-adventures-android-recomp).

It captures your screen via `MediaProjection`, sends the frame to any OpenAI-compatible vision endpoint, validates candidate words locally against the returned tile grid, and renders tactical play cards with custom vector heart-damage indicators.

## Easy Installation (Recommended)

1. Download the latest prebuilt APK from [**GitHub Releases**](https://github.com/neptalu0/lexicon-app/releases/latest) (`LexiconLens-v1.2.4-universal.apk`).
2. Tap the downloaded APK on your phone to install it (allow *Install unknown apps* if prompted).
3. Open **Lexicon Lens**, configure your OpenAI-compatible **Base URL**, optional **API Key**, and **Vision Model**.
4. Tap **Start Floating Overlay**, grant *Display over other apps* and screen-capture permission (**Entire screen** or the game window), then launch the game.

### One Universal APK (No `arm64-v8a` / `armeabi-v7a` Split Needed)

Unlike games or mods that bundle native C/C++/Rust `.so` libraries and need separate `arm64-v8a` (ARM64) and `armeabi-v7a` (ARMv7) builds, **Lexicon Lens is pure Java/DEX + XML resources with zero native binaries**. The single **universal APK** runs identically on:

- **ARM64** (`arm64-v8a`) phones
- **ARMv7** (`armeabi-v7a`) older phones
- **x86 / x86_64** Android emulators

Requires **Android 8.0 (API 26) or newer**.

> [!NOTE]
> Release APKs are currently signed with a local debug key (`debug.keystore`). If you switch between a prebuilt release APK and your own self-compiled APK, Android will ask you to uninstall the previous copy first because the signing keys differ.

## Quick Usage

- **Single-tap** the floating search icon to open or hide your last result and **Scan Log** (up to 10 entries) without re-capturing.
- **Tap `Scan`** inside the panel (or **long-press** the floating icon) to snap a fresh screenshot.
- **Tap a word card** to highlight its exact tiles on the mini-grid; **hold a word card** to copy that word.
- **Drag the floating icon** down to the bottom `✕` circle to close the overlay.
- **Expand `▶ View sent image`** to inspect the exact JPEG sent to the LLM (`raw → sent` dimensions, `trimmed` status, KB size).
- **Upgrading from an older version?** Heart damage is now calculated locally using the PopCap *Bookworm Adventures* formula — including **possible damage outcomes** for active buffs/debuffs (Lex level %, Power-Up Potion `+25%`, Power-Down `-25%` 1:1 cancel, treasures, enemy weakness multipliers, armor, and shields), with a compact `FX:` banner and per-card breakdown (`potion` / `pwr-dn` / armor / range when uncertain). Optionally tap **Reset JSON Prompt** inside the **Advanced** dropdown to switch to the `v5` prompt that reports structured `"modifiers"`.

## Features

- **Draggable floating search icon** with Messenger-style drag-to-close (`✕`) target and haptic feedback.
- **OpenAI-compatible vision client:** Configure Base URL, optional API key (for local servers), model, max screenshot width, max tokens, and temperature.
- **Structured JSON cards + local validation:**
  - Parses strict JSON replies (stripping `<think>` blocks and markdown fences) with plain-text fallback.
  - Validates every word against the board grid (including indivisible `QU` tiles and gem-first matching) and drops impossible hallucinations.
  - Interactive mini color-coded tile grid and editable default prompt (`CURRENT_PROMPT_VERSION = 5`, tucked under a warning-gated **Advanced** dropdown).
- **Quarter-heart damage meter & modifier math:** Custom vector heart assets (`empty`, `1/4`, `1/2`, `3/4`, `full`) computed deterministically from matched tiles + optional `"modifiers"` (or context keyword fallback) using the PopCap *Bookworm Adventures* pipeline, plus `potion` / `pwr-dn` / armor / shield breakdowns and `min–max` ranges when an effect magnitude is uncertain.
- **Sent-image preview:** Collapsible preview showing the exact JPEG bytes sent to the LLM.
- **Orientation-safe capture:** Handles portrait → landscape rotation, foldables, and single-app content resizes via `WindowMetrics` (`getMaximumWindowMetrics().getBounds()` on API 30+, `getRealMetrics()` fallback on API 26–29) with `Configuration.densityDpi`, `DisplayManager.DisplayListener` alongside `onConfigurationChanged`, `MediaProjection.Callback.onCapturedContentResize` serialized on the capture handler, `setSurface(null)` before `resize(...)`, pre-capture dimension sync, and row-by-row `rowStride`/`pixelStride` copying.

## Self-Compiling (Optional / Termux)

If you prefer to build from source instead of downloading the prebuilt APK, no Gradle is required.

### Requirements

- `aapt2`
- `javac` (OpenJDK 11+)
- `d8`
- `apksigner`
- `zip`
- `keytool`
- Official Android SDK `android.jar` (API 35) placed at `deps/android.jar`

### Build & Install

```bash
bash build.sh
adb install -r LexiconLens.apk
```

`build.sh` compiles resources with `aapt2`, compiles Java sources (`-source 11 -target 11`), dexes with `d8 --min-api 26`, generates a local `debug.keystore` if missing, and signs `LexiconLens.apk`.

## References

- **Recommended game port:** [eendor/bookworm-adventures-android-recomp](https://github.com/eendor/bookworm-adventures-android-recomp) — Android/ARM64 static recompilation of *Bookworm Adventures* 1 & Vol. 2 (best used with this overlay).
- **Android capture API docs:** [Media projection — Android Developers](https://developer.android.com/media/grow/media-projection)

## Notes

- `debug.keystore`, `deps/`, `build/`, `*.apk`, and `*.idsig` are git-ignored.
- Settings are stored locally on-device in `SharedPreferences` (`lexicon_lens_prefs`).
