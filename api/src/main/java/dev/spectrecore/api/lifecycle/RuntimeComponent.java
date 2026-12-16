package dev.spectrecore.api.lifecycle;

/** A framework component participating in ordered startup and reverse-order shutdown. */
public interface RuntimeComponent {
    String name();

    void start() throws Exception;

    void stop() throws Exception;
}
