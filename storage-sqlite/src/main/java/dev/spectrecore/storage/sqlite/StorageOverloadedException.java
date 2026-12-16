package dev.spectrecore.storage.sqlite;

/** Signals bounded-queue backpressure; callers may retry with controlled scheduling. */
public final class StorageOverloadedException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public StorageOverloadedException(String message, Throwable cause) {
        super(message, cause);
    }
}
