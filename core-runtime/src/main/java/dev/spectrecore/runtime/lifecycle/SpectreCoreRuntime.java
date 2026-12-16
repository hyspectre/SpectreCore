package dev.spectrecore.runtime.lifecycle;

import dev.spectrecore.api.lifecycle.RuntimeComponent;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Coordinates component startup and reverse-order shutdown.
 * A failed startup rolls back the failing component and every earlier component.
 */
public final class SpectreCoreRuntime {
    private final List<RuntimeComponent> components;
    private final List<RuntimeComponent> started = new ArrayList<>();
    private RuntimeState state = RuntimeState.NEW;

    public SpectreCoreRuntime(List<? extends RuntimeComponent> components) {
        Objects.requireNonNull(components, "components");
        this.components = List.copyOf(components);
        for (RuntimeComponent component : this.components) {
            Objects.requireNonNull(component, "component");
            String name = Objects.requireNonNull(component.name(), "component name");
            if (name.isBlank()) {
                throw new IllegalArgumentException("component name must not be blank");
            }
        }
    }

    public synchronized RuntimeState state() {
        return state;
    }

    public synchronized void start() {
        if (state != RuntimeState.NEW) {
            throw new IllegalStateException("Cannot start runtime from state " + state);
        }
        state = RuntimeState.STARTING;
        try {
            for (RuntimeComponent component : components) {
                // Register before start so partial initialization is also rolled back.
                started.add(component);
                component.start();
            }
            state = RuntimeState.RUNNING;
        } catch (Exception startupFailure) {
            rollback(startupFailure);
            state = RuntimeState.FAILED;
            throw new RuntimeException("SpectreCore startup failed", startupFailure);
        }
    }

    public synchronized void stop() {
        if (state == RuntimeState.STOPPED || state == RuntimeState.NEW) {
            state = RuntimeState.STOPPED;
            return;
        }
        if (state == RuntimeState.STOPPING) {
            return;
        }
        state = RuntimeState.STOPPING;
        RuntimeException aggregate = stopStartedComponents();
        state = aggregate == null ? RuntimeState.STOPPED : RuntimeState.FAILED;
        if (aggregate != null) {
            throw aggregate;
        }
    }

    private void rollback(Exception startupFailure) {
        RuntimeException rollbackFailure = stopStartedComponents();
        if (rollbackFailure != null) {
            startupFailure.addSuppressed(rollbackFailure);
        }
    }

    private RuntimeException stopStartedComponents() {
        RuntimeException aggregate = null;
        for (int index = started.size() - 1; index >= 0; index--) {
            RuntimeComponent component = started.get(index);
            try {
                component.stop();
            } catch (Exception failure) {
                if (aggregate == null) {
                    aggregate = new RuntimeException("One or more runtime components failed to stop");
                }
                aggregate.addSuppressed(new RuntimeException(
                        "Failed to stop component " + component.name(), failure));
            }
        }
        started.clear();
        return aggregate;
    }
}
