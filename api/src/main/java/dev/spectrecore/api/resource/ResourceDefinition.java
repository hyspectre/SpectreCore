package dev.spectrecore.api.resource;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.loot.LootTableDefinition;
import java.time.Duration;
import java.util.Collections;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/** Configurable gathering action definition shared by mining, fishing and harvesting. */
public record ResourceDefinition(
        NamespacedId id,
        ResourceKind kind,
        Duration cooldown,
        Set<NamespacedId> requiredToolTags,
        LootTableDefinition lootTable,
        Set<NamespacedId> targets) {
    public ResourceDefinition {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(cooldown, "cooldown");
        Objects.requireNonNull(requiredToolTags, "requiredToolTags");
        Objects.requireNonNull(lootTable, "lootTable");
        Objects.requireNonNull(targets, "targets");
        if (cooldown.isNegative() || cooldown.compareTo(Duration.ofDays(30)) > 0) {
            throw new IllegalArgumentException("cooldown must be between zero and 30 days");
        }
        TreeSet<NamespacedId> tags = new TreeSet<>();
        for (NamespacedId tag : requiredToolTags) {
            tags.add(Objects.requireNonNull(tag, "required tool tag"));
        }
        requiredToolTags = Collections.unmodifiableSet(tags);
        TreeSet<NamespacedId> targetCopy = new TreeSet<>();
        for (NamespacedId target : targets) {
            targetCopy.add(Objects.requireNonNull(target, "resource target"));
        }
        targets = Collections.unmodifiableSet(targetCopy);
    }

    public ResourceDefinition(
            NamespacedId id, ResourceKind kind, Duration cooldown,
            Set<NamespacedId> requiredToolTags, LootTableDefinition lootTable) {
        this(id, kind, cooldown, requiredToolTags, lootTable, Set.of());
    }
}
