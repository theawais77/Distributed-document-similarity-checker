package similarity;

import java.net.InetAddress;
import java.rmi.NotBoundException;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Starts one worker process. Arguments: [coordinator address] [delay per task in milliseconds].
 * The delay makes tasks slow enough to watch, or to close a worker in the middle of one.
 */
public class WorkerMain {

    private static final long CONNECT_TIMEOUT_MILLIS = 30_000;
    private static final long POLL_MILLIS = 200;

    public static void main(String[] args) {
        String address = args.length > 0 ? args[0] : "localhost";
        // Apache POI logs through Log4j. This selects Log4j's small built-in logger.
        System.setProperty("log4j.provider", "org.apache.logging.log4j.simple.internal.SimpleProvider");
        // Do not wait forever if the coordinator's computer disappears from the network.
        System.setProperty("sun.rmi.transport.tcp.responseTimeout", "30000");
        try {
            int delayMillis = args.length > 1 ? Integer.parseInt(args[1]) : 0;
            if (delayMillis < 0) {
                throw new NumberFormatException();
            }
            work(connect(address), delayMillis);
            System.exit(0);
        } catch (NumberFormatException e) {
            System.err.println("The delay must be a whole number of milliseconds.");
        } catch (RemoteException e) {
            System.err.println("Worker stopped: lost contact with the coordinator.");
        } catch (Exception e) {
            System.err.println("Worker stopped: " + e.getMessage());
        }
        System.exit(1);
    }

    private static void work(CoordinatorService coordinator, int delayMillis) throws Exception {
        long processId = ProcessHandle.current().pid();
        String id = coordinator.register(InetAddress.getLocalHost().getHostName(), processId);
        Log.info("Joined as " + id + ", process ID " + processId);

        startHeartbeat(coordinator, id);

        while (true) {
            Assignment next = coordinator.nextTask(id);
            switch (next.action()) {
                case WORK -> {
                    Task task = next.task();
                    Log.info("Started task " + task.id());
                    Thread.sleep(delayMillis);
                    coordinator.submitResult(id, task.id(), TaskRunner.run(task));
                    Log.info("Finished task " + task.id());
                }
                case WAIT -> Thread.sleep(POLL_MILLIS);
                case STOP -> {
                    Log.info("Job finished");
                    return;
                }
            }
        }
    }

    /** Runs on its own thread, so heartbeats continue while the main thread is computing. */
    private static void startHeartbeat(CoordinatorService coordinator, String id) {
        ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor();
        timer.scheduleAtFixedRate(() -> {
            try {
                coordinator.heartbeat(id);
            } catch (RemoteException e) {
                // The main thread reports a lost coordinator on its next call.
            }
        }, CoordinatorService.HEARTBEAT_MILLIS, CoordinatorService.HEARTBEAT_MILLIS, TimeUnit.MILLISECONDS);
    }

    /** Keeps trying for a while, so workers may be started before the coordinator is ready. */
    private static CoordinatorService connect(String address) throws Exception {
        Log.info("Connecting to coordinator at " + address);
        long deadline = System.currentTimeMillis() + CONNECT_TIMEOUT_MILLIS;
        while (true) {
            try {
                return (CoordinatorService) LocateRegistry
                        .getRegistry(address, CoordinatorService.REGISTRY_PORT)
                        .lookup(CoordinatorService.NAME);
            } catch (RemoteException | NotBoundException e) {
                if (System.currentTimeMillis() > deadline) {
                    throw new Exception("no coordinator found at " + address, e);
                }
                Thread.sleep(500);
            }
        }
    }
}
