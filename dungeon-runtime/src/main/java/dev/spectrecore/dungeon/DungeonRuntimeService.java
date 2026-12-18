package dev.spectrecore.dungeon;

import dev.spectrecore.api.dungeon.DungeonCatalog;
import dev.spectrecore.api.dungeon.DungeonCatalogSnapshot;
import dev.spectrecore.api.dungeon.DungeonDefinition;
import dev.spectrecore.api.dungeon.DungeonOperationStatus;
import dev.spectrecore.api.dungeon.DungeonReloadResult;
import dev.spectrecore.api.dungeon.DungeonRunId;
import dev.spectrecore.api.dungeon.DungeonRunResult;
import dev.spectrecore.api.dungeon.DungeonRunSnapshot;
import dev.spectrecore.api.dungeon.DungeonService;
import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.TransactionId;
import dev.spectrecore.api.social.PartyId;
import dev.spectrecore.api.social.PartySnapshot;
import dev.spectrecore.content.ContentSnapshot;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicReference;

/** Content-backed dungeon definitions and run-service facade. */
public final class DungeonRuntimeService implements DungeonCatalog {
    private static final NamespacedId DUNGEON_TYPE = NamespacedId.parse("spectre:dungeon");

    private final DungeonDefinitionParser parser;
    private final DungeonService runs;
    private final AtomicReference<DungeonCatalogSnapshot> current =
            new AtomicReference<>(new DungeonCatalogSnapshot(0, Map.of()));

    public DungeonRuntimeService(DungeonDefinitionParser parser, DungeonService runs) {
        this.parser = Objects.requireNonNull(parser, "parser");
        this.runs = Objects.requireNonNull(runs, "runs");
    }

    @Override
    public DungeonCatalogSnapshot snapshot() {
        return current.get();
    }

    public DungeonReloadResult reload(ContentSnapshot content) {
        Objects.requireNonNull(content, "content");
        DungeonCatalogSnapshot previous = current.get();
        if (content.generation() <= previous.generation()) {
            return new DungeonReloadResult(false, previous,
                    List.of("Dungeon catalog cannot move backwards or reload the same generation"));
        }
        Map<NamespacedId, DungeonDefinition> definitions = new TreeMap<>();
        List<String> errors = new ArrayList<>();
        try {
            content.definitions().values().stream()
                    .filter(definition -> definition.type().equals(DUNGEON_TYPE))
                    .forEach(definition -> definitions.put(definition.id(), parser.parse(definition)));
        } catch (RuntimeException failure) {
            errors.add(failure.getMessage() == null
                    ? failure.getClass().getSimpleName() : failure.getMessage());
        }
        if (!errors.isEmpty()) {
            return new DungeonReloadResult(false, previous, errors);
        }
        DungeonCatalogSnapshot candidate = new DungeonCatalogSnapshot(content.generation(), definitions);
        if (!current.compareAndSet(previous, candidate)) {
            return new DungeonReloadResult(false, current.get(),
                    List.of("Dungeon catalog changed during reload; candidate was not installed"));
        }
        return new DungeonReloadResult(true, candidate, List.of());
    }

    public DungeonRunResult start(NamespacedId dungeonId, PartySnapshot party) {
        DungeonDefinition definition = find(dungeonId).orElse(null);
        return definition == null
                ? new DungeonRunResult(DungeonOperationStatus.DUNGEON_NOT_FOUND, Optional.empty())
                : runs.start(definition, party);
    }

    public DungeonRunResult recordProgress(
            DungeonRunId runId, NamespacedId eventType, NamespacedId targetId,
            long amount, TransactionId eventId) {
        return runs.recordProgress(runId, eventType, targetId, amount, eventId);
    }

    public DungeonRunResult extract(DungeonRunId runId) {
        return runs.extract(runId);
    }

    public DungeonRunResult fail(DungeonRunId runId) {
        return runs.fail(runId);
    }

    public Optional<DungeonRunSnapshot> find(DungeonRunId runId) {
        return runs.find(runId);
    }

    public Optional<DungeonRunSnapshot> activeRunForParty(PartyId partyId) {
        return runs.activeRunForParty(partyId);
    }
}
