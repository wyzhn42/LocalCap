package org.offlinecaptions.session;

import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Inventory of this process's currently open recognition workers. */
public final class RecognitionStatus implements AutoCloseable {
    public record Active(String model, String executionDevice) {}

    private static final Map<Active, Integer> ACTIVE = new LinkedHashMap<>();
    private final Active active;
    private boolean closed;

    private RecognitionStatus(Active active) {
        this.active = active;
        synchronized (ACTIVE) {
            ACTIVE.merge(active, 1, Integer::sum);
        }
    }

    public static RecognitionStatus open(String model, String executionDevice) {
        return new RecognitionStatus(new Active(model, executionDevice));
    }

    public static List<Active> snapshot() {
        synchronized (ACTIVE) {
            return new ArrayList<>(ACTIVE.keySet());
        }
    }

    @Override public void close() {
        synchronized (ACTIVE) {
            if (closed) return;
            closed = true;
            ACTIVE.computeIfPresent(active, (key, count) -> count == 1 ? null : count - 1);
        }
    }
}
