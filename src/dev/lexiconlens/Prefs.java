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

    public static final int CURRENT_PROMPT_VERSION = 3;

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
            + "  \"context\": \"short 1-line summary (enemy, HP, buffs/debuffs, hazards)\",\n"
            + "  \"tiles\": [\n"
            + "    [\"E\", \"R\", \"E\", \"S\"],\n"
            + "    [\"R\", \"L\", \"D\", \"I\"],\n"
            + "    [\"O\", \"O\", \"U\", \"O\"],\n"
            + "    [\"N\", \"E:ruby\", \"M\", \"H\"]\n"
            + "  ],\n"
            + "  \"plays\": [\n"
            + "    {\"word\": \"HORSEMEN\", \"score\": 95, \"hearts\": 4.5, \"dmg\": \"~lethal\", \"note\": \"Uses ruby E; lethal overkill\"},\n"
            + "    {\"word\": \"REMORSE\", \"score\": 82, \"hearts\": 3.75, \"dmg\": \"7+ruby\", \"note\": \"Shorter but uses ruby E\"}\n"
            + "  ]\n"
            + "}\n\n"
            + "Rules:\n"
            + "- Read EVERY row/column of the tile grid carefully (usually 4x4; 'QU' is one tile). Mark special tiles as \"LETTER:tag\" (ruby, garnet, emerald, sapphire, amethyst, diamond, crystal, gold, burn, plague, poison, lock, smash, freeze, etc.). Plain tiles are just \"LETTER\".\n"
            + "- Only include standard English words (no proper nouns, no abbreviations) that can be spelled from the exact tiles above. Each tile instance can be used at most once (tiles do NOT need to be adjacent). Do NOT include invalid candidates.\n"
            + "- Rank plays highest EFFECTIVE IMPACT/DAMAGE first (integer score 0-100). A shorter word using gem/power tiles or high-value letters (J,K,Q,V,W,X,Y,Z) should rank above a longer plain word if it hits harder; also factor in clearing/avoiding hazards.\n"
            + "- Include \"hearts\" as the estimated damage in hearts rounded to the nearest quarter (0.25, 0.5, 0.75, etc., e.g. 4.5 for 4 1/2 hearts) so the app can render heart icons. Return up to 8 verified valid plays. Keep note concise (<= 60 chars). Never claim exact certainty on HP — use labels like \"~lethal\" in \"dmg\" when relevant.\n"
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
