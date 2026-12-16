package dev.spectrecore.api.storage;

import java.util.Objects;

/** Versioned opaque payload. The byte array is defensively copied on input and output. */
public record StorageValue(int schemaVersion, byte[] payload) {
    public StorageValue {
        if (schemaVersion < 1) {
            throw new IllegalArgumentException("schemaVersion must be positive");
        }
        payload = Objects.requireNonNull(payload, "payload").clone();
    }

    @Override
    public byte[] payload() {
        return payload.clone();
    }
}
