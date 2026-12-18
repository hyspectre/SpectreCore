package dev.spectrecore.runtime.progression;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.PlayerId;
import dev.spectrecore.api.id.TransactionId;
import dev.spectrecore.api.progression.ProgressionStatus;
import dev.spectrecore.api.progression.ProgressionTrackDefinition;
import dev.spectrecore.runtime.transaction.DefaultTransactionExecutor;
import dev.spectrecore.storage.sqlite.SqliteStorageProvider;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DefaultProgressionServiceTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void grantsExperienceLevelsUpAndSupportsIdempotentRetries() {
        SqliteStorageProvider storage = SqliteStorageProvider.open(
                temporaryDirectory.resolve("progression.db"), 128).toCompletableFuture().join();
        DefaultProgressionService progression = new DefaultProgressionService(
                storage, new DefaultTransactionExecutor(storage));
        PlayerId player = new PlayerId(UUID.randomUUID());
        ProgressionTrackDefinition track = new ProgressionTrackDefinition(
                NamespacedId.parse("demo:mining"), List.of(0L, 100L, 250L, 500L));
        TransactionId grantId = TransactionId.create();

        try {
            var first = progression.grant(player, track, 120, grantId).toCompletableFuture().join();
            assertEquals(ProgressionStatus.APPLIED, first.status());
            assertEquals(2, first.progression().level());
            assertEquals(120, first.progression().experience());

            var duplicate = progression.grant(player, track, 120, grantId).toCompletableFuture().join();
            assertEquals(ProgressionStatus.DUPLICATE, duplicate.status());
            assertEquals(120, duplicate.progression().experience());

            var next = progression.grant(
                    player, track, 1_000, TransactionId.create()).toCompletableFuture().join();
            assertEquals(ProgressionStatus.APPLIED, next.status());
            assertEquals(4, next.progression().level());
            assertEquals(500, next.progression().experience());

            var capped = progression.grant(
                    player, track, 10, TransactionId.create()).toCompletableFuture().join();
            assertEquals(ProgressionStatus.MAX_LEVEL, capped.status());
            assertEquals(500, capped.progression().experience());
        } finally {
            storage.closeAsync().toCompletableFuture().join();
        }
    }

    @Test
    void rejectsInvalidTrackThresholdsAndExperienceAmounts() {
        assertThrows(IllegalArgumentException.class, () -> new ProgressionTrackDefinition(
                NamespacedId.parse("demo:bad"), List.of(0L, 100L, 90L)));
        assertThrows(IllegalArgumentException.class, () -> new ProgressionTrackDefinition(
                NamespacedId.parse("demo:bad"), List.of(1L, 100L)));

        SqliteStorageProvider storage = SqliteStorageProvider.open(
                temporaryDirectory.resolve("invalid.db"), 64).toCompletableFuture().join();
        DefaultProgressionService progression = new DefaultProgressionService(
                storage, new DefaultTransactionExecutor(storage));
        try {
            assertThrows(CompletionException.class, () -> progression.grant(
                    new PlayerId(UUID.randomUUID()),
                    new ProgressionTrackDefinition(NamespacedId.parse("demo:mining"), List.of(0L)),
                    0, TransactionId.create()).toCompletableFuture().join());
        } finally {
            storage.closeAsync().toCompletableFuture().join();
        }
    }
}
