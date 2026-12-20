package dev.lexiconlens;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.zip.GZIPInputStream;

/**
 * Lightweight offline anagram solver for manual board entry (no vision API required).
 * Intentionally does NOT compute heart damage or effects since manual entry has no
 * gem/ailment/treasure/modifier context.
 */
public final class AnagramSolver {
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

    private static volatile List<String> cachedWords = null;

    private AnagramSolver() {}

    public static List<String> loadDictionary(InputStream gzipStream) throws IOException {
        List<String> local = cachedWords;
        if (local != null) return local;
        synchronized (AnagramSolver.class) {
            if (cachedWords != null) return cachedWords;
            List<String> list = new ArrayList<>(175000);
            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(new GZIPInputStream(gzipStream), StandardCharsets.US_ASCII), 16384)) {
                String line;
                while ((line = br.readLine()) != null) {
                    String w = line.trim();
                    if (w.length() >= 3 && w.length() <= 16) {
                        list.add(w);
                    }
                }
            }
            cachedWords = list;
            return list;
        }
    }

    /**
     * Parses free-form manual board entry (spaces/newlines/commas optional).
     * Supports "QU" as a single indivisible tile (so typing "QU" or "Q" inside "Q U I T"
     * keeps QU together if entered as "QU", while "QUIT" splits into Q+U+I+T unless
     * written "QU I T" or "Q" is treated as QU automatically when user types bare "Q").
     */
    public static List<String> parseBoardTiles(String raw) {
        if (raw == null) return Collections.emptyList();
        String up = raw.toUpperCase(Locale.US);
        List<String> tiles = new ArrayList<>();
        // If user used separators (whitespace/commas/slashes), respect multi-char "QU" token directly.
        String[] parts = up.split("[^A-Z]+");
        for (String part : parts) {
            if (part.isEmpty()) continue;
            for (int i = 0; i < part.length(); i++) {
                char c = part.charAt(i);
                if (c == 'Q' && i + 1 < part.length() && part.charAt(i + 1) == 'U') {
                    tiles.add("QU");
                    i++;
                } else if (c == 'Q') {
                    // In Bookworm Adventures, Q tiles are always QU.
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
        int maxLen = Math.min(16, totalChars);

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
                // Every Q tile in Bookworm Adventures is indivisible "QU".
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
        // Note: unused QU tiles are fine; we never split a QU tile into standalone U either.
        return true;
    }
}
