package dev.spectrecore.api.activity;

import dev.spectrecore.api.id.NamespacedId;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

public record ActivityCatalogSnapshot(long generation, Map<NamespacedId, ActivityDefinition> activities) {
    public ActivityCatalogSnapshot {
        if (generation < 0) {
            throw new IllegalArgumentException("generation must be non-negative");
        }
        Objects.requireNonNull(activities, "activities");
        TreeMap<NamespacedId, ActivityDefinition> copy = new TreeMap<>();
        activities.forEach((id, activity) -> {
            Objects.requireNonNull(id, "activity id");
            Objects.requireNonNull(activity, "activity");
            if (!id.equals(activity.id())) {
                throw new IllegalArgumentException("Activity catalog key does not match definition ID");
            }
            copy.put(id, activity);
        });
        activities = Collections.unmodifiableMap(copy);
    }
}
