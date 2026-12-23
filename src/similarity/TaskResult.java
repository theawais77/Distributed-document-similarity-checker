package similarity;

import java.io.Serializable;
import java.util.List;

/** A worker's answer to one task. */
public sealed interface TaskResult extends Serializable {

    record Read(ExtractedText extracted, List<Fingerprint> fingerprints) implements TaskResult {
    }

    record Match(List<PairCount> pairs) implements TaskResult {
    }

    /** Two documents, by number, and how many fingerprints they share in one partition. */
    record PairCount(int first, int second, int shared) implements Serializable {
    }
}
