# Lexicon Lens

### With AI:
![demo ai](https://i.ibb.co/4Zv5NL9p/Screenshot-2026-12-20-19-10-39-392-ph-eendor-bookwormadventures.jpg)

### Manual:
![demo manual](https://i.ibb.co/605dg9hW/Screenshot-2026-12-20-20-33-53-360-ph-eendor-bookwormadventures.jpg)


Lightweight Android floating overlay (`dev.lexiconlens`) for **Bookworm Adventures** — best used with [eendor's Android port of Bookworm Adventures](https://github.com/eendor/bookworm-adventures-android-recomp).

Out of the box it's a **floating offline anagram solver + 1**: tap all 16 tiles right over the game using the built-in translucent keypad (no app switching, no API key, no screen-capture prompt), filter against the real **Vol. 1** or **Vol. 2** dictionary, and tap any word to highlight its tiles. **Even fancier when powered by a vision LLM** — expand **Have API?** to unlock one-tap screen scanning and full tactical damage math.

## Easy Install

1. Download the latest APK from [**GitHub Releases**](https://github.com/neptalu0/lexicon-app/releases/latest) (single universal APK — works on `arm64-v8a`, `armeabi-v7a`, and `x86`/`x86_64`, Android 8.0+).
2. Install it on your phone (allow *Install unknown apps* if prompted).
3. Open **Lexicon Lens**, pick **Vol. 1** or **Vol. 2**, and tap **Start Manual Overlay (No API)** — allow *Display over other apps*, then jump straight into the game.
4. *(Optional)* Want full AI vision & damage math? Expand **Have API? Unlock Full AI Vision & Damage Calculator**, enter your **Base URL**, optional **API Key**, and **Vision Model**, then tap **Start AI Vision Overlay**.

## Manual Overlay vs Vision LLM

| Feature | Manual Overlay (Default · No API) | Vision LLM Overlay (`Have API?`) |
| :--- | :--- | :--- |
| Cost / Setup | Free, offline, zero setup | Needs an OpenAI-compatible vision API (e.g. [NanoGPT](https://nano-gpt.com), OpenRouter, or a local VLM) |
| Board Input | Built-in translucent keypad right over the game (no app switching) | One-tap live screenshot scan (+ blocked/incomplete grid rejection) |
| Word Lookup | `QU`-aware **Vol. 1 / Vol. 2** longest words + tile highlights | Validated **Vol. 1 / Vol. 2** words + tile highlights |
| Gems, Hazards & Effects | Not available | Detected from screen (`FX:` chips, potions, armor, shields, boss debuffs) |
| Heart Damage Math | Not available | Full PopCap quarter-heart estimates & ranges |

## How to Use

- **Select `Vol. 1` or `Vol. 2`** at the top of the app so both the Manual solver and Vision scans filter against the matching *Bookworm Adventures* dictionary.
- **Manual mode (No API):** Tap **`Start Manual Overlay (No API)`**, tap the floating icon in-game, enter your 16 letters on the built-in translucent keypad while viewing the board underneath (`Q` enters `QU`), tap **`Solve`**, and tap any result to highlight its tiles (long-press to copy). You can also type boards directly inside the app.
- **Vision LLM mode:** Expand **`Have API? Unlock Full AI Vision & Damage Calculator`** to configure your endpoint (prompt/JSON schema settings stay tucked under the red **Advanced** warning inside it). Tap **`Scan`** or **long-press** the floating icon to snapshot the board — blocked or incomplete grids (e.g. hint/tutorial popups) are rejected instead of guessed. Use **`Manual` / `Results`** inside the panel to switch modes anytime.
- **Tap** the floating icon to show or hide the overlay panel; **drag it to `✕`** to close.
- **Upgrading from an older build?** Inside **`Have API?`**, tap **`Reset JSON Prompt`** once to pick up the latest blocked-grid protection (`prompt v6`).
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
