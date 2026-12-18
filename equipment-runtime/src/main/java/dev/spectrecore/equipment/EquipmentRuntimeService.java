package dev.spectrecore.equipment;

import dev.spectrecore.api.attribute.AttributeModifier;
import dev.spectrecore.api.attribute.AttributeSnapshot;
import dev.spectrecore.api.equipment.EquipmentCatalog;
import dev.spectrecore.api.equipment.EquipmentCatalogSnapshot;
import dev.spectrecore.api.equipment.EquipmentReloadResult;
import dev.spectrecore.api.equipment.ReforgeDefinition;
import dev.spectrecore.api.equipment.ReforgeResult;
import dev.spectrecore.api.equipment.ReforgeStatus;
import dev.spectrecore.api.item.ItemCatalog;
import dev.spectrecore.api.item.ItemCatalogSnapshot;
import dev.spectrecore.api.item.ItemInstance;
import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.content.ContentSnapshot;
import dev.spectrecore.content.pack.ContentPackException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/** Content-backed reforge and reforge-stone catalog. */
public final class EquipmentRuntimeService implements EquipmentCatalog {
    private static final NamespacedId REFORGE_TYPE = NamespacedId.parse("spectre:reforge");
    private static final NamespacedId STONE_TYPE = NamespacedId.parse("spectre:reforge_stone");

    private final EquipmentDefinitionParser parser;
    private final DefaultEquipmentService equipment;
    private final ItemCatalog items;
    private final AtomicReference<EquipmentCatalogSnapshot> current =
            new AtomicReference<>(new EquipmentCatalogSnapshot(0, Map.of(), Map.of()));

    public EquipmentRuntimeService(
            EquipmentDefinitionParser parser, DefaultEquipmentService equipment, ItemCatalog items) {
        this.parser = Objects.requireNonNull(parser, "parser");
        this.equipment = Objects.requireNonNull(equipment, "equipment");
        this.items = Objects.requireNonNull(items, "items");
    }

    @Override
    public EquipmentCatalogSnapshot snapshot() {
        return current.get();
    }

    public EquipmentReloadResult reload(ContentSnapshot content) {
        Objects.requireNonNull(content, "content");
        EquipmentCatalogSnapshot previous = current.get();
        if (content.generation() <= previous.generation()) {
            return new EquipmentReloadResult(false, previous,
                    List.of("Equipment catalog cannot move backwards or reload the same generation"));
        }
        ItemCatalogSnapshot itemSnapshot = items.snapshot();
        if (itemSnapshot.generation() != content.generation()) {
            return new EquipmentReloadResult(false, previous,
                    List.of("Equipment definitions require the matching item catalog generation"));
        }
        Map<NamespacedId, ReforgeDefinition> reforges = new TreeMap<>();
        Map<NamespacedId, dev.spectrecore.api.equipment.ReforgeStoneDefinition> stones = new TreeMap<>();
        List<String> errors = new ArrayList<>();
        try {
            content.definitions().values().stream()
                    .filter(definition -> definition.type().equals(REFORGE_TYPE))
                    .forEach(definition -> reforges.put(definition.id(), parser.parseReforge(definition)));
            content.definitions().values().stream()
                    .filter(definition -> definition.type().equals(STONE_TYPE))
                    .forEach(definition -> {
                        var stone = parser.parseStone(definition);
                        if (!itemSnapshot.definitions().containsKey(stone.itemId())) {
                            throw new ContentPackException("Reforge stone references unknown item: " + stone.itemId());
                        }
                        if (!reforges.containsKey(stone.reforgeId())) {
                            throw new ContentPackException("Reforge stone references unknown reforge: "
                                    + stone.reforgeId());
                        }
                        if (stones.putIfAbsent(stone.itemId(), stone) != null) {
                            throw new ContentPackException("Duplicate reforge stone mapping: " + stone.itemId());
                        }
                    });
        } catch (RuntimeException failure) {
            errors.add(failure.getMessage() == null
                    ? failure.getClass().getSimpleName() : failure.getMessage());
        }
        if (!errors.isEmpty()) {
            return new EquipmentReloadResult(false, previous, errors);
        }

        EquipmentCatalogSnapshot candidate = new EquipmentCatalogSnapshot(
                content.generation(), reforges, stones);
        if (!current.compareAndSet(previous, candidate)) {
            return new EquipmentReloadResult(false, current.get(),
                    List.of("Equipment catalog changed during reload; candidate was not installed"));
        }
        return new EquipmentReloadResult(true, candidate, List.of());
    }

