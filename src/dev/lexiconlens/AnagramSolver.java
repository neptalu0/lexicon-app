package dev.lexiconlens;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.zip.GZIPInputStream;

/**
 * Lightweight offline dictionary & anagram solver supporting both
 * Bookworm Adventures Vol. 1 and Vol. 2 wordlists.
 *
 * Intentionally does NOT compute heart damage or effects during manual entry,
 * since manual entry has no gem/ailment/treasure/modifier context.
 */
public final class AnagramSolver {
    public static final String GAME_VOL1 = "ba1";
    public static final String GAME_VOL2 = "ba2";

    public static final class WordList {
        public final String gameVersion;
        public final List<String> words;
        public final Set<String> wordSet;

        WordList(String gameVersion, List<String> words, Set<String> wordSet) {
            this.gameVersion = gameVersion;
            this.words = words;
            this.wordSet = wordSet;
        }

        public boolean contains(String word) {
            if (word == null) return false;
            return wordSet.contains(word.trim().toUpperCase(Locale.US));
        }
    }

    public static final class TileMatch {
        public final String word;
        public final Set<Integer> matchedIndices;

        public TileMatch(String word, Set<Integer> matchedIndices) {
            this.word = word;
            this.matchedIndices = matchedIndices;
        }
    }

    public static Set<Integer> matchWordToTiles(String word, List<String> tiles) {
        Set<Integer> matched = new HashSet<>();
        if (word == null || tiles == null || tiles.isEmpty()) return matched;
        String w = word.trim().toUpperCase(Locale.US);
        boolean[] used = new boolean[tiles.size()];
        for (int i = 0; i < w.length(); i++) {
            char c = w.charAt(i);
            int pick = -1;
            if (c == 'Q' && i + 1 < w.length() && w.charAt(i + 1) == 'U') {
                for (int t = 0; t < tiles.size(); t++) {
                    if (!used[t] && "QU".equals(tiles.get(t))) {
                        pick = t;
                        break;
                    }
                }
                i++;
            } else {
                String ch = String.valueOf(c);
                for (int t = 0; t < tiles.size(); t++) {
                    if (!used[t] && ch.equals(tiles.get(t))) {
                        pick = t;
                        break;
                    }
                }
            }
            if (pick < 0) {
                matched.clear();
                return matched;
            }
            used[pick] = true;
            matched.add(pick);
        }
        return matched;
    }

    public static final class Result {
        public final List<String> tiles;
        public final List<String> words;
        public final int totalMatches;

        public Result(List<String> tiles, List<String> words, int totalMatches) {
            this.tiles = tiles;
            this.words = words;
            this.totalMatches = totalMatches;
        }
    }

    private static volatile WordList cachedBa1 = null;
    private static volatile WordList cachedBa2 = null;

    private AnagramSolver() {}

    public static String normalizeGameVersion(String raw) {
        if (GAME_VOL2.equalsIgnoreCase(raw)) return GAME_VOL2;
        return GAME_VOL1;
    }

    public static String assetNameFor(String gameVersion) {
        return GAME_VOL2.equals(normalizeGameVersion(gameVersion))
                ? "words_ba2.txt.gz"
                : "words_ba1.txt.gz";
    }

    public static String displayLabelFor(String gameVersion) {
        return GAME_VOL2.equals(normalizeGameVersion(gameVersion))
                ? "Vol. 2"
                : "Vol. 1";
    }

