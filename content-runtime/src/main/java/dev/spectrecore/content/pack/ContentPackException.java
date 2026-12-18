package dev.spectrecore.content.pack;

/** Raised when a content pack manifest is malformed or violates its schema. */
public final class ContentPackException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public ContentPackException(String message) {
        super(message);
    }

    public ContentPackException(String message, Throwable cause) {
        super(message, cause);
    }
}
