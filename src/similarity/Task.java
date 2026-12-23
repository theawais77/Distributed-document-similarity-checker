package similarity;

import java.io.Serializable;
import java.util.Map;

/** One unit of work sent to a worker. */
public sealed interface Task extends Serializable {

    int id();

    /** Extract the text of one file and make its fingerprints. */
    record Read(int id, int document, String fileName, byte[] content) implements Task {
    }

    /** Find documents that share hashes in one partition. The map is document number -> its hashes. */
    record Match(int id, Map<Integer, long[]> hashesByDocument) implements Task {
    }
}
