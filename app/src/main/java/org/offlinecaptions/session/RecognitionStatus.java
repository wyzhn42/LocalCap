package org.offlinecaptions.session;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

/** Inventory of this process's currently open recognition workers. */
public final class RecognitionStatus implements AutoCloseable {
    public record Active(String model, String executionDevice, boolean supportsAcceleration) {
        public Active(String model, String executionDevice) {
            this(model, executionDevice, false);
        }
    }

    private static final Set<RecognitionStatus> ACTIVE = new LinkedHashSet<>();
    private final String model;
    private final Supplier<String> device;
    private final boolean accelerationAttempt;
    private final boolean supportsAcceleration;

    private RecognitionStatus(String model, Supplier<String> device, boolean accelerationAttempt,
                              boolean supportsAcceleration) {
        this.model = model;
        this.device = device;
        this.accelerationAttempt = accelerationAttempt;
        this.supportsAcceleration = supportsAcceleration;
        synchronized (ACTIVE) {
            ACTIVE.add(this);
        }
    }

    public static RecognitionStatus open(String model, String executionDevice) {
        return open(model, () -> executionDevice, false);
    }

    public static RecognitionStatus open(String model, Supplier<String> executionDevice,
                                         boolean accelerationAttempt) {
        return open(model, executionDevice, accelerationAttempt, accelerationAttempt);
    }

    public static RecognitionStatus open(String model, Supplier<String> executionDevice,
                                         boolean accelerationAttempt, boolean supportsAcceleration) {
        return new RecognitionStatus(model, executionDevice, accelerationAttempt, supportsAcceleration);
    }

    public static List<Active> snapshot() {
        synchronized (ACTIVE) {
            Set<Active> result = new LinkedHashSet<>();
            for (RecognitionStatus worker : ACTIVE) {
                String device = worker.device.get();
                if ("CPU".equals(device) && worker.accelerationAttempt) device = "CPU_FALLBACK";
                result.add(new Active(worker.model, device, worker.supportsAcceleration));
            }
            return new ArrayList<>(result);
        }
    }

    @Override public void close() {
        synchronized (ACTIVE) {
            ACTIVE.remove(this);
        }
    }
}
