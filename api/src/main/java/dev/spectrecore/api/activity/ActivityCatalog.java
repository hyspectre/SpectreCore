package dev.spectrecore.api.activity;

import dev.spectrecore.api.id.NamespacedId;
import java.util.Optional;

public interface ActivityCatalog {
    ActivityCatalogSnapshot snapshot();

    default Optional<ActivityDefinition> find(NamespacedId id) {
        return Optional.ofNullable(snapshot().activities().get(id));
    }
}
