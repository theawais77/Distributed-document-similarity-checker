package similarity;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.function.Consumer;

/** Prints one timestamped line, and also passes it to the window if there is one. */
final class Log {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");
    private static volatile Consumer<String> listener = line -> { };

    private Log() {
    }

    static void setListener(Consumer<String> newListener) {
        listener = newListener;
    }

    static void info(String message) {
        String line = LocalTime.now().format(TIME) + "  " + message;
        System.out.println(line);
        listener.accept(line);
    }
}
