package similarity;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The winnowing algorithm (Schleimer, Wilkerson and Aiken, 2003).
 *
 * 1. Keep only letters and digits, in lower case, so layout differences do not matter.
 * 2. Hash every overlapping piece of PIECE_LENGTH characters.
 * 3. Slide a window over the hashes and keep the smallest hash in each window.
 *
 * Two texts that share at least PIECE_LENGTH + WINDOW - 1 = 34 of these characters in a row
 * always share a fingerprint.
 */
final class Fingerprinter {

    static final int PIECE_LENGTH = 25;
    static final int WINDOW = 10;
    private static final long BASE = 1_000_003;

    private Fingerprinter() {
    }

    /** Returns each selected hash once. The list is empty if the text is too short. */
    static List<Fingerprint> fingerprint(String text) {
        StringBuilder clean = new StringBuilder();
        List<Integer> positions = new ArrayList<>(); // clean index -> index in the original text
        clean(text, clean, positions);

        List<Fingerprint> selected = new ArrayList<>();
        if (clean.length() < PIECE_LENGTH) {
            return selected;
        }
        long[] hashes = hashPieces(clean);
        Set<Long> seen = new HashSet<>();
        int lastSelected = -1;
        int lastWindowStart = Math.max(0, hashes.length - WINDOW);
        for (int windowStart = 0; windowStart <= lastWindowStart; windowStart++) {
            int smallest = windowStart;
            for (int i = windowStart; i < Math.min(windowStart + WINDOW, hashes.length); i++) {
                if (hashes[i] <= hashes[smallest]) { // on a tie, keep the rightmost
                    smallest = i;
                }
            }
            if (smallest != lastSelected) {
                lastSelected = smallest;
                if (seen.add(hashes[smallest])) {
                    int start = positions.get(smallest);
                    int end = positions.get(smallest + PIECE_LENGTH - 1) + 1;
                    selected.add(new Fingerprint(hashes[smallest], start, end));
                }
            }
        }
        return selected;
    }

    /** Also splits joined letters and removes accents, which PDF and Word files store differently. */
    private static void clean(String text, StringBuilder clean, List<Integer> positions) {
        for (int i = 0; i < text.length(); i++) {
            char original = text.charAt(i);
            String simple = original < 128 ? String.valueOf(original)
                    : Normalizer.normalize(String.valueOf(original), Normalizer.Form.NFKD);
            for (char c : simple.toCharArray()) {
                if (Character.isLetterOrDigit(c)) {
                    clean.append(Character.toLowerCase(c));
                    positions.add(i);
                }
            }
        }
    }

    /** Rolling hash: each hash is made from the previous one by removing a character and adding one. */
    private static long[] hashPieces(CharSequence text) {
        long highestPower = 1;
        for (int i = 1; i < PIECE_LENGTH; i++) {
            highestPower *= BASE;
        }
        long[] hashes = new long[text.length() - PIECE_LENGTH + 1];
        long hash = 0;
        for (int i = 0; i < text.length(); i++) {
            if (i >= PIECE_LENGTH) {
                hash -= text.charAt(i - PIECE_LENGTH) * highestPower;
            }
            hash = hash * BASE + text.charAt(i);
            if (i >= PIECE_LENGTH - 1) {
                hashes[i - PIECE_LENGTH + 1] = hash;
            }
        }
        return hashes;
    }
}
