package similarity;

import java.util.List;

/** A read-only copy of the coordinator's state at one moment. The window redraws itself from this. */
public record Snapshot(State state, int done, int total, long elapsedMillis,
                       List<Worker> workers, List<String> recoveries, Report report) {

    public enum State { IDLE, READING, MATCHING, FINISHED }

    public record Worker(String id, String computerName, long processId,
                         int completedTasks, String currentTask, boolean lost) {
    }
}
