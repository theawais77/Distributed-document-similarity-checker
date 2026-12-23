# Distributed Document-Similarity Checker

A Java RMI project for Parallel and Distributed Computing. It finds shared passages in a folder
of `.txt`, `.java`, `.pdf`, `.doc` and `.docx` files. Separate worker processes, on one computer
or several, divide the work.

The score shows how much text two files share. It does not prove copying; a person must judge.

![Finished check with the shared passages of two Word files highlighted](docs/screenshots/results.png)

## Screenshots

**Comparing two Java files.** The class was renamed, but the shared code is still found.

![Two Java files side by side with shared code highlighted](docs/screenshots/java-comparison.png)

**During a job.** Each worker is a separate process reading a different file.

![Three workers reading files while the progress bar advances](docs/screenshots/running.png)

**After a worker failure.** worker-1 was closed during a task. Another worker finished it, and the
ranking stayed the same.

![Finished job with worker-1 marked as lost and its task recovered](docs/screenshots/worker-failure.png)

## Requirements

- Windows 10 or 11 (WSL is not needed)
- JDK 21 or later, with `java` and `javac` on `PATH`
- Internet access once, to download the libraries

## Set up

Open a terminal in this folder and run:

```bat
.\get-libs.bat
.\build.bat
```

`get-libs.bat` downloads 16 JAR files (about 37 MB) from Maven Central and verifies them.
They are not stored in Git.

## Run on one computer

```bat
.\demo.bat
```

This opens the coordinator window and three workers, each a separate Java process. Wait until
three workers are listed, then press **Start check**. Select a pair to compare the two files;
shared passages are highlighted.

Workers in the demo wait 1.5 seconds per task so that the work is easy to follow. For full speed
use `.\demo.bat 0`.

You can also start each program yourself, in separate terminals:

```bat
.\run-coordinator.bat "D:\Submissions"
```

```bat
.\run-worker.bat
```

The folder is optional and can be changed in the window. Subfolders are included. Closing the
coordinator window also stops its workers.

### Without a window

This runs one job in the terminal and exits. The number is how many workers to wait for:

```bat
.\run-coordinator.bat --console samples 3
```

## Expected result for the sample folder

| Pair | Score |
| --- | --- |
| `trees-original.docx` and `trees-same-text.pdf` | 100.0% |
| `BankAccount.java` and `StudentAccount.java` | 86.4% |
| `trees-half-copied.doc` and each of the two full copies | 34.9% |
| `tree-notes-one-paragraph.txt` and each of the two full copies | 25.6% |

It examines 6 of 36 possible pairs. `trees-scanned.pdf` is marked "Needs OCR", `damaged.pdf`
"Unreadable" and `library-notice-partly-scanned.pdf` "Partly read". All sample text is invented.

## Demonstrate a worker failure

1. Run `.\demo.bat`, start a check and note the ranking.
2. Press **Start check** again. While a worker is busy, close its terminal window.
3. After about 6 seconds the coordinator marks the worker as lost and returns its task to the
   queue. Another worker finishes it, and the ranking is the same.

You can also run `.\run-worker.bat` during a job; the new worker begins taking tasks at once.
If every worker is lost, the job waits until a new one joins.

## Run on several computers

1. Copy the project to each computer and complete the setup there.
2. On the coordinator computer, find its IPv4 address with `ipconfig`.
3. Start the coordinator with a folder and that address:

   ```bat
   .\run-coordinator.bat samples 192.168.1.20
   ```

4. Start each worker with the same address:

   ```bat
   .\run-worker.bat 192.168.1.20
   ```

Only the coordinator needs the documents; it sends them to the workers.

If Windows Firewall asks, allow Java on **private networks** only. The coordinator uses TCP
ports 1099 and 1100. Connections are not encrypted or password-protected, so use a network
you trust.

## How it works

1. **Read.** Each file is one task. A worker extracts its text and makes its fingerprints.
2. **Match.** The coordinator splits the fingerprints into 8 partitions by hash value. Equal
   hashes land in the same partition, so workers can match partitions independently.
3. **Rank.** The coordinator adds up the shared fingerprints for each pair.
   Score = shared fingerprints / fingerprints in the smaller file.

