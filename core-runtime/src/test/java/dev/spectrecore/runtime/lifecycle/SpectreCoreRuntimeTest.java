package dev.spectrecore.runtime.lifecycle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.spectrecore.api.lifecycle.RuntimeComponent;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class SpectreCoreRuntimeTest {
    private static RuntimeComponent component(String name, List<String> calls) {
        return new RuntimeComponent() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public void start() {
                calls.add("start:" + name);
            }

            @Override
            public void stop() {
                calls.add("stop:" + name);
            }
        };
    }

    @Test
    void startsInOrderAndStopsInReverseOrder() {
        List<String> calls = new ArrayList<>();
        SpectreCoreRuntime runtime = new SpectreCoreRuntime(List.of(
                component("core", calls), component("engines", calls)));

        runtime.start();
        runtime.stop();

        assertEquals(List.of("start:core", "start:engines", "stop:engines", "stop:core"), calls);
        assertEquals(RuntimeState.STOPPED, runtime.state());
    }

    @Test
    void startupFailureRollsBackFailingAndPreviouslyStartedComponents() {
        List<String> calls = new ArrayList<>();
        RuntimeComponent broken = new RuntimeComponent() {
            @Override
            public String name() {
                return "broken";
            }

            @Override
            public void start() {
                calls.add("start:broken");
                throw new IllegalStateException("startup failure");
            }

            @Override
            public void stop() {
                calls.add("stop:broken");
            }
        };
        SpectreCoreRuntime runtime = new SpectreCoreRuntime(List.of(
                component("core", calls), broken));

        assertThrows(RuntimeException.class, runtime::start);
        assertEquals(List.of("start:core", "start:broken", "stop:broken", "stop:core"), calls);
        assertEquals(RuntimeState.FAILED, runtime.state());
    }

    @Test
    void cannotStartTwice() {
        SpectreCoreRuntime runtime = new SpectreCoreRuntime(List.of());
        runtime.start();
        assertThrows(IllegalStateException.class, runtime::start);
    }
}
