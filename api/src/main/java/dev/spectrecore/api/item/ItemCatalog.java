package dev.spectrecore.api.item;

import dev.spectrecore.api.id.NamespacedId;
import java.util.Optional;

/** Read-only item-definition catalog shared by all RPG engines. */
public interface ItemCatalog {
    ItemCatalogSnapshot snapshot();

    default Optional<ItemDefinition> find(NamespacedId itemId) {
        return Optional.ofNullable(snapshot().definitions().get(itemId));
    }
}
