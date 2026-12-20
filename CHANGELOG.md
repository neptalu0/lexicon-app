# Changelog

All notable changes to **Lexicon Lens** (`dev.lexiconlens`). Releases ship as a single universal pure-Java/DEX APK (Android 8.0+, `arm64-v8a`, `armeabi-v7a`, `x86`/`x86_64`).

---

## [v1.4.0] — 2026-12-20
- **Manual floating overlay with built-in translucent keypad:** Start **Lexicon Lens** without an API key or screen-capture permission (`specialUse` foreground service), tap all 16 letters right over the game using the semi-transparent QWERTY keypad (`Q` inserts `QU`, `⌫`, `Solve`, `Clr`), see a live 4×4 preview, and tap any word to highlight its tiles (long-press to copy). The `No API` warning banner stays visible inside both the app and overlay.
- **Manual-first UI & collapsed `Have API?` dropdown:** Made the offline **Basic Anagram Solver (No API)** the default screen; tucked OpenAI-compatible Vision API settings, `Reset JSON Prompt`, `Start AI Vision Overlay`, and the red-bordered **`Advanced`** prompt/schema warning inside **`Have API? Unlock Full AI Vision & Damage Calculator`**. AI Vision users can also toggle between `Manual` and `Results` inside the overlay.
- **Strict blocked / incomplete grid guard (`prompt v6`):** Rejects obscured or incomplete boards (e.g. hint/tutorial popups covering tiles) instead of hallucinating plays — both in the updated default JSON prompt (`status: "blocked"`) and locally when placeholder/blank/unknown slots or `< 16` tiles appear. Shows a dedicated **Grid Blocked / Incomplete** card and logs it as `BLOCKED` in **Scan Log**. *(Tap **`Reset JSON Prompt`** inside `Have API?` to upgrade saved prompts to `v6`.)*

---

## [v1.3.0] — 2026-12-20
- **Vol. 1 / Vol. 2 dictionary toggle:** Select which *Bookworm Adventures* edition you are playing (`Vol. 1` — 151,381 words; `Vol. 2` — 191,700 words with `QU`-tile normalization). Filters invalid LLM suggestions (e.g. `HUMANISER`) in overlay scans and powers the offline manual anagram solver.
- **Clickable changelog links:** The in-app **`Updates & Changelog`** viewer now renders clickable markdown links (`[text](url)`), bare URLs, and GitHub `#issue` / PR references directly to your browser.
- **Release baseline:** Compressed pre-issue history through [v1.2.7](https://github.com/neptalu0/lexicon-app/releases/tag/v1.2.7) into the `v1.0.0` baseline below; future entries will link directly to GitHub issues and PRs.

---

## [v1.0.0] — Baseline
*(Hypercompressed summary of initial releases up through [v1.2.7](https://github.com/neptalu0/lexicon-app/releases/tag/v1.2.7))*

- **Floating overlay & capture engine:** Persistent search-button bubble with drag-to-close `✕` target, `WindowMetrics` + `DisplayListener` + `onCapturedContentResize` hardening, and safe system-bar/cutout `WindowInsets` clamping.
- **Vision AI & local board verification:** OpenAI-compatible vision client, collapsible sent-image preview, `QU`-aware gem-first board validator, interactive tile highlighting, and a 10-entry **Scan Log**.
- **Deterministic PopCap damage engine:** Quarter-heart vector icons and the verified *Bookworm Adventures* Vol. 1 & 2 formula (`letter weights`, additive gems, `Power-Up +25%` / `Power-Down -25%`, weaknesses, armor, shields, `FX:` chip, `min–max` ranges), damage-first sorting, and bogus-label cleanup.
- **Offline Manual Anagram Solver:** Keyless `QU`-aware longest-word solver with auto-saved drafts across app switches (no damage/gem/effect math).
- **Safety & transparency:** Red-bordered **`Advanced`** raw-prompt dropdown with one-time schema warning, plus an in-app **`Updates & Changelog`** dropdown linked to this file and [GitHub Releases](https://github.com/neptalu0/lexicon-app/releases).
