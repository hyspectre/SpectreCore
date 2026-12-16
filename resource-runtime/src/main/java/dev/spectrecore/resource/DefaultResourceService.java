package dev.spectrecore.resource;

import dev.spectrecore.api.cooldown.CooldownKey;
import dev.spectrecore.api.cooldown.CooldownResult;
import dev.spectrecore.api.cooldown.CooldownService;
import dev.spectrecore.api.cooldown.CooldownStatus;
import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.PlayerId;
import dev.spectrecore.api.item.ItemCatalog;
import dev.spectrecore.api.item.ItemDefinition;
import dev.spectrecore.api.item.ItemInstance;
import dev.spectrecore.api.loot.LootService;
import dev.spectrecore.api.resource.ResourceActionResult;
import dev.spectrecore.api.resource.ResourceActionStatus;
import dev.spectrecore.api.resource.ResourceDefinition;
import dev.spectrecore.api.resource.ResourceService;
import dev.spectrecore.runtime.item.ItemStackOperations;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.random.RandomGenerator;
import java.util.function.Supplier;

/** Generic resource gathering engine; Paper listeners decide when a gather attempt occurs. */
public final class DefaultResourceService implements ResourceService {
    private final Map<NamespacedId, ResourceDefinition> definitions;
    private final ItemCatalog items;
    private final LootService loot;
    private final CooldownService cooldowns;
    private final Supplier<RandomGenerator> randomFactory;
    private final ItemStackOperations stackOperations = new ItemStackOperations();

    public DefaultResourceService(
            Map<NamespacedId, ResourceDefinition> definitions,
            ItemCatalog items,
            LootService loot,
            CooldownService cooldowns,
            Supplier<RandomGenerator> randomFactory) {
        Objects.requireNonNull(definitions, "definitions");
        TreeMap<NamespacedId, ResourceDefinition> copy = new TreeMap<>();
        definitions.forEach((id, definition) -> {
            Objects.requireNonNull(id, "resource id");
            Objects.requireNonNull(definition, "resource definition");
            if (!id.equals(definition.id())) {
                throw new IllegalArgumentException("Resource map key does not match definition ID");
            }
            copy.put(id, definition);
        });
        this.definitions = Map.copyOf(copy);
        this.items = Objects.requireNonNull(items, "items");
        this.loot = Objects.requireNonNull(loot, "loot");
        this.cooldowns = Objects.requireNonNull(cooldowns, "cooldowns");
        this.randomFactory = Objects.requireNonNull(randomFactory, "randomFactory");
    }

    @Override
    public ResourceActionResult gather(
            PlayerId playerId, NamespacedId resourceId, Optional<ItemInstance> tool) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(resourceId, "resourceId");
        Objects.requireNonNull(tool, "tool");
        ResourceDefinition definition = definitions.get(resourceId);
        if (definition == null) {
            return result(ResourceActionStatus.UNKNOWN_RESOURCE);
        }

        if (!definition.requiredToolTags().isEmpty()) {
            if (tool.isEmpty()) {
                return result(ResourceActionStatus.INVALID_TOOL);
            }
            ItemInstance toolInstance = tool.orElseThrow();
            ItemDefinition toolDefinition = items.find(toolInstance.definitionId()).orElse(null);
            if (toolDefinition == null
                    || !toolDefinition.tags().containsAll(definition.requiredToolTags())) {
                return result(ResourceActionStatus.INVALID_TOOL);
            }
            try {
                stackOperations.validate(toolInstance, toolDefinition);
            } catch (IllegalArgumentException failure) {
                return result(ResourceActionStatus.INVALID_TOOL);
            }
        }

        CooldownKey cooldownKey = new CooldownKey(playerId, definition.id());
        CooldownResult cooldown = cooldowns.acquire(cooldownKey, definition.cooldown());
        if (cooldown.status() == CooldownStatus.ACTIVE) {
            return new ResourceActionResult(
                    ResourceActionStatus.COOLDOWN, List.of(), cooldown.remaining());
        }
        if (cooldown.status() == CooldownStatus.CAPACITY_REACHED) {
            return result(ResourceActionStatus.CAPACITY_REACHED);
        }

        try {
            List<ItemInstance> rewards = loot.roll(
                    definition.lootTable(), items, randomFactory.get());
            return new ResourceActionResult(ResourceActionStatus.SUCCESS, rewards, Duration.ZERO);
        } catch (RuntimeException failure) {
            cooldowns.clear(cooldownKey);
            return result(ResourceActionStatus.INVALID_DEFINITION);
        }
    }

    private static ResourceActionResult result(ResourceActionStatus status) {
        return new ResourceActionResult(status, List.of(), Duration.ZERO);
    }
}
