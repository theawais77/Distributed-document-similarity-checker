package similarity;

import java.io.Serializable;

/** The hash of one short piece of text, and where that piece starts and ends in the extracted text. */
public record Fingerprint(long hash, int start, int end) implements Serializable {
}
