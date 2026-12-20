# Lexicon Lens

*** With AI:
![demo ai](https://i.ibb.co/4Zv5NL9p/Screenshot-2026-12-20-19-10-39-392-ph-eendor-bookwormadventures.jpg)

*** Manual:
![demo manual](https://i.ibb.co/605dg9hW/Screenshot-2026-12-20-20-33-53-360-ph-eendor-bookwormadventures.jpg)


Lightweight Android floating overlay (`dev.lexiconlens`) for **Bookworm Adventures** — best used with [eendor's Android port of Bookworm Adventures](https://github.com/eendor/bookworm-adventures-android-recomp).

## Easy Install

1. Download the latest APK from [**GitHub Releases**](https://github.com/neptalu0/lexicon-app/releases/latest) (single universal APK — works on `arm64-v8a`, `armeabi-v7a`, and `x86`/`x86_64`, Android 8.0+).
2. Install it on your phone (allow *Install unknown apps* if prompted).
3. Open **Lexicon Lens** — either configure an OpenAI-compatible vision API (**Base URL**, optional **API Key**, **Vision Model**) *or* expand **No API? Manual Anagram Solver (Basic)** to play offline without a key.
4. For overlay scanning, tap **Start Floating Overlay**, allow *Display over other apps* and screen capture, then launch the game.

## Manual Mode vs Vision API

No API key? You can still type your 16 tiles by hand (letters auto-save across app switches), though it only acts as a basic longest-word anagram solver.

| Feature | Manual Mode (Offline) | Vision API Overlay |
| :--- | :--- | :--- |
| Cost / Setup | Free, zero setup | Needs an OpenAI-compatible vision API (e.g. [NanoGPT](https://nano-gpt.com), OpenRouter, or a local VLM) |
| Board Input | Type letters manually & switch apps | One-tap live screenshot scan |
| Word Lookup | Basic `QU`-aware longest words | Validated board words + tile highlights |
| Gems, Hazards & Effects | Not available | Detected from screen (`FX:` chips, potions, armor, shields) |
| Heart Damage Math | Not available | Full PopCap quarter-heart estimates & ranges |

## How to Use

- **Select `Vol. 1` or `Vol. 2`** at the top of the app so both Vision scans and the Manual solver filter against the matching *Bookworm Adventures* dictionary.
- **No API:** Expand **`No API? Manual Anagram Solver (Basic)`**, type your board letters (auto-saved if you switch back to the game), and tap **`Calculate Words`**.
- **Tap** the floating icon to view or hide your last result and **Scan Log**.
- **Tap `Scan`** (or **long-press** the icon) to capture a fresh frame.
- **Tap a word card** to highlight its tiles; **hold** to copy the word; **drag the icon** to `✕` to close.
- **Tap `Updates & Changelog`** inside the app to check update history directly from this repo.

## Updates & Release Notes

See [**CHANGELOG.md**](CHANGELOG.md) and [**GitHub Releases**](https://github.com/neptalu0/lexicon-app/releases).

## Self-Compile (Optional)

Requires `aapt2`, `javac` (JDK 11+), `d8`, `apksigner`, `zip`, `keytool`, and Android SDK `android.jar` (API 35) at `deps/android.jar`:

```bash
bash build.sh
adb install -r LexiconLens.apk
```

## References

- [eendor/bookworm-adventures-android-recomp](https://github.com/eendor/bookworm-adventures-android-recomp)
- [Android MediaProjection docs](https://developer.android.com/media/grow/media-projection)
