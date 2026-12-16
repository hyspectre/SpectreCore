package dev.spectrecore.api.progression;

import dev.spectrecore.api.id.NamespacedId;
import java.util.Optional;

public interface ProgressionCatalog {
    ProgressionCatalogSnapshot snapshot();

    default Optional<ProgressionTrackDefinition> find(NamespacedId trackId) {
        return Optional.ofNullable(snapshot().tracks().get(trackId));
    }
}