    public static WordList loadWordList(String gameVersion, InputStream gzipStream) throws IOException {
        String key = normalizeGameVersion(gameVersion);
        WordList local = GAME_VOL2.equals(key) ? cachedBa2 : cachedBa1;
        if (local != null) return local;
        synchronized (AnagramSolver.class) {
            local = GAME_VOL2.equals(key) ? cachedBa2 : cachedBa1;
            if (local != null) return local;
            List<String> list = new ArrayList<>(GAME_VOL2.equals(key) ? 195000 : 155000);
            Set<String> set = new HashSet<>(GAME_VOL2.equals(key) ? 262144 : 210000);
            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(new GZIPInputStream(gzipStream), StandardCharsets.US_ASCII), 16384)) {
                String line;
                while ((line = br.readLine()) != null) {
                    String w = line.trim().toUpperCase(Locale.US);
                    // Vol. 2 can hold 16-tile words with QU (up to 18 chars); allow up to 20.
                    if (w.length() >= 3 && w.length() <= 20) {
                        list.add(w);
                        set.add(w);
                    }
                }
            }
            WordList loaded = new WordList(key, list, set);
            if (GAME_VOL2.equals(key)) {
                cachedBa2 = loaded;
            } else {
                cachedBa1 = loaded;
            }
            return loaded;
        }
    }

    public static List<String> loadDictionary(InputStream gzipStream) throws IOException {
        return loadWordList(GAME_VOL1, gzipStream).words;
    }

    /**
     * Parses free-form manual board entry (spaces/newlines/commas optional).
     * Supports "QU" as a single indivisible tile; bare "Q" is treated as "QU"
     * because every Q tile in Bookworm Adventures is a QU tile.
     */
    public static List<String> parseBoardTiles(String raw) {
        if (raw == null) return Collections.emptyList();
        String up = raw.toUpperCase(Locale.US);
        List<String> tiles = new ArrayList<>();
        String[] parts = up.split("[^A-Z]+");
        for (String part : parts) {
            if (part.isEmpty()) continue;
            for (int i = 0; i < part.length(); i++) {
                char c = part.charAt(i);
                if (c == 'Q' && i + 1 < part.length() && part.charAt(i + 1) == 'U') {
                    tiles.add("QU");
                    i++;
                } else if (c == 'Q') {
                    tiles.add("QU");
                } else if (c >= 'A' && c <= 'Z') {
                    tiles.add(String.valueOf(c));
                }
            }
        }
        return tiles;
    }

    public static Result solve(String rawInput, List<String> dictionary, int limit) {
        List<String> tiles = parseBoardTiles(rawInput);
        if (tiles.isEmpty() || dictionary == null || dictionary.isEmpty()) {
            return new Result(tiles, Collections.<String>emptyList(), 0);
        }
        int[] avail = new int[26];
        int quTiles = 0;
        int totalChars = 0;
        for (String t : tiles) {
            if (t.equals("QU")) {
                quTiles++;
                totalChars += 2;
            } else {
                char c = t.charAt(0);
                if (c >= 'A' && c <= 'Z') {
                    avail[c - 'A']++;
                    totalChars++;
                }
            }
        }
        int maxLen = Math.min(20, totalChars);

        List<String> matches = new ArrayList<>();
        for (int wi = 0; wi < dictionary.size(); wi++) {
            String w = dictionary.get(wi);
            int wlen = w.length();
            if (wlen < 3 || wlen > maxLen) continue;
            if (canSpell(w, avail, quTiles)) {
                matches.add(w);
            }
        }

        Collections.sort(matches, new Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                if (a.length() != b.length()) {
                    return Integer.compare(b.length(), a.length());
                }
                return a.compareTo(b);
            }
        });

        int total = matches.size();
        if (limit > 0 && matches.size() > limit) {
            matches = new ArrayList<>(matches.subList(0, limit));
        }
        return new Result(tiles, matches, total);
    }

    private static boolean canSpell(String word, int[] avail, int quTiles) {
        int[] used = new int[26];
        int quLeft = quTiles;
        for (int i = 0; i < word.length(); i++) {
            char c = word.charAt(i);
            if (c < 'A' || c > 'Z') return false;
            if (c == 'Q') {
                if (quLeft <= 0 || i + 1 >= word.length() || word.charAt(i + 1) != 'U') {
                    return false;
                }
                quLeft--;
                i++;
                continue;
            }
            int idx = c - 'A';
            int next = ++used[idx];
            if (next > avail[idx]) {
                return false;
            }
        }
        return true;
    }
}
