package similarity;

import java.rmi.Remote;
import java.rmi.RemoteException;

/** The methods a worker can call on the coordinator from another process or another computer. */
public interface CoordinatorService extends Remote {

    String NAME = "coordinator";
    int REGISTRY_PORT = 1099;
    int SERVICE_PORT = 1100;
    int HEARTBEAT_MILLIS = 2000;

    /** Joins the job and returns the ID given to this worker. */
    String register(String computerName, long processId) throws RemoteException;

    /** Tells the coordinator that this worker is still alive, even while it is busy with a task. */
    void heartbeat(String workerId) throws RemoteException;

    /** Asks for the next piece of work. */
    Assignment nextTask(String workerId) throws RemoteException;

    /** Returns the answer for one finished task. */
    void submitResult(String workerId, int taskId, TaskResult result) throws RemoteException;
}
