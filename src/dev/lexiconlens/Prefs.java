package dev.lexiconlens;

import android.content.Context;
import android.content.SharedPreferences;

public final class Prefs {
    public static final String PREF_NAME = "lexicon_lens_prefs";
    public static final String KEY_BASE_URL = "base_url";
    public static final String KEY_API_KEY = "api_key";
    public static final String KEY_MODEL = "model";
    public static final String KEY_PROMPT = "prompt";
    public static final String KEY_MAX_WIDTH = "max_width";
    public static final String KEY_MAX_TOKENS = "max_tokens";
    public static final String KEY_TEMPERATURE = "temperature";
    public static final String KEY_PROMPT_VERSION = "prompt_version";
    public static final String KEY_GAME_VERSION = "game_version";
    public static final String KEY_MANUAL_DRAFT = "manual_board_draft";

    public static final String GAME_VOL1 = AnagramSolver.GAME_VOL1;
    public static final String GAME_VOL2 = AnagramSolver.GAME_VOL2;

    public static final int CURRENT_PROMPT_VERSION = 6;

    public static final String DEFAULT_BASE_URL = "https://api.openai.com/v1";
    public static final String DEFAULT_MODEL = "gpt-4o-mini";
    public static final int DEFAULT_MAX_WIDTH = 1280;
    public static final int DEFAULT_MAX_TOKENS = 1600;
    public static final float DEFAULT_TEMPERATURE = 0.1f;

    public static final String DEFAULT_PROMPT =
            "You are a tactical Bookworm Adventures assistant reading a live game screenshot.\n"
            + "Return ONLY a single valid JSON object. No markdown fences, no prose outside JSON, no self-corrections or rejected words.\n\n"
            + "Schema:\n"
            + "{\n"
            + "  \"status\": \"ok\",\n"
            + "  \"error\": \"\",\n"
            + "  \"context\": \"short 1-line summary (enemy, HP, buffs/debuffs, hazards)\",\n"
            + "  \"modifiers\": {\n"
            + "    \"lex_power_pct\": 0,\n"
            + "    \"power_up\": 0,\n"
            + "    \"power_down\": 0,\n"
            + "    \"enemy_armor\": \"none\",\n"
            + "    \"enemy_armor_hearts\": 0,\n"
            + "    \"enemy_shield_hearts\": 0,\n"
            + "    \"enemy_weakness_mult\": 1.0,\n"
            + "    \"treasure_mult\": 1.0,\n"
            + "    \"uncertain\": false,\n"
            + "    \"summary\": \"\"\n"
            + "  },\n"
            + "  \"tiles\": [\n"
            + "    [\"E\", \"R\", \"E\", \"S\"],\n"
            + "    [\"R\", \"L\", \"D\", \"I\"],\n"
            + "    [\"O\", \"O\", \"U\", \"O\"],\n"
            + "    [\"N\", \"E:ruby\", \"M\", \"H\"]\n"
            + "  ],\n"
            + "  \"plays\": [\n"
            + "    {\"word\": \"HORSEMEN\", \"score\": 95, \"dmg\": \"8+ruby\", \"note\": \"Uses ruby E; base ~4 3/4 before level bonus\"},\n"
            + "    {\"word\": \"REMORSE\", \"score\": 82, \"dmg\": \"7+ruby\", \"note\": \"Shorter but uses ruby E\"}\n"
            + "  ]\n"
            + "}\n\n"
            + "Rules:\n"
            + "- STRICT VISIBILITY GUARD (CHECK FIRST): Before reading words or guessing any letter, inspect the entire tile grid. If ANY tile is hidden, covered, cut off, overlapped, blurry, or unreadable (for example by a hint/tutorial popup, dialog box, tooltip, enemy/effect overlay, animation, or a non-board screen), DO NOT guess missing letters and DO NOT calculate any words. Return ONLY:\n"
            + "  {\"status\":\"blocked\",\"error\":\"short reason (e.g. Hint dialog covers part of the tile grid)\",\"context\":\"\",\"tiles\":[],\"plays\":[]}\n"
            + "- Never output \"?\", blank slots, or guessed/hallucinated letters in \"tiles\". Only emit \"status\": \"ok\" when all 16 tiles of the 4x4 board are clearly readable.\n"
            + "- Read EVERY row/column of the tile grid carefully (usually 4x4; 'QU' is one tile). Mark special tiles as \"LETTER:tag\" (ruby, garnet, emerald, sapphire, amethyst, diamond, crystal, burn, plague, poison, lock, smash, freeze, etc.). Plain tiles are just \"LETTER\".\n"
            + "- Only include standard English words (no proper nouns, no abbreviations) that can be spelled from the exact tiles above. Each tile instance can be used at most once (tiles do NOT need to be adjacent). Do NOT include invalid candidates.\n"
            + "- Rank plays highest EFFECTIVE IMPACT/DAMAGE first (integer score 0-100). A shorter word using gem/power tiles or high-value letters (J,K,Q,V,W,X,Y,Z) should rank above a longer plain word if it hits harder; also factor in clearing/avoiding hazards.\n"
            + "- Populate \"modifiers\" strictly from visible battle state (omit or leave neutral if not shown): power_up / power_down stack counts on Lex (Power-Up Potion / buff vs Power-Down debuff), enemy_armor (\"none\"|\"light\"|\"medium\"|\"heavy\") or enemy_armor_hearts, enemy_shield_hearts (absorbing/reflecting shield), lex_power_pct (0 if unknown), enemy_weakness_mult (1.0 unless known), treasure_mult (1.0 unless known), and set uncertain=true when a visible buff/armor/shield magnitude isn't exact.\n"
            + "- Return up to 8 verified valid plays. Keep note concise (<= 60 chars). Do NOT guess heart damage numbers — the app computes exact base PopCap heart damage and potion/debuff/armor outcomes locally from \"tiles\" + \"modifiers\". Never claim exact certainty on kills — write \"~lethal\" in \"dmg\" only if it clearly beats enemy HP.\n"
            + "- Note: the app independently validates every word against your \"tiles\" grid and highlights the tiles visually, so double-check every single letter count before replying.";

