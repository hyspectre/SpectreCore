package dev.spectrecore.equipment;

import dev.spectrecore.api.equipment.EquipmentService;
import dev.spectrecore.api.equipment.ReforgeDefinition;
import dev.spectrecore.api.equipment.ReforgeResult;
import dev.spectrecore.api.equipment.ReforgeStatus;
import dev.spectrecore.api.equipment.ReforgeStoneDefinition;
import dev.spectrecore.api.item.ItemDefinition;
import dev.spectrecore.api.item.ItemInstance;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Reforge application for unique equipment items; inventory consumption is delegated to the caller. */
public final class DefaultEquipmentService implements EquipmentService {
    public static final String REFORGE_DATA_KEY = "spectre:reforge";

    @Override
    public ReforgeResult applyReforge(
            ItemInstance equipment,
            ItemDefinition equipmentDefinition,
            ItemInstance stone,
            ItemDefinition stoneDefinition,
            ReforgeStoneDefinition stoneRule,
            ReforgeDefinition reforge) {
        Objects.requireNonNull(equipment, "equipment");
        Objects.requireNonNull(equipmentDefinition, "equipmentDefinition");
        Objects.requireNonNull(stone, "stone");
        Objects.requireNonNull(stoneDefinition, "stoneDefinition");
        Objects.requireNonNull(stoneRule, "stoneRule");
        Objects.requireNonNull(reforge, "reforge");

        if (!equipment.definitionId().equals(equipmentDefinition.id())
                || equipment.amount() != 1) {
            return new ReforgeResult(ReforgeStatus.INVALID_EQUIPMENT, java.util.Optional.empty());
        }
        if (!stone.definitionId().equals(stoneDefinition.id())
                || !stone.definitionId().equals(stoneRule.itemId())
                || !stoneRule.reforgeId().equals(reforge.id())
                || stone.amount() != 1) {
            return new ReforgeResult(ReforgeStatus.INVALID_STONE, java.util.Optional.empty());
        }
        if (!equipmentDefinition.tags().containsAll(reforge.requiredItemTags())) {
            return new ReforgeResult(ReforgeStatus.INCOMPATIBLE_EQUIPMENT, java.util.Optional.empty());
        }
        if (reforge.id().toString().equals(equipment.data().get(REFORGE_DATA_KEY))) {
            return new ReforgeResult(ReforgeStatus.ALREADY_APPLIED, java.util.Optional.empty());
        }

        Map<String, String> data = new HashMap<>(equipment.data());
        data.put(REFORGE_DATA_KEY, reforge.id().toString());
        ItemInstance reforged = new ItemInstance(
                equipment.definitionId(),
                1,
                equipment.instanceId().isPresent()
                        ? equipment.instanceId() : java.util.Optional.of(UUID.randomUUID()),
                data);
        return new ReforgeResult(ReforgeStatus.APPLIED, java.util.Optional.of(reforged));
    }
}
