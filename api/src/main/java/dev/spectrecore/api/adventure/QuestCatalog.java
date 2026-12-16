package dev.spectrecore.api.adventure;

import dev.spectrecore.api.id.NamespacedId;
import java.util.Optional;

public interface QuestCatalog {
    QuestCatalogSnapshot snapshot();

    default Optional<QuestDefinition> find(NamespacedId questId) {
        return Optional.ofNullable(snapshot().quests().get(questId));
    }
}
