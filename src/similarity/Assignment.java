package similarity;

import java.io.Serializable;

/** The coordinator's answer when a worker asks for work. The task is null unless action is WORK. */
public record Assignment(Action action, Task task) implements Serializable {

    public enum Action { WORK, WAIT, STOP }
}
