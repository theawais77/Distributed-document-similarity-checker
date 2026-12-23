import java.util.ArrayList;
import java.util.List;

/** Stores daily readings and finds the warmest one. */
public class TemperatureLog {
    private final List<Integer> readings = new ArrayList<>();

    public void add(int celsius) {
        readings.add(celsius);
    }

    public int warmest() {
        int best = Integer.MIN_VALUE;
        for (int reading : readings) {
            best = Math.max(best, reading);
        }
        return best;
    }
}
