# Changelog

All notable changes to **Lexicon Lens** (`dev.lexiconlens`). Releases ship as a single universal pure-Java/DEX APK (works on `arm64-v8a`, `armeabi-v7a`, and `x86`/`x86_64`, Android 8.0+).

## [v1.2.7] — 2026-12-20
- **System-bar & cutout insets:** Added `WindowInsets` padding (`systemBars`, `displayCutout`, `ime` on API 30+, legacy fallback below) and `clipToPadding(false)` in `MainActivity` so bottom cards no longer tuck behind 3-button or gesture nav bars on Android 15/16.
- **Overlay safe-area clamping:** Clamped the floating icon, dismiss `✕` circle, result panel bounds/width, and panel scroll height inside safe insets in `OverlayService`.
- **Damage-first sorting:** Valid plays now sort deterministically by computed PopCap quarter-hearts descending, then word length descending, then LLM `score` / original order — preventing bogus `score: 0` values from burying high-damage words.
- **Bogus label cleanup:** Strips contradictory LLM `"invalid"`-style notes and zero-damage labels (`"0"`, `"~0"`, `"0.0"`, `"none"`, `"n/a"`) from plays confirmed valid against the board tiles.

## [v1.2.6] — 2026-12-20
- **Offline Manual Anagram Solver (No API needed):** Added a collapsible **`No API? Manual Anagram Solver (Basic)`** card backed by a bundled `enable1` wordlist (`assets/words.txt.gz`, 170,398 filtered 3–16 letter words, ~435 KB compressed).
- **`QU`-aware & app-switch friendly:** Auto-saves typed board letters (`manual_board_draft`) across app switches (`onPause` / `Calculate Words`), treats `Q` / `QU` as indivisible Bookworm tiles, and returns the top 40 longest matches.
- **Intentionally basic (no damage math):** Manual mode omits heart damage, gem bonuses, hazards, potions, treasures, and enemy effects because it cannot see the board.
- **Docs:** Added a short **Manual Mode vs Vision API** comparison in `README.md` highlighting why a vision API (e.g. NanoGPT, OpenRouter, or a local VLM) is the full experience.

## [v1.2.5] — 2026-12-20
- **In-app Updates & Changelog dropdown:** Added a collapsible **`Updates & Changelog`** card in the app that displays the installed version, fetches this `CHANGELOG.md` straight from GitHub on expand (with a `Refresh` button), and links directly to `CHANGELOG.md` and **Releases**.
- **Simpler `README.md`:** Moved detailed release history out of `README.md` into `CHANGELOG.md` and GitHub Release notes.
- **Updated Advanced warning text:** Aligned the prompt schema warning banner with the `v5` schema (`"context"`, `"modifiers"`, `"tiles"`, `"plays"`).

## [v1.2.4] — 2026-12-20
- **Modifier-aware damage math:** Implemented the PopCap *Bookworm Adventures* modifier pipeline (`level %`, additive gems, treasures, Power-Up `+25%` / Power-Down `-25%` cancelling 1:1, weaknesses, enemy armor, and Vol. 2 shields).
- **`FX:` chip & per-card scenarios:** Shows active effects above the grid and compact breakdowns on each card (`potion` / `pwr-dn` on neutral boards; `base · active · arm · shd` when effects are present), `min–max` ranges when effect magnitudes are uncertain, and `~0` when fully blocked.
- **Prompt `v5`:** Added optional structured `"modifiers"` JSON object (plus safe keyword fallback on `"context"` for older prompts).

## [v1.2.3] — 2026-12-20
- **Deterministic PopCap heart-damage math:** Replaced LLM-guessed `"hearts"` values and the old length estimate with the verified *Bookworm Adventures* Vol. 1 & 2 base table computed directly from matched board tiles (letter weights, `Qu = 2.75`, smashed/plagued `= 0`, additive gem bonuses).
- **Tie-breaker sorting:** Sorts valid plays by computed base hearts descending when `score` is omitted or tied.
- **Prompt `v4`:** Stopped asking the LLM to guess `"hearts"` numbers.

## [v1.2.2] — 2026-12-20
- **Advanced prompt dropdown:** Collapsed the raw JSON prompt behind a red-bordered **`Advanced — Only touch if you know what you're doing`** card with a one-time confirmation dialog and schema warning banner.

## [v1.2.1] — 2026-12-20
- **Cross-device capture hardening:** Switched to `WindowMetrics` (API 30+, `getRealMetrics()` fallback on API 26–29), `Configuration.densityDpi`, `DisplayManager.DisplayListener`, and `MediaProjection.Callback.onCapturedContentResize` serialized on the capture handler.

## [v1.2.0] — 2026-12-20
- **Custom vector heart icons:** Added crisp quarter-heart XML vector drawables (`empty`, `1/4`, `1/2`, `3/4`, `full`) and quarter-heart rendering in overlay cards and scan logs.
- **Core overlay:** Floating search icon, drag-to-close `✕` target, OpenAI-compatible vision client, local board validation (`QU`-aware, gem-first), interactive tile highlighting, Scan Log (up to 10 entries), and collapsible sent-image preview.
