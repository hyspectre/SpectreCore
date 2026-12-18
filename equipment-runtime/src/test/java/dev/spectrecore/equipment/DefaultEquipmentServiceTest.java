package dev.spectrecore.equipment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.spectrecore.api.attribute.AttributeModifier;
import dev.spectrecore.api.attribute.AttributeOperation;
import dev.spectrecore.api.equipment.ReforgeDefinition;
import dev.spectrecore.api.equipment.ReforgeStatus;
import dev.spectrecore.api.equipment.ReforgeStoneDefinition;
import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.item.ItemDefinition;
import dev.spectrecore.api.item.ItemInstance;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DefaultEquipmentServiceTest {
    private static final NamespacedId SWORD = NamespacedId.parse("demo:sword");
    private static final NamespacedId STONE = NamespacedId.parse("demo:sharp_stone");
    private static final NamespacedId WEAPON = NamespacedId.parse("spectre:equipment.weapon");
    private static final NamespacedId ATTACK = NamespacedId.parse("spectre:attribute.attack");

    @Test
    void appliesReforgeAndPreservesUniqueIdentityAndExistingData() {
        ItemDefinition sword = new ItemDefinition(
                SWORD, "Sword", Optional.empty(), 1, Set.of(WEAPON), Map.of());
        ItemDefinition stone = new ItemDefinition(
                STONE, "Sharp Stone", Optional.empty(), 1, Set.of(), Map.of());
        ItemInstance equipment = new ItemInstance(
                SWORD, 1, Optional.empty(), Map.of("demo:quality", "rare"));
        ReforgeDefinition reforge = new ReforgeDefinition(
                NamespacedId.parse("demo:sharp"),
                Set.of(WEAPON),
                List.of(new AttributeModifier(
                        NamespacedId.parse("demo:sharp.attack"), ATTACK,
                        AttributeOperation.ADD, 5.0, 0)));
        ReforgeStoneDefinition rule = new ReforgeStoneDefinition(STONE, reforge.id());

        var result = new DefaultEquipmentService().applyReforge(
                equipment, sword, ItemInstance.stack(STONE, 1), stone, rule, reforge);

        assertEquals(ReforgeStatus.APPLIED, result.status());
        var reforged = result.equipment().orElseThrow();
        assertTrue(reforged.instanceId().isPresent());
        assertEquals("rare", reforged.data().get("demo:quality"));
        assertEquals("demo:sharp", reforged.data().get(DefaultEquipmentService.REFORGE_DATA_KEY));
    }

    @Test
    void rejectsIncompatibleItemsAndIncorrectStoneMappings() {
        ItemDefinition sword = new ItemDefinition(
                SWORD, "Sword", Optional.empty(), 1, Set.of(), Map.of());
        ItemDefinition stone = new ItemDefinition(
                STONE, "Sharp Stone", Optional.empty(), 1, Set.of(), Map.of());
        ReforgeDefinition reforge = new ReforgeDefinition(
                NamespacedId.parse("demo:sharp"), Set.of(WEAPON), List.of());
        var service = new DefaultEquipmentService();

        var incompatible = service.applyReforge(
                ItemInstance.stack(SWORD, 1), sword,
                ItemInstance.stack(STONE, 1), stone,
                new ReforgeStoneDefinition(STONE, reforge.id()), reforge);
        assertEquals(ReforgeStatus.INCOMPATIBLE_EQUIPMENT, incompatible.status());

        var invalidStone = service.applyReforge(
                ItemInstance.stack(SWORD, 1),
                new ItemDefinition(SWORD, "Sword", Optional.empty(), 1, Set.of(WEAPON), Map.of()),
                ItemInstance.stack(STONE, 1), stone,
                new ReforgeStoneDefinition(STONE, NamespacedId.parse("demo:other")), reforge);
        assertEquals(ReforgeStatus.INVALID_STONE, invalidStone.status());
    }
}
