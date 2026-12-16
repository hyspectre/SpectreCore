package dev.spectrecore.item;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.item.ItemCatalog;
import dev.spectrecore.api.item.ItemCatalogSnapshot;
import dev.spectrecore.content.ContentSnapshot;
import dev.spectrecore.content.pack.ContentPackException;
import java.util.ArrayList;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicReference;

/** Item Core catalog projection built atomically from generic content definitions. */
public final class ItemRuntimeService implements ItemCatalog {
    private static final NamespacedId ITEM_TYPE = NamespacedId.parse("spectre:item");

    private final ItemDefinitionParser parser;
    private final AtomicReference<ItemCatalogSnapshot> current =
            new AtomicReference<>(new ItemCatalogSnapshot(0, Map.of()));

    public ItemRuntimeService(ItemDefinitionParser parser) {
        this.parser = Objects.requireNonNull(parser, "parser");
    }

    @Override
    public ItemCatalogSnapshot snapshot() {
        return current.get();
    }

    public ItemReloadResult reload(ContentSnapshot content) {
        Objects.requireNonNull(content, "content");
        ItemCatalogSnapshot previous = current.get();
        if (content.generation() <= previous.generation()) {
            return new ItemReloadResult(false, previous,
                    java.util.List.of("Item catalog cannot move backwards or reload the same generation"));
        }

        Map<NamespacedId, dev.spectrecore.api.item.ItemDefinition> definitions = new TreeMap<>();
        ArrayList<String> errors = new ArrayList<>();
        try {
            content.definitions().values().stream()
                    .filter(definition -> definition.type().equals(ITEM_TYPE))
                    .forEach(definition -> definitions.put(definition.id(), parser.parse(definition)));
        } catch (ContentPackException | IllegalArgumentException failure) {
            errors.add(failure.getMessage());
        } catch (RuntimeException failure) {
            errors.add("Unexpected item definition failure: " + failure.getMessage());
        }
        if (!errors.isEmpty()) {
            return new ItemReloadResult(false, previous, errors);
        }

        ItemCatalogSnapshot candidate = new ItemCatalogSnapshot(content.generation(), definitions);
        if (!current.compareAndSet(previous, candidate)) {
            return new ItemReloadResult(false, current.get(),
                    java.util.List.of("Item catalog changed during reload; candidate was not installed"));
        }
        return new ItemReloadResult(true, candidate, java.util.List.of());
    }
}
