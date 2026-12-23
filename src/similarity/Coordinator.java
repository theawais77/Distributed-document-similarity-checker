package similarity;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * Holds the task queue, the worker list and the combined result.
 *
 * It can run several jobs, one after another. A job has two rounds. Round 1 reads every file. Round 2 starts when all files are read:
 * the fingerprints are split into partitions, and each partition is matched separately.
 *
 * RMI may run calls from different workers at the same time on different threads,
 * so every method that touches this shared state is synchronized.
 *
 * A worker that is silent for TIMEOUT_MILLIS is treated as lost and its task goes back in the queue.
 * A lost worker may only have been slow, so two workers can finish the same task.
 * Only the first result for each task is used.
 */
public class Coordinator implements CoordinatorService {

    private static final int PARTITIONS = 8;
    private static final long TIMEOUT_MILLIS = 6000;
    private static final long MAX_FILE_BYTES = 50L * 1024 * 1024;

    private static class WorkerInfo {
        final String computerName;
        final long processId;
        int completedTasks;
        boolean toldToStop;
        boolean lost;
        long lastSeen = now();

        WorkerInfo(String computerName, long processId) {
            this.computerName = computerName;
            this.processId = processId;
        }
    }

    private record RunningTask(Task task, String workerId) {
    }

    /** One task taken from a lost worker, with times for the final summary. */
    private static class Recovery {
        final int taskId;
        final String lostWorker;
        final long lastSeen;
        final long noticedAt = now();
        long finishedAt;
        String finishedBy;

        Recovery(int taskId, String lostWorker, long lastSeen) {
            this.taskId = taskId;
            this.lostWorker = lostWorker;
            this.lastSeen = lastSeen;
        }
    }

    private final Map<String, WorkerInfo> workers = new LinkedHashMap<>();
    private final Deque<Task> waiting = new ArrayDeque<>();
    private final Map<Integer, RunningTask> running = new HashMap<>();
    private final Map<List<Integer>, Integer> sharedByPair = new HashMap<>();
    private final List<Recovery> recoveries = new ArrayList<>();
    private Path folder;
    private Report.Document[] documents = {};
    private int nextTaskId = 1; // never reset, so a late result from an old job matches no task
    private int matchTasks;
    private boolean matchingStarted;
    private long startedAt; // 0 until the first job starts
    private long finishedAt;
    private Report report; // null until the current job is finished
    private boolean stopping;

    /** Starts checking a folder. The previous job must be finished. */
    public synchronized void startJob(Path newFolder) throws IOException {
        if (isRunning()) {
            throw new IllegalStateException("A job is already running.");
        }
        List<String> fileNames = findFiles(newFolder);
        folder = newFolder;
        documents = new Report.Document[fileNames.size()];
        sharedByPair.clear();
        recoveries.clear();
        workers.values().forEach(worker -> worker.completedTasks = 0);
        matchTasks = 0;
        matchingStarted = false;
        report = null;
        startedAt = now();
        for (int i = 0; i < documents.length; i++) {
            // The file's bytes are added only when the task is sent, to save memory.
            waiting.add(new Task.Read(nextTaskId++, i, fileNames.get(i), null));
        }
        Log.info("Job started: " + documents.length + " files in " + folder);
    }

    @Override
    public synchronized String register(String computerName, long processId) {
        String id = "worker-" + (workers.size() + 1);
        workers.put(id, new WorkerInfo(computerName, processId));
        Log.info(id + " joined from " + computerName + ", process ID " + processId
                + " (" + workers.size() + " joined)");
        notifyAll();
        return id;
    }

    @Override
    public synchronized void heartbeat(String workerId) {
        markSeen(workerId);
    }

    /** Called regularly. Puts the task of every silent worker back at the front of the queue. */
    public synchronized void checkWorkers() {
        workers.forEach((id, worker) -> {
            if (worker.lost || worker.toldToStop || now() - worker.lastSeen < TIMEOUT_MILLIS) {
                return;
            }
            worker.lost = true;
            Log.info(id + " LOST: silent for " + seconds(now() - worker.lastSeen));
            for (RunningTask assigned : List.copyOf(running.values())) {
                if (assigned.workerId().equals(id)) {
                    int taskId = assigned.task().id();
                    running.remove(taskId);
                    waiting.addFirst(assigned.task());
                    recoveries.add(new Recovery(taskId, id, worker.lastSeen));
                    Log.info("task " + taskId + " returned to the queue");
                }
            }
            if (workers.values().stream().allMatch(w -> w.lost)) {
                Log.info("No workers left. Start another worker to continue.");
            }
        });
    }

