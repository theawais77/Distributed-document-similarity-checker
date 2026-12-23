package similarity;

import java.io.ObjectInputFilter;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.file.Path;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.ExportException;
import java.rmi.server.RMIServerSocketFactory;
import java.rmi.server.UnicastRemoteObject;
import java.util.Arrays;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import javax.swing.SwingUtilities;

/**
 * Starts the coordinator process.
 *
 * With a window:   [folder] [address]
 * In the terminal: --console [folder] [number of workers to wait for] [address]
 */
public class CoordinatorMain {

    public static void main(String[] args) {
        try {
            if (args.length > 0 && args[0].equals("--console")) {
                runInConsole(Arrays.copyOfRange(args, 1, args.length));
                System.exit(0);
            }
            Path folder = Path.of(args.length > 0 ? args[0] : "samples");
            String address = args.length > 1 ? args[1] : "localhost";
            Coordinator coordinator = new Coordinator();
            publish(coordinator, address);
            SwingUtilities.invokeLater(() -> {
                Theme.install(); // before any window part is created
                new MainWindow(coordinator, folder, address).open();
            });
            return;
        } catch (NumberFormatException e) {
            System.err.println("The number of workers must be a whole number.");
        } catch (ExportException e) {
            System.err.println("Could not listen on this address. Check that it belongs to this computer"
                    + " and that no other coordinator is running.");
        } catch (Exception e) {
            System.err.println("Coordinator could not run: " + e.getMessage());
        }
        System.exit(1);
    }

    /** Runs one job without a window. Useful for measurements. */
    private static void runInConsole(String[] args) throws Exception {
        Path folder = Path.of(args.length > 0 ? args[0] : "samples");
        int workersNeeded = args.length > 1 ? Integer.parseInt(args[1]) : 3;
        String address = args.length > 2 ? args[2] : "localhost";
        if (workersNeeded < 1) {
            throw new IllegalArgumentException("At least one worker is needed.");
        }
        Coordinator coordinator = new Coordinator();
        publish(coordinator, address);
        Log.info("Waiting for " + workersNeeded + " worker(s)");
        coordinator.awaitWorkers(workersNeeded);
        coordinator.startJob(folder);
        Report report = coordinator.awaitReport();
        coordinator.stop(3000);

        System.out.println();
        System.out.println(report.toText());
        System.out.println();
        System.out.print(coordinator.summary());
    }

    /** Makes the coordinator reachable through RMI and starts watching for silent workers. */
    static void publish(Coordinator coordinator, String address) throws Exception {
        // RMI puts this address inside the reference it gives to workers.
        System.setProperty("java.rmi.server.hostname", address);

        // Listen only on the chosen address: "localhost" is not reachable from other computers.
        InetAddress listenOn = InetAddress.getByName(address);
        RMIServerSocketFactory sockets = port -> new ServerSocket(port, 50, listenOn);

        // Accept only our own classes and standard Java classes from the network.
        ObjectInputFilter filter = ObjectInputFilter.Config.createFilter("similarity.*;java.base/*;!*");

        Registry registry = LocateRegistry.createRegistry(CoordinatorService.REGISTRY_PORT, null, sockets);
        registry.rebind(CoordinatorService.NAME, UnicastRemoteObject.exportObject(
                coordinator, CoordinatorService.SERVICE_PORT, null, sockets, filter));

        // A separate thread looks for silent workers twice a second.
        Executors.newSingleThreadScheduledExecutor().scheduleAtFixedRate(
                coordinator::checkWorkers, 500, 500, TimeUnit.MILLISECONDS);
        Log.info("Coordinator ready at " + address + ", process ID " + ProcessHandle.current().pid());
    }
}
