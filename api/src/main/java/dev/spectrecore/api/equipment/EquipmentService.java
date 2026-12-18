package dev.spectrecore.api.equipment;

import dev.spectrecore.api.item.ItemDefinition;
import dev.spectrecore.api.item.ItemInstance;

public interface EquipmentService {
    ReforgeResult applyReforge(
            ItemInstance equipment,
            ItemDefinition equipmentDefinition,
            ItemInstance stone,
            ItemDefinition stoneDefinition,
            ReforgeStoneDefinition stoneRule,
            ReforgeDefinition reforge);
}