    @Override
    public synchronized Assignment nextTask(String workerId) {
        WorkerInfo worker = markSeen(workerId);
        if (stopping) {
            worker.toldToStop = true;
            notifyAll();
            return new Assignment(Assignment.Action.STOP, null);
        }
        while (!waiting.isEmpty()) {
            Task task = waiting.remove();
            if (task instanceof Task.Read read && read.content() == null) {
                try {
                    task = new Task.Read(read.id(), read.document(), read.fileName(), load(read.fileName()));
                } catch (IOException e) {
                    storeDocument(read, ExtractedText.failed(
                            ExtractedText.Status.UNREADABLE, e.getMessage()), List.of());
                    startMatchingIfAllRead();
                    finishIfDone();
                    continue;
                }
            }
            running.put(task.id(), new RunningTask(task, workerId));
            Log.info("task " + task.id() + " -> " + workerId + "  " + describe(task));
            return new Assignment(Assignment.Action.WORK, task);
        }
        return new Assignment(Assignment.Action.WAIT, null);
    }

    @Override
    public synchronized void submitResult(String workerId, int taskId, TaskResult result) {
        WorkerInfo worker = markSeen(workerId);
        Task unfinished = findUnfinished(taskId);
        if (unfinished == null) {
            Log.info("ignored task " + taskId + " from " + workerId + ": already finished");
            return;
        }
        if (unfinished instanceof Task.Read task && result instanceof TaskResult.Read read) {
            storeDocument(task, read.extracted(), read.fingerprints());
        } else if (unfinished instanceof Task.Match && result instanceof TaskResult.Match match) {
            for (TaskResult.PairCount pair : match.pairs()) {
                sharedByPair.merge(List.of(pair.first(), pair.second()), pair.shared(), Integer::sum);
            }
        } else {
            throw new IllegalArgumentException("Wrong kind of result for task " + taskId);
        }
        running.remove(taskId);
        waiting.remove(unfinished);
        worker.completedTasks++;
        Log.info("task " + taskId + " <- " + workerId);
        for (Recovery recovery : recoveries) {
            if (recovery.taskId == taskId) {
                recovery.finishedAt = now();
                recovery.finishedBy = workerId;
            }
        }
        startMatchingIfAllRead();
        finishIfDone();
    }

    /** Blocks until this many workers are connected. */
    public synchronized void awaitWorkers(int count) throws InterruptedException {
        while (workers.values().stream().filter(w -> !w.lost).count() < count) {
            wait();
        }
    }

    /** Blocks until the current job is finished, then returns its ranked report. */
    public synchronized Report awaitReport() throws InterruptedException {
        while (report == null) {
            wait();
        }
        return report;
    }

    /** Tells workers to exit, and gives them a short time to hear it. */
    public synchronized void stop(long maxMillis) throws InterruptedException {
        stopping = true;
        long deadline = now() + maxMillis;
        while (workers.values().stream().anyMatch(w -> !w.toldToStop && !w.lost)) {
            long remaining = deadline - now();
            if (remaining <= 0) {
                return;
            }
            wait(remaining);
        }
    }

    public synchronized Snapshot snapshot() {
        Map<String, String> currentTasks = new HashMap<>();
        running.values().forEach(r -> currentTasks.put(r.workerId(), describe(r.task())));
        List<Snapshot.Worker> workerList = new ArrayList<>();
        workers.forEach((id, w) -> workerList.add(new Snapshot.Worker(id, w.computerName, w.processId,
                w.completedTasks, currentTasks.getOrDefault(id, ""), w.lost)));
        List<String> recovered = recoveries.stream().filter(r -> r.finishedBy != null)
                .map(r -> String.format("Task %d of %s finished by %s, %s after last contact", r.taskId,
                        r.lostWorker, r.finishedBy, seconds(r.finishedAt - r.lastSeen))).toList();

        if (startedAt == 0) {
            return new Snapshot(Snapshot.State.IDLE, 0, 0, 0, workerList, recovered, null);
        }
        if (report != null) {
            return new Snapshot(Snapshot.State.FINISHED, 1, 1, finishedAt - startedAt,
                    workerList, recovered, report);
        }
        if (matchingStarted) {
            return new Snapshot(Snapshot.State.MATCHING, matchTasks - waiting.size() - running.size(),
                    matchTasks, now() - startedAt, workerList, recovered, null);
        }
        return new Snapshot(Snapshot.State.READING, documents.length - waiting.size() - running.size(),
                documents.length, now() - startedAt, workerList, recovered, null);
    }

    /** Tasks per worker, recovery times and total time. */
    public synchronized String summary() {
        StringBuilder text = new StringBuilder(String.format("Workers%n"));
        workers.forEach((id, w) -> text.append(String.format("  %-10s process %-7d on %-16s %3d tasks%s%n",
                id, w.processId, w.computerName, w.completedTasks, w.lost ? "  LOST" : "")));
        for (Recovery r : recoveries) {
            text.append(String.format("%nRecovery: task %d of %s was finished by %s%n"
                            + "  %s from its last contact until the loss was noticed%n"
                            + "  %s from its last contact until the task was finished%n",
                    r.taskId, r.lostWorker, r.finishedBy,
                    seconds(r.noticedAt - r.lastSeen), seconds(r.finishedAt - r.lastSeen)));
        }
        text.append(String.format("%nTotal time: %s%n", seconds(finishedAt - startedAt)));
        return text.toString();
    }