    private Prefs() {}

    public static SharedPreferences of(Context ctx) {
        return ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public static String getBaseUrl(Context ctx) {
        return of(ctx).getString(KEY_BASE_URL, DEFAULT_BASE_URL).trim();
    }

    public static String getApiKey(Context ctx) {
        return of(ctx).getString(KEY_API_KEY, "").trim();
    }

    public static String getModel(Context ctx) {
        return of(ctx).getString(KEY_MODEL, DEFAULT_MODEL).trim();
    }

    public static String getPrompt(Context ctx) {
        String p = of(ctx).getString(KEY_PROMPT, DEFAULT_PROMPT);
        return (p == null || p.trim().isEmpty()) ? DEFAULT_PROMPT : p.trim();
    }

    public static boolean isUsingLegacyDefaultPrompt(Context ctx) {
        SharedPreferences sp = of(ctx);
        int ver = sp.getInt(KEY_PROMPT_VERSION, 1);
        return ver < CURRENT_PROMPT_VERSION;
    }

    public static int getMaxWidth(Context ctx) {
        int v = of(ctx).getInt(KEY_MAX_WIDTH, DEFAULT_MAX_WIDTH);
        return Math.max(512, Math.min(2400, v));
    }

    public static int getMaxTokens(Context ctx) {
        int v = of(ctx).getInt(KEY_MAX_TOKENS, DEFAULT_MAX_TOKENS);
        return Math.max(256, Math.min(8192, v));
    }

    public static float getTemperature(Context ctx) {
        float v = of(ctx).getFloat(KEY_TEMPERATURE, DEFAULT_TEMPERATURE);
        if (Float.isNaN(v) || Float.isInfinite(v)) return DEFAULT_TEMPERATURE;
        return Math.max(0f, Math.min(2f, v));
    }

    public static String getGameVersion(Context ctx) {
        String raw = of(ctx).getString(KEY_GAME_VERSION, GAME_VOL1);
        return AnagramSolver.normalizeGameVersion(raw);
    }

    public static void setGameVersion(Context ctx, String version) {
        of(ctx).edit().putString(KEY_GAME_VERSION, AnagramSolver.normalizeGameVersion(version)).apply();
    }

    public static String getManualDraft(Context ctx) {
        String raw = of(ctx).getString(KEY_MANUAL_DRAFT, "");
        return raw == null ? "" : raw;
    }

    public static void setManualDraft(Context ctx, String draft) {
        of(ctx).edit().putString(KEY_MANUAL_DRAFT, draft == null ? "" : draft).apply();
    }

    public static void save(
            Context ctx,
            String baseUrl,
            String apiKey,
            String model,
            String prompt,
            int maxWidth,
            int maxTokens,
            float temperature
    ) {
        float clampedTemp = (Float.isNaN(temperature) || Float.isInfinite(temperature))
                ? DEFAULT_TEMPERATURE
                : Math.max(0f, Math.min(2f, temperature));
        of(ctx).edit()
                .putString(KEY_BASE_URL, baseUrl.trim())
                .putString(KEY_API_KEY, apiKey.trim())
                .putString(KEY_MODEL, model.trim())
                .putString(KEY_PROMPT, prompt.trim().isEmpty() ? DEFAULT_PROMPT : prompt.trim())
                .putInt(KEY_MAX_WIDTH, Math.max(512, Math.min(2400, maxWidth)))
                .putInt(KEY_MAX_TOKENS, Math.max(256, Math.min(8192, maxTokens)))
                .putFloat(KEY_TEMPERATURE, clampedTemp)
                .putInt(KEY_PROMPT_VERSION, CURRENT_PROMPT_VERSION)
                .apply();
    }
}
