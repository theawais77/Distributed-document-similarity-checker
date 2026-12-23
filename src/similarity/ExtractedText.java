package similarity;

import java.io.Serializable;

/** The plain text taken from one file, and how well the file could be read. */
public record ExtractedText(Status status, String text, String note) implements Serializable {

    public enum Status {
        READ("Read"),
        PARTLY_READ("Partly read"),
        NEEDS_OCR("Needs OCR"),
        UNREADABLE("Unreadable"),
        TOO_SHORT("Too short");

        private final String label;

        Status(String label) {
            this.label = label;
        }

        /** Only these files take part in the comparison. */
        public boolean isComparable() {
            return this == READ || this == PARTLY_READ;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    static ExtractedText read(String text) {
        return new ExtractedText(Status.READ, text, "");
    }

    static ExtractedText failed(Status status, String note) {
        return new ExtractedText(status, "", note);
    }
}