Fingerprints come from the [winnowing algorithm](https://sschleimer.warwick.ac.uk/Maths/winnowing.html).
Text is reduced to lower-case letters and digits, every 25-character piece is hashed, and the
smallest hash in each window of 10 is kept. Any shared run of at least 34 letters and digits is found.

| File | Purpose |
| --- | --- |
| `CoordinatorService` | Methods that workers can call remotely |
| `CoordinatorMain`, `WorkerMain` | Start the two programs |
| `Coordinator` | Task queue, worker list, recovery, partitions and ranking |
| `MainWindow`, `MatchView`, `Theme` | The coordinator's window, built with Swing and FlatLaf |
| `Snapshot` | Read-only copy of the coordinator's state for the window |
| `TaskRunner` | Runs one read or match task on a worker |
| `TextExtractor` | Text from each format, using Apache PDFBox and Apache POI |
| `Fingerprinter` | The winnowing algorithm |
| `Report` | Final file list and ranked pairs |
| `Task`, `TaskResult`, `Assignment`, `ExtractedText`, `Fingerprint` | Data sent over RMI |
| `Log` | Timestamped output |

Workers ask for a task whenever they are free, so a faster worker completes more tasks.
Workers share no memory; they cooperate only through remote calls to the coordinator.

### When a worker fails

- Each worker sends a heartbeat every 2 seconds, on a separate thread from its computing.
- After 6 seconds without contact, the coordinator treats the worker as lost and puts its
  unfinished task at the front of the queue.
- A worker may only have been slow, so two workers can finish the same task. The coordinator
  uses the first result for each task ID and ignores any later one.

## Measurements

Measured on one laptop (4 cores, 8 logical processors) with no added delay, using generated PDFs of
120 pages each. Total time runs from the start of the job until the last task is finished.

| Workers | 12 PDFs, median of 3 runs | Speedup | 48 PDFs, 1 run | Speedup |
| --- | --- | --- | --- | --- |
| 1 | 12.6 s | 1.0 | 49.7 s | 1.0 |
| 2 | 9.3 s | 1.4 | 27.0 s | 1.8 |
| 3 | 9.0 s | 1.4 | 24.2 s | 2.1 |

More workers help more on the larger job. A third worker adds little here, as all the processes
share one laptop. The PDFs are not in this repository. To measure your own folder, run
`run-coordinator.bat --console` with 1, 2 and then 3 workers.

In five tests on the sample folder where one worker was closed during a task, another worker
finished that task 7.1 to 8.3 seconds after the lost worker's last contact. About 6 of those
seconds are the timeout.

## Current limits

- If the coordinator closes, the job is lost. Workers stop, and the job must be started again.
- Scanned pages need OCR, which is not included. Text inside pictures is not read.
- Damaged, password-protected and very large files (over 50 MB) are listed but not compared.
- Text that everyone shares, such as an assignment template, raises scores. Heavy rewording
  lowers them.
- The first PDF on a computer can take a few extra seconds.
- The coordinator runs one job at a time.

## Likely viva questions

**Why is this distributed and not only parallel?**
The coordinator and workers are separate processes with separate memory. They cooperate only
through remote calls, can run on different computers, and must handle one of them failing.

**What does RMI do here?**
It lets a worker call a method on the coordinator as if it were a local object. RMI sends the
arguments and the result over TCP. The registry on port 1099 is where a worker finds the coordinator.

**Why do workers ask for tasks instead of being given an equal share?**
Files take different times to read. With a shared queue a fast worker simply asks again, so the
load balances itself.

**Why are there two rounds?**
Matching needs the fingerprints of every file, so it starts only when all files are read. This is
a synchronization point, similar to the step between map and reduce in MapReduce.

**Why split by hash value?**
Equal fingerprints always land in the same partition. Each partition can therefore be matched
alone, and file pairs that share nothing are never examined.

**How is a failed worker detected?**
By silence. A heartbeat is due every 2 seconds and a worker is treated as lost after 6. Over a
network, a crashed worker and a very slow one look the same, so this is a judgement, not proof.

**Could a task be counted twice?**
No. A task may run twice, but only the first result for its ID is accepted.

**What if the coordinator fails?**
The job is lost. It is a single point of failure. A fix would be to save its state or keep a
standby coordinator.

**Why is the speedup less than the number of workers?**
Sending files, waiting between the two rounds and the final ranking do not get faster with more
workers. Workers on one computer also share its processor, memory and disk.

**How are shared variables protected?**
RMI can run calls from several workers at the same time, each on its own thread. The coordinator's
methods are `synchronized`, so only one thread changes its state at a time. Reading documents and
matching happen in the workers, outside that lock.

**Does a high score prove plagiarism?**
No. It only shows shared text, which may be quoted or come from a template. A person must judge.
