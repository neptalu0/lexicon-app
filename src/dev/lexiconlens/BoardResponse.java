package dev.lexiconlens;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class BoardResponse {
    public static final class Tile {
        public final String letter; // uppercase, e.g. "E" or "QU"
        public final String tag;    // lowercase normalized, e.g. "ruby", "emerald", "burn", ""
        public final int row;
        public final int col;

        public Tile(String letter, String tag, int row, int col) {
            this.letter = letter;
            this.tag = tag == null ? "" : tag;
            this.row = row;
            this.col = col;
        }

        public boolean isSpecial() {
            return !tag.isEmpty() && !tag.equals("normal") && !tag.equals("plain") && !tag.equals("none");
        }

        public boolean isHazard() {
            return tag.contains("burn") || tag.contains("fire")
                    || tag.contains("plague") || tag.contains("poison") || tag.contains("toxic")
                    || tag.contains("smash") || tag.contains("crack")
                    || tag.contains("lock") || tag.contains("chain")
                    || tag.contains("freeze") || tag.contains("ice") || tag.contains("frost")
                    || tag.contains("curse") || tag.contains("doom") || tag.contains("hazard");
        }

        public boolean isGemOrPower() {
            return isSpecial() && !isHazard();
        }
    }

    public static final class Play {
        public final String word;
        public final String note;
        public final String dmg;
        public final double hearts; // base hearts damage (rounded to nearest 0.25), -1 if unknown
        public final boolean heartsEstimated; // true when computed from tile grid or uncertain modifiers
        public final int score; // -1 if unspecified
        public final int aiOrder;
        public final boolean valid;
        public final String invalidReason;
        public final Set<Integer> matchedTileIndices; // flat indices into tiles list
        public final List<String> matchedSpecialTags;
        public final boolean usesGem;
        public final boolean usesHazard;

        public Play(
                String word,
                String note,
                String dmg,
                double hearts,
                boolean heartsEstimated,
                int score,
                int aiOrder,
                boolean valid,
                String invalidReason,
                Set<Integer> matchedTileIndices,
                List<String> matchedSpecialTags,
                boolean usesGem,
                boolean usesHazard
        ) {
            this.word = word;
            this.note = note;
            this.dmg = dmg;
            this.hearts = hearts;
            this.heartsEstimated = heartsEstimated;
            this.score = score;
            this.aiOrder = aiOrder;
            this.valid = valid;
            this.invalidReason = invalidReason;
            this.matchedTileIndices = matchedTileIndices;
            this.matchedSpecialTags = matchedSpecialTags;
            this.usesGem = usesGem;
            this.usesHazard = usesHazard;
        }

        public int heartsInQuarters() {
            if (hearts <= 0) return -1;
            return (int) Math.round(hearts * 4.0);
        }
    }

    public final String context;
    public final List<Tile> tiles;
    public final int cols;
    public final int rows;
    public final List<Play> validPlays;
    public final List<Play> invalidPlays;
    public final int maxValidLength;
    public final String rawText;

    private BoardResponse(
            String context,
            List<Tile> tiles,
            int rows,
            int cols,
            List<Play> validPlays,
            List<Play> invalidPlays,
            int maxValidLength,
            String rawText
    ) {
        this.context = context;
        this.tiles = tiles;
        this.rows = rows;
        this.cols = cols;
        this.validPlays = validPlays;
        this.invalidPlays = invalidPlays;
        this.maxValidLength = maxValidLength;
        this.rawText = rawText;
    }

    public static BoardResponse parse(String rawText) {
        if (rawText == null || rawText.trim().isEmpty()) {
            return null;
        }
        String jsonStr = extractJsonObject(rawText);
        if (jsonStr == null) {
            return null;
        }
        try {
            JSONObject root = new JSONObject(jsonStr);
            if (!root.has("tiles") && !root.has("plays")) {
                return null;
            }

            String context = optStringClean(root, "context");
            if (context.isEmpty()) {
                context = optStringClean(root, "combat_context");
            }

            List<Tile> tiles = new ArrayList<>();
            int[] dims = new int[]{0, 0};
            JSONArray tilesArr = root.optJSONArray("tiles");
            if (tilesArr != null) {
                parseTilesArray(tilesArr, tiles, dims);
            }

            boolean hasBoard = !tiles.isEmpty();
            List<Play> valid = new ArrayList<>();
            List<Play> invalid = new ArrayList<>();
            Set<String> seenWords = new HashSet<>();
            boolean anyScore = false;

            JSONArray playsArr = root.optJSONArray("plays");
            if (playsArr != null) {
                for (int i = 0; i < playsArr.length(); i++) {
                    Object elem = playsArr.opt(i);
                    String word = "";
                    String note = "";
                    String dmg = "";
                    double hearts = -1.0;
                    int score = -1;

                    if (elem instanceof JSONObject) {
                        JSONObject o = (JSONObject) elem;
                        word = optStringClean(o, "word");
                        note = optStringClean(o, "note");
                        if (note.isEmpty()) note = optStringClean(o, "why");
                        dmg = optStringClean(o, "dmg");
                        if (dmg.isEmpty()) dmg = optStringClean(o, "power");
                        hearts = parseHeartsValue(o, dmg);
                        if (o.has("score") && !o.isNull("score")) {
                            score = o.optInt("score", -1);
                            if (score >= 0) anyScore = true;
                        }
                    } else if (elem instanceof String) {
                        word = ((String) elem).trim();
                    }

                    word = normalizeWord(word);
                    if (word.isEmpty() || !seenWords.add(word)) {
                        continue;
                    }

                    if (!hasBoard) {
                        valid.add(new Play(
                                word, note, dmg, hearts, false, score, i,
                                true, "", Collections.<Integer>emptySet(),
                                Collections.<String>emptyList(), false, false
                        ));
                        continue;
                    }

                    MatchResult mr = matchWordToTiles(word, tiles);
                    if (mr.valid) {
        boolean usesGem = false;
                        boolean usesHazard = false;
                        List<String> specialTags = new ArrayList<>();
                        List<Tile> matchedTiles = new ArrayList<>(mr.tileIndices.size());
                        for (int idx : mr.tileIndices) {
                            Tile t = tiles.get(idx);
                            matchedTiles.add(t);
                            if (t.isSpecial()) {
                                specialTags.add(t.tag);
                                if (t.isGemOrPower()) usesGem = true;
                                if (t.isHazard()) usesHazard = true;
                            }
                        }
                        // Compute deterministic PopCap base damage from validated tiles (always authoritative over
                        // any LLM-guessed "hearts" field). Mark as estimated (~) because Lex level %, potions,
                        // treasures, weaknesses, and enemy armor are outside the tile grid.
                        double boardHearts = estimateHeartsFromMatchedTiles(matchedTiles);
                        boolean estimated = false;
                        if (boardHearts > 0) {
                            hearts = boardHearts;
                            estimated = true;
                        } else if (hearts > 0) {
                            estimated = true;
                        }
                        valid.add(new Play(
                                word, note, dmg, hearts, estimated, score, i,
                                true, "", mr.tileIndices, specialTags, usesGem, usesHazard
                        ));
                    } else {
                        invalid.add(new Play(
                                word, note, dmg, hearts, false, score, i,
                                false, mr.reason, Collections.<Integer>emptySet(),
                                Collections.<String>emptyList(), false, false
                        ));
                    }
                }
            }

            if (valid.isEmpty() && invalid.isEmpty() && tiles.isEmpty()) {
                return null;
            }

            final boolean sortByScore = anyScore;
            Collections.sort(valid, new Comparator<Play>() {
                @Override
                public int compare(Play a, Play b) {
                    if (sortByScore && a.score != b.score) {
                        return Integer.compare(b.score, a.score);
                    }
                    int qa = a.heartsInQuarters();
                    int qb = b.heartsInQuarters();
                    if (qa != qb) {
                        return Integer.compare(qb, qa);
                    }
                    return Integer.compare(a.aiOrder, b.aiOrder);
                }
            });

            int maxLen = 0;
            for (Play p : valid) {
                if (p.word.length() > maxLen) maxLen = p.word.length();
            }

            return new BoardResponse(context, tiles, dims[0], dims[1], valid, invalid, maxLen, rawText);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public String toCopyText() {
        StringBuilder sb = new StringBuilder();
        if (!context.isEmpty()) {
            sb.append(context).append('\n');
        }
        for (int i = 0; i < validPlays.size(); i++) {
            Play p = validPlays.get(i);
            sb.append(i + 1).append(". ").append(p.word)
                    .append(" (").append(p.word.length()).append(')');
            String heartStr = formatHearts(p.heartsInQuarters());
            if (!heartStr.isEmpty()) {
                sb.append(" [").append(p.heartsEstimated ? "~" : "").append(heartStr).append(" hearts]");
            } else if (!p.dmg.isEmpty()) {
                sb.append(" [").append(p.dmg).append(']');
            }
            if (!p.note.isEmpty()) sb.append(" - ").append(p.note);
            sb.append('\n');
        }
        return sb.toString().trim();
    }

    public static String formatHearts(int quarters) {
        if (quarters <= 0) return "";
        int whole = quarters / 4;
        int rem = quarters % 4;
        if (rem == 0) return String.valueOf(whole);
        String frac = (rem == 1) ? "1/4" : (rem == 2 ? "1/2" : "3/4");
        return whole > 0 ? (whole + " " + frac) : frac;
    }

    private static final Pattern MIXED_FRAC_PATTERN = Pattern.compile(
            "(?:~|\\b)(\\d+)\\s+(?:and\\s+)?([1-3])\\s*/\\s*4\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern MIXED_HALF_PATTERN = Pattern.compile(
            "(?:~|\\b)(\\d+)\\s+(?:and\\s+)?1\\s*/\\s*2\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern SIMPLE_FRAC_PATTERN = Pattern.compile(
            "(?:~|\\b)([1-3])\\s*/\\s*(2|4)\\b");
    private static final Pattern DECIMAL_HEART_PATTERN = Pattern.compile(
            "(?:~|\\b)(\\d+(?:\\.\\d+)?)\\s*(?:hearts?|hp|❤|♥)", Pattern.CASE_INSENSITIVE);
    private static final Pattern BARE_DECIMAL_PATTERN = Pattern.compile(
            "(?:~|\\b)(\\d+(?:\\.\\d+)?)\\b");

    private static double parseHeartsValue(JSONObject o, String dmgText) {
        String[] numKeys = new String[]{"hearts", "heart_dmg", "heartDmg", "est_hearts", "damage_hearts"};
        for (String key : numKeys) {
            if (!o.has(key) || o.isNull(key)) continue;
            Object raw = o.opt(key);
            if (raw instanceof Number) {
                double v = ((Number) raw).doubleValue();
                if (v > 0 && v <= 50) return roundQuarter(v);
            } else if (raw instanceof String) {
                double v = parseHeartsFromString((String) raw, true);
                if (v > 0) return v;
            }
        }
        // Fallback: parse explicit heart notation inside "dmg" (e.g. "4.5 hearts", "3 1/2", "2.75❤")
        if (dmgText != null && !dmgText.isEmpty()) {
            double v = parseHeartsFromString(dmgText, false);
            if (v > 0) return v;
        }
        return -1.0;
    }

    public static double parseHeartsFromString(String s, boolean allowBareNumber) {
        if (s == null) return -1.0;
        String clean = s.trim();
        if (clean.isEmpty()) return -1.0;
        // Replace unicode fraction glyphs
        clean = clean.replace("¼", " 1/4 ").replace("½", " 1/2 ").replace("¾", " 3/4 ");
        clean = clean.replaceAll("\\s+", " ").trim();

        String low = clean.toLowerCase(Locale.US);
        boolean mentionsHeart = low.contains("heart") || low.contains("hp")
                || clean.contains("❤") || clean.contains("♥");

        // Handle unicode-only values like "½" or "4½" without accidentally grabbing unrelated numbers
        Matcher m = MIXED_FRAC_PATTERN.matcher(clean);
        if (m.find() && (allowBareNumber || mentionsHeart || clean.equals(m.group(0).trim()) || clean.contains("and"))) {
            double whole = Double.parseDouble(m.group(1));
            double num = Double.parseDouble(m.group(2));
            double v = roundQuarter(whole + num / 4.0);
            return (v > 0 && v <= 50) ? v : -1.0;
        }
        m = MIXED_HALF_PATTERN.matcher(clean);
        if (m.find() && (allowBareNumber || mentionsHeart || clean.equals(m.group(0).trim()) || clean.contains("and"))) {
            double whole = Double.parseDouble(m.group(1));
            double v = roundQuarter(whole + 0.5);
            return (v > 0 && v <= 50) ? v : -1.0;
        }
        m = SIMPLE_FRAC_PATTERN.matcher(clean);
        if (m.find() && (allowBareNumber || mentionsHeart || clean.equals(m.group(0).trim()))) {
            double num = Double.parseDouble(m.group(1));
            double den = Double.parseDouble(m.group(2));
            double v = roundQuarter(num / den);
            return (v > 0 && v <= 50) ? v : -1.0;
        }
        if (mentionsHeart) {
            m = DECIMAL_HEART_PATTERN.matcher(clean);
            if (m.find()) {
                try {
                    double v = Double.parseDouble(m.group(1));
                    if (v > 0 && v <= 50) return roundQuarter(v);
                } catch (Throwable ignored) {}
            }
        } else if (allowBareNumber) {
            m = BARE_DECIMAL_PATTERN.matcher(clean);
            if (m.find()) {
                try {
                    double v = Double.parseDouble(m.group(1));
                    if (v > 0 && v <= 50) return roundQuarter(v);
                } catch (Throwable ignored) {}
            }
        }
        return -1.0;
    }

    private static double roundQuarter(double v) {
        return Math.round(v * 4.0) / 4.0;
    }

    // Exact PopCap Bookworm Adventures (Vol. 1 & 2) base damage table in quarter-hearts,
    // indexed by rounded effective word weight clamped to [2, 16]:
    //   2->1/4, 3->1/2, 4->3/4, 5->1, 6->1 1/2, 7->2, 8->2 3/4, 9->3 1/2,
    //   10->4 1/2, 11->5 1/2, 12->6 3/4, 13->8, 14->9 1/2, 15->11, 16->13.
    private static final int[] QUARTER_HEARTS_BY_WEIGHT = new int[]{
            1, 2, 3, 4, 6, 8, 11, 14, 18, 22, 27, 32, 38, 44, 52
    };

    // Deterministic PopCap base damage from validated board tiles (before Lex level %,
    // potions, treasures, weaknesses, and enemy armor).
    public static double estimateHeartsFromMatchedTiles(List<Tile> matchedTiles) {
        if (matchedTiles == null || matchedTiles.isEmpty()) return -1.0;
        double weightSum = 0.0;
        double gemBonusSum = 0.0;
        for (Tile t : matchedTiles) {
            if (isZeroPointHazard(t.tag)) {
                // Smashed/plagued tiles can still spell words but score 0 points and carry no gem.
                continue;
            }
            weightSum += tileLetterWeight(t.letter);
            gemBonusSum += tileGemBonus(t.tag);
        }
        if (weightSum <= 0.0) return -1.0;
        int roundedWeight = (int) Math.floor(weightSum + 0.5);
        int clamped = Math.max(2, Math.min(16, roundedWeight));
        int baseQuarters = QUARTER_HEARTS_BY_WEIGHT[clamped - 2];
        // Verified BWA formula adds ceil(gemBonusSum * baseQuarters) quarter-hearts (additive %).
        // Subtracting 1e-9 guards exact integers (e.g. 0.25 * 20) against IEEE-754 float overshoot.
        int totalQuarters = baseQuarters + (int) Math.ceil(gemBonusSum * baseQuarters - 1e-9);
        return Math.max(0.25, totalQuarters / 4.0);
    }

    private static double tileLetterWeight(String token) {
        if (token == null || token.isEmpty()) return 0.0;
        if (token.equals("QU")) return 2.75;
        char c = token.charAt(0);
        switch (c) {
            case 'B': case 'C': case 'F': case 'H': case 'M': case 'P':
                return 1.25;
            case 'V': case 'W': case 'Y':
                return 1.5;
            case 'J': case 'K': case 'Q':
                return 1.75;
            case 'X': case 'Z':
                return 2.0;
            default:
                return 1.0; // A, D, E, G, I, L, N, O, R, S, T, U
        }
    }

    private static boolean isZeroPointHazard(String tag) {
        if (tag == null || tag.isEmpty()) return false;
        String t = tag.toLowerCase(Locale.US);
        return t.contains("smash") || t.contains("crack")
                || t.contains("plague") || t.contains("poison") || t.contains("toxic");
    }

    private static double tileGemBonus(String tag) {
        if (tag == null || tag.isEmpty()) return 0.0;
        String t = tag.toLowerCase(Locale.US);
        if (t.contains("diamond") || t.contains("white")) return 1.00;
        if (t.contains("crystal")) return 0.50;
        if (t.contains("ruby") || t.contains("red")) return 0.35;
        if (t.contains("garnet") || t.contains("orange")) return 0.30;
        if (t.contains("sapphire") || t.contains("blue")) return 0.25;
        if (t.contains("emerald") || t.contains("green")) return 0.20;
        if (t.contains("amethyst") || t.contains("purple") || t.contains("violet")) return 0.15;
        if (t.contains("topaz")) return 0.10;
        return 0.0;
    }

    private static void parseTilesArray(JSONArray arr, List<Tile> out, int[] dims) {
        if (arr.length() == 0) return;
        Object first = arr.opt(0);
        if (first instanceof JSONArray) {
            int maxCols = 0;
            for (int r = 0; r < arr.length(); r++) {
                JSONArray rowArr = arr.optJSONArray(r);
                if (rowArr == null) continue;
                if (rowArr.length() > maxCols) maxCols = rowArr.length();
                for (int c = 0; c < rowArr.length(); c++) {
                    Tile t = parseSingleTile(rowArr.opt(c), r, c);
                    if (t != null) out.add(t);
                }
            }
            dims[0] = arr.length();
            dims[1] = maxCols;
        } else {
            int count = arr.length();
            int cols = (count == 16) ? 4 : (count == 25 ? 5 : Math.max(1, (int) Math.ceil(Math.sqrt(count))));
            int rows = (count + cols - 1) / cols;
            for (int i = 0; i < count; i++) {
                Tile t = parseSingleTile(arr.opt(i), i / cols, i % cols);
                if (t != null) out.add(t);
            }
            dims[0] = rows;
            dims[1] = cols;
        }
    }

    private static final Pattern BRACKET_PATTERN = Pattern.compile("^\\[\\s*([A-Za-z]+)\\s*\\](.*)$");

    private static Tile parseSingleTile(Object obj, int row, int col) {
        if (obj == null) return null;
        if (obj instanceof JSONObject) {
            JSONObject o = (JSONObject) obj;
            String letter = optStringClean(o, "l");
            if (letter.isEmpty()) letter = optStringClean(o, "letter");
            if (letter.isEmpty()) letter = optStringClean(o, "c");
            String tag = optStringClean(o, "t");
            if (tag.isEmpty()) tag = optStringClean(o, "type");
            if (tag.isEmpty()) tag = optStringClean(o, "special");
            if (tag.isEmpty()) tag = optStringClean(o, "tag");
            letter = cleanLetter(letter);
            if (letter.isEmpty()) return null;
            return new Tile(letter, normalizeTag(tag), row, col);
        }
        if (obj instanceof String) {
            String s = ((String) obj).trim();
            if (s.isEmpty()) return null;
            String tag = "";
            String letter = s;

            int colon = s.indexOf(':');
            if (colon > 0) {
                letter = s.substring(0, colon).trim();
                tag = s.substring(colon + 1).trim();
            }
            Matcher m = BRACKET_PATTERN.matcher(letter);
            if (m.matches()) {
                letter = m.group(1);
                String rest = m.group(2).trim();
                if (tag.isEmpty()) {
                    tag = rest.isEmpty() ? "special" : rest;
                }
            }
            letter = cleanLetter(letter);
            if (letter.isEmpty()) return null;
            return new Tile(letter, normalizeTag(tag), row, col);
        }
        return null;
    }

    private static String cleanLetter(String s) {
        String up = s.replaceAll("[^A-Za-z]", "").toUpperCase(Locale.US);
        if (up.isEmpty()) return "";
        if (up.equals("QU") || up.equals("Q")) {
            return up;
        }
        return up.substring(0, 1);
    }

    private static String normalizeTag(String tag) {
        if (tag == null) return "";
        String t = tag.trim().toLowerCase(Locale.US);
        if (t.equals("none") || t.equals("normal") || t.equals("plain") || t.equals("null")) {
            return "";
        }
        return t;
    }

    private static String normalizeWord(String s) {
        return s.replaceAll("[^A-Za-z]", "").toUpperCase(Locale.US);
    }

    private static String optStringClean(JSONObject o, String key) {
        if (!o.has(key) || o.isNull(key)) return "";
        String v = o.optString(key, "");
        return v == null ? "" : v.trim();
    }

    private static String extractJsonObject(String raw) {
        // Strip <think>...</think> blocks emitted by reasoning models.
        String cleaned = raw.replaceAll("(?is)<think>.*?</think>", "").trim();

        // Try direct JSON first.
        if (cleaned.startsWith("{") && cleaned.endsWith("}")) {
            return cleaned;
        }

        // Scan for balanced JSON objects (ignoring braces inside strings); pick the last one
        // that looks like a board/plays object.
        String candidate = null;
        int n = cleaned.length();
        for (int i = 0; i < n; i++) {
            if (cleaned.charAt(i) != '{') continue;
            int end = findMatchingBrace(cleaned, i);
            if (end > i) {
                String slice = cleaned.substring(i, end + 1);
                if (slice.contains("\"plays\"") || slice.contains("\"tiles\"")) {
                    candidate = slice;
                }
                i = end;
            }
        }
        return candidate;
    }

    private static int findMatchingBrace(String s, int start) {
        int depth = 0;
        boolean inStr = false;
        boolean escape = false;
        for (int i = start; i < s.length(); i++) {
            char c = s.charAt(i);
            if (inStr) {
                if (escape) {
                    escape = false;
                } else if (c == '\\') {
                    escape = true;
                } else if (c == '"') {
                    inStr = false;
                }
                continue;
            }
            if (c == '"') {
                inStr = true;
            } else if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;
                if (depth == 0) return i;
            }
        }
        return -1;
    }

    private static final class MatchResult {
        final boolean valid;
        final Set<Integer> tileIndices;
        final String reason;

        MatchResult(boolean valid, Set<Integer> tileIndices, String reason) {
            this.valid = valid;
            this.tileIndices = tileIndices;
            this.reason = reason;
        }
    }

    private static MatchResult matchWordToTiles(String word, List<Tile> tiles) {
        // Group tile indices by token ("E", "QU", "Q", ...), ordered so gem/power tiles are tried first.
        Map<String, List<Integer>> byToken = new HashMap<>();
        for (int i = 0; i < tiles.size(); i++) {
            String tok = tiles.get(i).letter;
            List<Integer> list = byToken.get(tok);
            if (list == null) {
                list = new ArrayList<>();
                byToken.put(tok, list);
            }
            list.add(i);
        }
        for (List<Integer> list : byToken.values()) {
            Collections.sort(list, new Comparator<Integer>() {
                @Override
                public int compare(Integer a, Integer b) {
                    return Integer.compare(tilePriority(tiles.get(b)), tilePriority(tiles.get(a)));
                }
            });
        }

        // Fast exact greedy-with-backtracking matcher that supports QU tiles as 2 chars.
        boolean[] used = new boolean[tiles.size()];
        List<Integer> chosen = new ArrayList<>();
        if (dfsMatch(word, 0, byToken, used, chosen)) {
            return new MatchResult(true, new HashSet<Integer>(chosen), "");
        }

        // Build concise mismatch reason using character frequencies (treating QU as Q+U).
        Map<Character, Integer> avail = new HashMap<>();
        for (Tile t : tiles) {
            for (int k = 0; k < t.letter.length(); k++) {
                char ch = t.letter.charAt(k);
                avail.put(ch, avail.getOrDefault(ch, 0) + 1);
            }
        }
        Map<Character, Integer> need = new HashMap<>();
        for (int k = 0; k < word.length(); k++) {
            char ch = word.charAt(k);
            need.put(ch, need.getOrDefault(ch, 0) + 1);
        }
        for (int k = 0; k < word.length(); k++) {
            char ch = word.charAt(k);
            int have = avail.getOrDefault(ch, 0);
            int want = need.get(ch);
            if (have == 0) {
                return new MatchResult(false, Collections.<Integer>emptySet(), "no " + ch);
            }
            if (want > have) {
                return new MatchResult(false, Collections.<Integer>emptySet(), want + "×" + ch);
            }
        }
        return new MatchResult(false, Collections.<Integer>emptySet(), "tile mismatch");
    }

    private static int tilePriority(Tile t) {
        if (t.isGemOrPower()) return 2;
        if (!t.isSpecial()) return 1;
        return 0; // hazard last when an identical safe tile exists
    }

    private static boolean dfsMatch(
            String word,
            int pos,
            Map<String, List<Integer>> byToken,
            boolean[] used,
            List<Integer> chosen
    ) {
        if (pos == word.length()) return true;

        // Try 2-char token ("QU") first when available.
        if (pos + 2 <= word.length()) {
            String two = word.substring(pos, pos + 2);
            List<Integer> cands2 = byToken.get(two);
            if (cands2 != null) {
                for (int idx : cands2) {
                    if (used[idx]) continue;
                    used[idx] = true;
                    chosen.add(idx);
                    if (dfsMatch(word, pos + 2, byToken, used, chosen)) return true;
                    chosen.remove(chosen.size() - 1);
                    used[idx] = false;
                    break; // identical priority tiles are interchangeable
                }
            }
        }

        String one = word.substring(pos, pos + 1);
        List<Integer> cands1 = byToken.get(one);
        if (cands1 != null) {
            for (int idx : cands1) {
                if (used[idx]) continue;
                used[idx] = true;
                chosen.add(idx);
                if (dfsMatch(word, pos + 1, byToken, used, chosen)) return true;
                chosen.remove(chosen.size() - 1);
                used[idx] = false;
                break;
            }
        }
        return false;
    }

    public static int tileBorderColor(Tile t) {
        String tag = t.tag;
        if (tag.contains("ruby") || tag.contains("garnet") || tag.contains("red")) return 0xFFE84855;
        if (tag.contains("emerald") || tag.contains("green")) return 0xFF3CCF70;
        if (tag.contains("sapphire") || tag.contains("blue")) return 0xFF4EA8FF;
        if (tag.contains("amethyst") || tag.contains("purple") || tag.contains("violet")) return 0xFFB86BFF;
        if (tag.contains("diamond") || tag.contains("white")) return 0xFFEDF6FF;
        if (tag.contains("crystal") || tag.contains("cyan") || tag.contains("teal")) return 0xFF42E2E8;
        if (tag.contains("gold") || tag.contains("yellow")) return 0xFFFFCA3A;
        if (tag.contains("burn") || tag.contains("fire")) return 0xFFFF7B29;
        if (tag.contains("plague") || tag.contains("poison") || tag.contains("toxic")) return 0xFFA3D929;
        if (tag.contains("freeze") || tag.contains("ice") || tag.contains("frost")) return 0xFF8BE0FF;
        if (tag.contains("lock") || tag.contains("smash") || tag.contains("crack") || tag.contains("curse")) return 0xFF9E8A78;
        if (t.isSpecial()) return 0xFFF0B849;
        return 0xFF5A4933;
    }

    public static int tileFillColor(Tile t) {
        if (!t.isSpecial()) return 0xFF282119;
        int border = tileBorderColor(t);
        int r = (border >> 16) & 0xFF;
        int g = (border >> 8) & 0xFF;
        int b = border & 0xFF;
        return 0xFF000000 | ((r / 3) << 16) | ((g / 3) << 8) | (b / 3);
    }
}
