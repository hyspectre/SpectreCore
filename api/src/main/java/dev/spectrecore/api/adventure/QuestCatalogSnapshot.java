package dev.spectrecore.api.adventure;

import dev.spectrecore.api.id.NamespacedId;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

public record QuestCatalogSnapshot(long generation, Map<NamespacedId, QuestDefinition> quests) {
    public QuestCatalogSnapshot {
        if (generation < 0) {
            throw new IllegalArgumentException("generation must be non-negative");
        }
        Objects.requireNonNull(quests, "quests");
        TreeMap<NamespacedId, QuestDefinition> copy = new TreeMap<>();
        quests.forEach((id, quest) -> {
            Objects.requireNonNull(id, "quest id");
            Objects.requireNonNull(quest, "quest");
            if (!id.equals(quest.id())) {
                throw new IllegalArgumentException("Quest catalog key does not match quest ID");
            }
            copy.put(id, quest);
        });
        quests = Collections.unmodifiableMap(copy);
    }
}