    public ReforgeResult applyReforge(ItemInstance item, ItemInstance stone) {
        Objects.requireNonNull(item, "item");
        Objects.requireNonNull(stone, "stone");
        EquipmentCatalogSnapshot equipmentSnapshot = current.get();
        ItemCatalogSnapshot itemSnapshot = items.snapshot();
        if (itemSnapshot.generation() != equipmentSnapshot.generation()) {
            return new ReforgeResult(ReforgeStatus.INVALID_EQUIPMENT, Optional.empty());
        }
        var stoneRule = equipmentSnapshot.stonesByItem().get(stone.definitionId());
        var itemDefinition = itemSnapshot.definitions().get(item.definitionId());
        var stoneDefinition = itemSnapshot.definitions().get(stone.definitionId());
        if (stoneRule == null || stoneDefinition == null) {
            return new ReforgeResult(ReforgeStatus.INVALID_STONE, Optional.empty());
        }
        if (itemDefinition == null) {
            return new ReforgeResult(ReforgeStatus.INVALID_EQUIPMENT, Optional.empty());
        }
        var reforge = equipmentSnapshot.reforges().get(stoneRule.reforgeId());
        if (reforge == null) {
            return new ReforgeResult(ReforgeStatus.INVALID_STONE, Optional.empty());
        }
        return equipment.applyReforge(item, itemDefinition, stone, stoneDefinition, stoneRule, reforge);
    }

    public AttributeSnapshot withEquipmentModifiers(
            AttributeSnapshot base, List<ItemInstance> equippedItems) {
        Objects.requireNonNull(base, "base");
        Objects.requireNonNull(equippedItems, "equippedItems");
        List<AttributeModifier> combined = new ArrayList<>(base.modifiers());
        Set<UUID> instanceIds = new HashSet<>();
        for (int slot = 0; slot < equippedItems.size(); slot++) {
            ItemInstance item = Objects.requireNonNull(equippedItems.get(slot), "equipped item");
            if (item.instanceId().isPresent() && !instanceIds.add(item.instanceId().orElseThrow())) {
                throw new IllegalArgumentException("The same unique equipment instance appears more than once");
            }
            String identity = item.instanceId().map(UUID::toString).orElse("slot-" + slot);
            for (AttributeModifier modifier : modifiersFor(item)) {
                NamespacedId derivedId = NamespacedId.parse(
                        "spectre:equipment." + identity + "." + modifier.id().namespace()
                                + "." + modifier.id().value());
                combined.add(new AttributeModifier(
                        derivedId, modifier.attributeId(), modifier.operation(),
                        modifier.amount(), modifier.priority()));
            }
        }
        return new AttributeSnapshot(base.generation(), base.baseValues(), combined);
    }

    public List<AttributeModifier> modifiersFor(ItemInstance item) {
        Objects.requireNonNull(item, "item");
        String id = item.data().get(DefaultEquipmentService.REFORGE_DATA_KEY);
        if (id == null) {
            return List.of();
        }
        try {
            return findReforge(NamespacedId.parse(id))
                    .map(ReforgeDefinition::modifiers)
                    .orElseGet(List::of);
        } catch (IllegalArgumentException invalidStoredId) {
            return List.of();
        }
    }
}
