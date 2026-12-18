package dev.spectrecore.api.adventure;

import java.util.List;
import java.util.Objects;

public record QuestReloadResult(boolean successful, QuestCatalogSnapshot snapshot, List<String> errors) {
    public QuestReloadResult {
        Objects.requireNonNull(snapshot, "snapshot");
        errors = List.copyOf(Objects.requireNonNull(errors, "errors"));
        if (successful && !errors.isEmpty()) {
            throw new IllegalArgumentException("Successful quest reload cannot contain errors");
        }
    }
}
