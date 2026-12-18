package dev.spectrecore.api.storage;

import java.util.Objects;
import java.util.Arrays;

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

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof StorageValue value)) {
            return false;
        }
        return schemaVersion == value.schemaVersion && Arrays.equals(payload, value.payload);
    }

    @Override
    public int hashCode() {
        return 31 * Integer.hashCode(schemaVersion) + Arrays.hashCode(payload);
    }
}
