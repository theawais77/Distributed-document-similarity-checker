package similarity;

import java.util.List;

/** The final result of a job. */
public record Report(List<Document> documents, List<RankedPair> pairs) {

    /** One input file after it has been read. */
    public record Document(String name, ExtractedText extracted, List<Fingerprint> fingerprints) {
    }

    /** Score = shared fingerprints / fingerprints in the smaller document. */
    public record RankedPair(Document first, Document second, int shared) {

        public double score() {
            return (double) shared / Math.min(first.fingerprints().size(), second.fingerprints().size());
        }
    }

    public long possiblePairs() {
        long comparable = documents.stream().filter(d -> d.extracted().status().isComparable()).count();
        return comparable * (comparable - 1) / 2;
    }

    public String toText() {
        StringBuilder text = new StringBuilder(String.format("Files%n"));
        for (Document document : documents) {
            ExtractedText extracted = document.extracted();
            text.append(String.format("  %-12s %-32s %4d fingerprints  %s%n", extracted.status(),
                    document.name(), document.fingerprints().size(), extracted.note()));
        }
        text.append(String.format("%nSimilar pairs, highest first%n"));
        if (pairs.isEmpty()) {
            text.append(String.format("  No shared passages found.%n"));
        }
        for (RankedPair pair : pairs) {
            text.append(String.format("  %5.1f%%  %s  <->  %s  (%d shared)%n", pair.score() * 100,
                    pair.first().name(), pair.second().name(), pair.shared()));
        }
        text.append(String.format("%nPairs examined: %d of %d possible", pairs.size(), possiblePairs()));
        return text.toString();
    }
}
