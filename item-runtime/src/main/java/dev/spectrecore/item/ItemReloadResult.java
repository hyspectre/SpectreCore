package dev.spectrecore.item;

import dev.spectrecore.api.item.ItemCatalogSnapshot;
import java.util.List;
import java.util.Objects;

/** Result of rebuilding the item catalog from a content generation. */
public record ItemReloadResult(
        boolean successful, ItemCatalogSnapshot snapshot, List<String> errors) {
    public ItemReloadResult {
        Objects.requireNonNull(snapshot, "snapshot");
        errors = List.copyOf(Objects.requireNonNull(errors, "errors"));
        if (successful && !errors.isEmpty()) {
            throw new IllegalArgumentException("Successful item reload cannot contain errors");
        }
    }
}
