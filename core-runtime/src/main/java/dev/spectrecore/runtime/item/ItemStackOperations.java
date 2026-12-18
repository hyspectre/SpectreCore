package dev.spectrecore.runtime.item;

import dev.spectrecore.api.item.ItemDefinition;
import dev.spectrecore.api.item.ItemInstance;
import java.util.Objects;
import java.util.Optional;

/** Shared stack validation, splitting and merging rules for all item-producing engines. */
public final class ItemStackOperations {
    public record Split(ItemInstance remaining, ItemInstance extracted) {
        public Split {
            Objects.requireNonNull(remaining, "remaining");
            Objects.requireNonNull(extracted, "extracted");
        }
    }

    public void validate(ItemInstance item, ItemDefinition definition) {
        Objects.requireNonNull(item, "item");
        Objects.requireNonNull(definition, "definition");
        if (!item.definitionId().equals(definition.id())) {
            throw new IllegalArgumentException("Item instance and definition IDs do not match");
        }
        if (item.amount() > definition.maxStackSize()) {
            throw new IllegalArgumentException("Item amount exceeds maximum stack size");
        }
    }

    public Split split(ItemInstance item, int extractedAmount, ItemDefinition definition) {
        validate(item, definition);
        if (item.instanceId().isPresent()) {
            throw new IllegalArgumentException("Unique item instances cannot be split");
        }
        if (extractedAmount < 1 || extractedAmount >= item.amount()) {
            throw new IllegalArgumentException("Split amount must be between one and stack amount minus one");
        }
        ItemInstance extracted = new ItemInstance(
                item.definitionId(), extractedAmount, Optional.empty(), item.data());
        ItemInstance remaining = new ItemInstance(
                item.definitionId(), item.amount() - extractedAmount, Optional.empty(), item.data());
        return new Split(remaining, extracted);
    }

    public Optional<ItemInstance> merge(
            ItemInstance first, ItemInstance second, ItemDefinition definition) {
        validate(first, definition);
        validate(second, definition);
        if (first.instanceId().isPresent() || second.instanceId().isPresent()) {
            return Optional.empty();
        }
        if (!first.definitionId().equals(second.definitionId()) || !first.data().equals(second.data())) {
            return Optional.empty();
        }
        int total = Math.addExact(first.amount(), second.amount());
        if (total > definition.maxStackSize()) {
            return Optional.empty();
        }
        return Optional.of(new ItemInstance(
                first.definitionId(), total, Optional.empty(), first.data()));
    }
}
