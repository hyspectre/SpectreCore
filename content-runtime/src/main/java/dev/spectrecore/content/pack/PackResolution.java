package dev.spectrecore.content.pack;

import java.util.List;
import java.util.Objects;

/** Deterministic result of validating and ordering a set of content packs. */
public record PackResolution(List<PackManifest> loadOrder, List<String> errors) {
    public PackResolution {
        loadOrder = List.copyOf(Objects.requireNonNull(loadOrder, "loadOrder"));
        errors = List.copyOf(Objects.requireNonNull(errors, "errors"));
        if (!errors.isEmpty() && !loadOrder.isEmpty()) {
            throw new IllegalArgumentException("Failed resolutions cannot expose a partial load order");
        }
    }

    public boolean successful() {
        return errors.isEmpty();
    }

    public static PackResolution success(List<PackManifest> order) {
        return new PackResolution(order, List.of());
    }

    public static PackResolution failure(List<String> errors) {
        return new PackResolution(List.of(), errors);
    }
}
