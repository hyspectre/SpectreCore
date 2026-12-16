package dev.spectrecore.api.storage;

import dev.spectrecore.api.id.NamespacedId;
import java.util.Objects;
import java.util.regex.Pattern;

/** Stable key for a namespaced persistence record. */
public record StorageKey(NamespacedId namespace, String key) {
    private static final Pattern VALID_KEY = Pattern.compile("[a-zA-Z0-9._/-]{1,192}");

    public StorageKey {
        Objects.requireNonNull(namespace, "namespace");
        Objects.requireNonNull(key, "key");
        if (!VALID_KEY.matcher(key).matches() || key.contains("..")) {
            throw new IllegalArgumentException("Invalid storage key");
        }
    }
}
