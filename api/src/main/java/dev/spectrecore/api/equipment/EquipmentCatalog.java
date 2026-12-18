package dev.spectrecore.api.equipment;

import dev.spectrecore.api.id.NamespacedId;
import java.util.Optional;

public interface EquipmentCatalog {
    EquipmentCatalogSnapshot snapshot();

    default Optional<ReforgeDefinition> findReforge(NamespacedId id) {
        return Optional.ofNullable(snapshot().reforges().get(id));
    }

    default Optional<ReforgeStoneDefinition> findStone(NamespacedId itemId) {
        return Optional.ofNullable(snapshot().stonesByItem().get(itemId));
    }
}
