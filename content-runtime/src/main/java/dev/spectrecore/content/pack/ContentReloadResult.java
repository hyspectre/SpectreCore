package dev.spectrecore.content.pack;

import dev.spectrecore.content.ContentSnapshot;
import java.util.List;
import java.util.Objects;

/** Result of a content reload; failures always retain the previously active snapshot. */
public record ContentReloadResult(
        boolean successful,
        ContentSnapshot snapshot,
        List<String> loadedPacks,
        List<String> errors) {
    public ContentReloadResult {
        Objects.requireNonNull(snapshot, "snapshot");
        loadedPacks = List.copyOf(Objects.requireNonNull(loadedPacks, "loadedPacks"));
        errors = List.copyOf(Objects.requireNonNull(errors, "errors"));
        if (successful && !errors.isEmpty()) {
            throw new IllegalArgumentException("Successful reload cannot contain errors");
        }
        if (!successful && !loadedPacks.isEmpty()) {
            throw new IllegalArgumentException("Failed reload cannot report loaded packs");
        }
    }
}
