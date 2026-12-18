package dev.spectrecore.api.equipment;

import java.util.List;
import java.util.Objects;

public record EquipmentReloadResult(
        boolean successful, EquipmentCatalogSnapshot snapshot, List<String> errors) {
    public EquipmentReloadResult {
        Objects.requireNonNull(snapshot, "snapshot");
        errors = List.copyOf(Objects.requireNonNull(errors, "errors"));
        if (successful && !errors.isEmpty()) {
            throw new IllegalArgumentException("Successful equipment reload cannot contain errors");
        }
    }
}
