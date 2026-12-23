package similarity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Does the computing for one task. Runs on the workers. */
final class TaskRunner {

    private TaskRunner() {
    }

    static TaskResult run(Task task) {
        return switch (task) {
            case Task.Read read -> read(read);
            case Task.Match match -> match(match);
        };
    }

    private static TaskResult read(Task.Read task) {
        ExtractedText extracted = TextExtractor.extract(task.fileName(), task.content());
        List<Fingerprint> fingerprints = Fingerprinter.fingerprint(extracted.text());
        if (extracted.status().isComparable() && fingerprints.isEmpty()) {
            extracted = ExtractedText.failed(ExtractedText.Status.TOO_SHORT, "not enough text to compare");
        }
        return new TaskResult.Read(extracted, fingerprints);
    }

    /** Builds an index of hash -> documents, so only documents that share a hash are ever paired. */
    private static TaskResult match(Task.Match task) {
        Map<Long, List<Integer>> documentsByHash = new HashMap<>();
        new TreeMap<>(task.hashesByDocument()).forEach((document, hashes) -> {
            for (long hash : hashes) {
                documentsByHash.computeIfAbsent(hash, h -> new ArrayList<>()).add(document);
            }
        });

        Map<List<Integer>, Integer> sharedByPair = new HashMap<>();
        for (List<Integer> documents : documentsByHash.values()) {
            for (int i = 0; i < documents.size(); i++) {
                for (int j = i + 1; j < documents.size(); j++) {
                    sharedByPair.merge(List.of(documents.get(i), documents.get(j)), 1, Integer::sum);
                }
            }
        }

        List<TaskResult.PairCount> pairs = new ArrayList<>();
        sharedByPair.forEach((pair, shared) ->
                pairs.add(new TaskResult.PairCount(pair.get(0), pair.get(1), shared)));
        return new TaskResult.Match(pairs);
    }
}
