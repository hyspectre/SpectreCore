package dev.spectrecore.dungeon;

import dev.spectrecore.api.dungeon.DungeonRunSnapshot;
import dev.spectrecore.api.id.TransactionId;
import java.util.List;
import java.util.Objects;

/** Durable state required to resume one active dungeon run without losing event idempotency. */
public record PersistedDungeonRun(DungeonRunSnapshot snapshot, List<TransactionId> processedEvents) {
    public PersistedDungeonRun {
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(processedEvents, "processedEvents");
        processedEvents = List.copyOf(processedEvents);
        if (processedEvents.size() > 10_000
                || processedEvents.stream().anyMatch(Objects::isNull)
                || processedEvents.stream().distinct().count() != processedEvents.size()) {
            throw new IllegalArgumentException("Invalid persisted dungeon event history");
        }
    }
}
