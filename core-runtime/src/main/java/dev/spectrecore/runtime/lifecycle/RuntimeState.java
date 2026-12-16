package dev.spectrecore.runtime.lifecycle;

/** Observable lifecycle state of the framework runtime. */
public enum RuntimeState {
    NEW,
    STARTING,
    RUNNING,
    STOPPING,
    STOPPED,
    FAILED
}
