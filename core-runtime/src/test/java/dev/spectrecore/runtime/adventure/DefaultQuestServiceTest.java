package dev.spectrecore.runtime.adventure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.spectrecore.api.adventure.QuestDefinition;
import dev.spectrecore.api.adventure.QuestObjectiveDefinition;
import dev.spectrecore.api.adventure.QuestProgressStatus;
import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.PlayerId;
import dev.spectrecore.api.id.TransactionId;
import dev.spectrecore.storage.sqlite.SqliteStorageProvider;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DefaultQuestServiceTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void recordsIdempotentProgressAndCompletesAllObjectives() {
        var storage = SqliteStorageProvider.open(
                temporaryDirectory.resolve("quests.db"), 64).toCompletableFuture().join();
        var service = new DefaultQuestService(storage);
        PlayerId player = new PlayerId(UUID.randomUUID());
        NamespacedId killed = NamespacedId.parse("spectre:event.mob_killed");
        NamespacedId gathered = NamespacedId.parse("spectre:event.resource_gathered");
        NamespacedId wolf = NamespacedId.parse("demo:wolf");
        NamespacedId herb = NamespacedId.parse("demo:herb");
        QuestDefinition quest = new QuestDefinition(NamespacedId.parse("demo:first_hunt"), List.of(
                new QuestObjectiveDefinition(NamespacedId.parse("demo:wolves"), killed, wolf, 2),
                new QuestObjectiveDefinition(NamespacedId.parse("demo:herbs"), gathered, herb, 3)));

        try {
            TransactionId firstId = TransactionId.create();
            var first = service.recordProgress(player, quest, killed, wolf, 1, firstId)
                    .toCompletableFuture().join();
            assertEquals(QuestProgressStatus.APPLIED, first.status());

            var duplicate = service.recordProgress(player, quest, killed, wolf, 1, firstId)
                    .toCompletableFuture().join();
            assertEquals(QuestProgressStatus.DUPLICATE, duplicate.status());

            var second = service.recordProgress(
                    player, quest, killed, wolf, 1, TransactionId.create()).toCompletableFuture().join();
            assertEquals(QuestProgressStatus.APPLIED, second.status());

            var third = service.recordProgress(
                    player, quest, gathered, herb, 3, TransactionId.create()).toCompletableFuture().join();
            assertEquals(QuestProgressStatus.COMPLETED, third.status());
            assertTrue(third.snapshot().completed());

            var alreadyCompleted = service.recordProgress(
                    player, quest, killed, wolf, 1, TransactionId.create()).toCompletableFuture().join();
            assertEquals(QuestProgressStatus.ALREADY_COMPLETED, alreadyCompleted.status());
        } finally {
            storage.closeAsync().toCompletableFuture().join();
        }
    }

    @Test
    void ignoresUnrelatedEventsAndPersistsProgress() {
        var storage = SqliteStorageProvider.open(
                temporaryDirectory.resolve("quest-persistence.db"), 64).toCompletableFuture().join();
        var service = new DefaultQuestService(storage);
        PlayerId player = new PlayerId(UUID.randomUUID());
        NamespacedId killed = NamespacedId.parse("spectre:event.mob_killed");
        NamespacedId wolf = NamespacedId.parse("demo:wolf");
        QuestDefinition quest = new QuestDefinition(NamespacedId.parse("demo:wolves"), List.of(
                new QuestObjectiveDefinition(NamespacedId.parse("demo:kill_wolves"), killed, wolf, 5)));

        try {
            var ignored = service.recordProgress(
                    player, quest, killed, NamespacedId.parse("demo:bear"), 1,
                    TransactionId.create()).toCompletableFuture().join();
            assertEquals(QuestProgressStatus.NOT_APPLICABLE, ignored.status());

            service.recordProgress(player, quest, killed, wolf, 2, TransactionId.create())
                    .toCompletableFuture().join();
            var state = service.state(player, quest).toCompletableFuture().join();
            assertEquals(2L, state.progress().get(NamespacedId.parse("demo:kill_wolves")));
            assertEquals(1L, state.revision());
        } finally {
            storage.closeAsync().toCompletableFuture().join();
        }
    }
}