    private Task findUnfinished(int taskId) {
        RunningTask assigned = running.get(taskId);
        if (assigned != null) {
            return assigned.task();
        }
        return waiting.stream().filter(task -> task.id() == taskId).findFirst().orElse(null);
    }

    /** Lists supported files, including those in subfolders, in a fixed order. */
    private static List<String> findFiles(Path folder) throws IOException {
        if (!Files.isDirectory(folder)) {
            throw new IOException("Folder not found: " + folder);
        }
        List<String> names;
        try (Stream<Path> paths = Files.walk(folder)) {
            names = paths.filter(Files::isRegularFile)
                    .filter(path -> !path.getFileName().toString().startsWith("~$")) // Word lock files
                    .map(path -> folder.relativize(path).toString())
                    .filter(TextExtractor::supports)
                    .sorted()
                    .toList();
        } catch (UncheckedIOException e) {
            throw new IOException("Some subfolders could not be opened in " + folder, e);
        }
        if (names.size() < 2) {
            throw new IOException("At least two supported files are needed in " + folder);
        }
        return names;
    }

    private byte[] load(String fileName) throws IOException {
        Path file = folder.resolve(fileName);
        try {
            if (Files.size(file) > MAX_FILE_BYTES) {
                throw new IOException("larger than 50 MB");
            }
            return Files.readAllBytes(file);
        } catch (FileSystemException e) {
            throw new IOException("could not be opened", e);
        }
    }

    private void storeDocument(Task.Read task, ExtractedText extracted, List<Fingerprint> fingerprints) {
        documents[task.document()] = new Report.Document(task.fileName(), extracted, fingerprints);
    }

    /** Equal hashes always go to the same partition, so partitions can be matched independently. */
    private void startMatchingIfAllRead() {
        if (matchingStarted || !waiting.isEmpty() || !running.isEmpty()) {
            return;
        }
        matchingStarted = true;
        for (int partition = 0; partition < PARTITIONS; partition++) {
            Map<Integer, long[]> hashesByDocument = new TreeMap<>();
            for (int i = 0; i < documents.length; i++) {
                int wanted = partition;
                long[] hashes = documents[i].fingerprints().stream().mapToLong(Fingerprint::hash)
                        .filter(hash -> Math.floorMod(hash, PARTITIONS) == wanted).toArray();
                if (hashes.length > 0) {
                    hashesByDocument.put(i, hashes);
                }
            }
            if (hashesByDocument.size() > 1) {
                waiting.add(new Task.Match(nextTaskId++, hashesByDocument));
            }
        }
        matchTasks = waiting.size();
        Log.info("All files read. Matching " + waiting.size() + " partitions");
    }

    private boolean isRunning() {
        return startedAt != 0 && report == null;
    }

    private void finishIfDone() {
        if (!isRunning() || !matchingStarted || !waiting.isEmpty() || !running.isEmpty()) {
            return;
        }
        List<Report.RankedPair> ranked = new ArrayList<>();
        sharedByPair.forEach((pair, shared) -> ranked.add(
                new Report.RankedPair(documents[pair.get(0)], documents[pair.get(1)], shared)));
        ranked.sort(Comparator.comparingDouble(Report.RankedPair::score).reversed()
                .thenComparing(Comparator.comparingInt(Report.RankedPair::shared).reversed())
                .thenComparing(pair -> pair.first().name())
                .thenComparing(pair -> pair.second().name()));
        report = new Report(List.of(documents), ranked);
        finishedAt = now();
        Log.info("Job finished in " + seconds(finishedAt - startedAt));
        notifyAll();
    }

    private static String describe(Task task) {
        return switch (task) {
            case Task.Read read -> "read " + read.fileName();
            case Task.Match match -> "match " + match.hashesByDocument().size() + " documents";
        };
    }

    private WorkerInfo markSeen(String workerId) {
        WorkerInfo worker = workers.get(workerId);
        if (worker == null) {
            throw new IllegalArgumentException("Unknown worker: " + workerId);
        }
        worker.lastSeen = now();
        if (worker.lost) {
            worker.lost = false;
            Log.info(workerId + " is back");
        }
        return worker;
    }

    /** Milliseconds from a clock that is not affected by changes to the computer's time. */
    private static long now() {
        return System.nanoTime() / 1_000_000;
    }

    private static String seconds(long millis) {
        return String.format("%.1f s", millis / 1000.0);
    }
}
