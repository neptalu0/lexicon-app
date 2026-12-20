# Lexicon Lens

Lightweight Android floating overlay (`dev.lexiconlens`) for **Bookworm Adventures** — best used with [eendor's Android port of Bookworm Adventures](https://github.com/eendor/bookworm-adventures-android-recomp).

## Easy Install

1. Download the latest APK from [**GitHub Releases**](https://github.com/neptalu0/lexicon-app/releases/latest) (single universal APK — works on `arm64-v8a`, `armeabi-v7a`, and `x86`/`x86_64`, Android 8.0+).
2. Install it on your phone (allow *Install unknown apps* if prompted).
3. Open **Lexicon Lens**, enter your OpenAI-compatible **Base URL**, optional **API Key**, and **Vision Model**.
4. Tap **Start Floating Overlay**, allow *Display over other apps* and screen capture, then launch the game.

> Release APKs are signed with a local debug key (`debug.keystore`). Switching between prebuilt releases and self-compiled APKs requires uninstalling the other copy first.

## How to Use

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
