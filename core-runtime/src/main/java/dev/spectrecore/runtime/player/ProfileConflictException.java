package dev.spectrecore.runtime.player;

/** Raised when a profile write is based on a stale revision. */
public final class ProfileConflictException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public ProfileConflictException(String message) {
        super(message);
    }
}
