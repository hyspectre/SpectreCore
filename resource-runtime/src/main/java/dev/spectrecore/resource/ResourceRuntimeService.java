package dev.spectrecore.resource;

import dev.spectrecore.api.cooldown.CooldownService;
import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.PlayerId;
import dev.spectrecore.api.item.ItemCatalog;
import dev.spectrecore.api.item.ItemInstance;
import dev.spectrecore.api.loot.LootService;
import dev.spectrecore.api.resource.ResourceActionResult;
import dev.spectrecore.api.resource.ResourceActionStatus;
import dev.spectrecore.api.resource.ResourceCatalogSnapshot;
import dev.spectrecore.api.resource.ResourceDefinition;
import dev.spectrecore.api.resource.ResourceReloadResult;
import dev.spectrecore.api.resource.ResourceService;
import dev.spectrecore.content.ContentSnapshot;
import dev.spectrecore.content.pack.ContentPackException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.random.RandomGenerator;
import java.util.function.Supplier;

/** Atomic resource catalog and gathering-service projection from content generations. */
public final class ResourceRuntimeService implements ResourceService {
    private static final NamespacedId RESOURCE_TYPE = NamespacedId.parse("spectre:resource");

    private record TargetKey(dev.spectrecore.api.resource.ResourceKind kind, NamespacedId target) {
    }

    private record RuntimeView(
            ResourceCatalogSnapshot snapshot,
            ResourceService service,
            Map<TargetKey, ResourceDefinition> targets) {
    }

    private final ResourceDefinitionParser parser;
    private final ItemCatalog items;
    private final LootService loot;
    private final CooldownService cooldowns;
    private final Supplier<RandomGenerator> randomFactory;
    private final AtomicReference<RuntimeView> current;

    public ResourceRuntimeService(
            ResourceDefinitionParser parser,
            ItemCatalog items,
            LootService loot,
            CooldownService cooldowns,
            Supplier<RandomGenerator> randomFactory) {
        this.parser = Objects.requireNonNull(parser, "parser");
        this.items = Objects.requireNonNull(items, "items");
        this.loot = Objects.requireNonNull(loot, "loot");
        this.cooldowns = Objects.requireNonNull(cooldowns, "cooldowns");
        this.randomFactory = Objects.requireNonNull(randomFactory, "randomFactory");
        ResourceCatalogSnapshot empty = new ResourceCatalogSnapshot(0, Map.of());
        current = new AtomicReference<>(new RuntimeView(empty,
                new DefaultResourceService(Map.of(), items, loot, cooldowns, randomFactory), Map.of()));
    }

    public ResourceCatalogSnapshot snapshot() {
        return current.get().snapshot();
    }

    public ResourceReloadResult reload(ContentSnapshot content) {
        Objects.requireNonNull(content, "content");
        RuntimeView previous = current.get();
        if (content.generation() <= previous.snapshot().generation()) {
            return new ResourceReloadResult(false, previous.snapshot(),
                    List.of("Resource catalog cannot move backwards or reload the same generation"));
        }
        if (items.snapshot().generation() != content.generation()) {
            return new ResourceReloadResult(false, previous.snapshot(),
                    List.of("Resource definitions require the matching item catalog generation"));
        }

        Map<NamespacedId, ResourceDefinition> definitions = new TreeMap<>();
        Map<TargetKey, ResourceDefinition> targetIndex = new java.util.HashMap<>();
        List<String> errors = new ArrayList<>();
        try {
            content.definitions().values().stream()
                    .filter(definition -> definition.type().equals(RESOURCE_TYPE))
                    .forEach(document -> {
                        ResourceDefinition resource = parser.parse(document);
                        for (var entry : resource.lootTable().entries()) {
                            if (items.find(entry.itemId()).isEmpty()) {
                                throw new ContentPackException("Resource " + resource.id()
                                        + " references unknown loot item " + entry.itemId());
                            }
                        }
                        for (NamespacedId target : resource.targets()) {
                            TargetKey key = new TargetKey(resource.kind(), target);
                            ResourceDefinition previousOwner = targetIndex.putIfAbsent(key, resource);
                            if (previousOwner != null) {
                                throw new ContentPackException("Resource target " + target + " for "
                                        + resource.kind() + " is already assigned to " + previousOwner.id());
                            }
                        }
                        definitions.put(resource.id(), resource);
                    });
        } catch (RuntimeException failure) {
            errors.add(failure.getMessage() == null
                    ? failure.getClass().getSimpleName() : failure.getMessage());
        }
        if (!errors.isEmpty()) {
            return new ResourceReloadResult(false, previous.snapshot(), errors);
        }

        ResourceCatalogSnapshot candidate = new ResourceCatalogSnapshot(content.generation(), definitions);
        ResourceService service = new DefaultResourceService(
                definitions, items, loot, cooldowns, randomFactory);
        RuntimeView replacement = new RuntimeView(candidate, service, Map.copyOf(targetIndex));
        if (!current.compareAndSet(previous, replacement)) {
            return new ResourceReloadResult(false, current.get().snapshot(),
                    List.of("Resource catalog changed during reload; candidate was not installed"));
        }
        return new ResourceReloadResult(true, candidate, List.of());
    }

    /** Allocation-free target probe for high-frequency Paper event paths. */
    public boolean hasTarget(
            dev.spectrecore.api.resource.ResourceKind kind, NamespacedId target) {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(target, "target");
        return current.get().targets().containsKey(new TargetKey(kind, target));
    }

    public List<ResourceDefinition> forTarget(
            dev.spectrecore.api.resource.ResourceKind kind, NamespacedId target) {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(target, "target");
        ResourceDefinition definition = current.get().targets().get(new TargetKey(kind, target));
        return definition == null ? List.of() : List.of(definition);
    }

    public ResourceActionResult gatherForTarget(
            PlayerId playerId,
            dev.spectrecore.api.resource.ResourceKind kind,
            NamespacedId target,
            Optional<ItemInstance> tool) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(tool, "tool");
        RuntimeView view = current.get();
        if (items.snapshot().generation() != view.snapshot().generation()) {
            return new ResourceActionResult(
                    ResourceActionStatus.INVALID_DEFINITION, List.of(), java.time.Duration.ZERO);
        }
        ResourceDefinition definition = view.targets().get(new TargetKey(kind, target));
        if (definition == null) {
            return new ResourceActionResult(
                    ResourceActionStatus.UNKNOWN_RESOURCE, List.of(), java.time.Duration.ZERO);
        }
        return view.service().gather(playerId, definition.id(), tool);
    }

    @Override
    public ResourceActionResult gather(
            PlayerId playerId, NamespacedId resourceId, Optional<ItemInstance> tool) {
        RuntimeView view = current.get();
        if (items.snapshot().generation() != view.snapshot().generation()) {
            return new ResourceActionResult(
                    ResourceActionStatus.INVALID_DEFINITION, List.of(), java.time.Duration.ZERO);
        }
        return view.service().gather(playerId, resourceId, tool);
    }
}
