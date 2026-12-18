package dev.spectrecore.runtime.delivery;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.spectrecore.api.id.PlayerId;
import dev.spectrecore.storage.sqlite.SqliteStorageProvider;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PersistentDeliveryQueueTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void grantsSurviveRestartAndAreAcknowledgedIndividually() {
        Path database = temporaryDirectory.resolve("delivery.db");
        PlayerId player = new PlayerId(UUID.randomUUID());
        UUID firstId = UUID.randomUUID();
        UUID secondId = UUID.randomUUID();

        SqliteStorageProvider firstStorage = SqliteStorageProvider.open(database, 64)
                .toCompletableFuture().join();
        PersistentDeliveryQueue firstQueue = new PersistentDeliveryQueue(firstStorage);
        try {
            assertTrue(firstQueue.enqueue(player,
                    new PersistentDeliveryQueue.Grant(firstId, new byte[] {1, 2, 3}))
                    .toCompletableFuture().join());
            assertTrue(firstQueue.enqueue(player,
                    new PersistentDeliveryQueue.Grant(secondId, new byte[] {4, 5}))
                    .toCompletableFuture().join());
            assertFalse(firstQueue.enqueue(player,
                    new PersistentDeliveryQueue.Grant(firstId, new byte[] {1, 2, 3}))
                    .toCompletableFuture().join());
        } finally {
            firstStorage.closeAsync().toCompletableFuture().join();
        }

        SqliteStorageProvider reopened = SqliteStorageProvider.open(database, 64)
                .toCompletableFuture().join();
        PersistentDeliveryQueue queue = new PersistentDeliveryQueue(reopened);
        try {
            var pending = queue.pending(player).toCompletableFuture().join();
            assertEquals(2, pending.size());
            assertArrayEquals(new byte[] {1, 2, 3}, pending.getFirst().payload());
            assertTrue(queue.acknowledge(player, firstId).toCompletableFuture().join());
            assertFalse(queue.acknowledge(player, firstId).toCompletableFuture().join());
            assertEquals(secondId, queue.pending(player).toCompletableFuture().join().getFirst().id());
        } finally {
            reopened.closeAsync().toCompletableFuture().join();
        }
    }

    @Test
    void rejectsGrantIdReuseWithDifferentPayload() {
        SqliteStorageProvider storage = SqliteStorageProvider.open(
                temporaryDirectory.resolve("reuse.db"), 64).toCompletableFuture().join();
        PersistentDeliveryQueue queue = new PersistentDeliveryQueue(storage);
        PlayerId player = new PlayerId(UUID.randomUUID());
        UUID id = UUID.randomUUID();
        try {
            queue.enqueue(player, new PersistentDeliveryQueue.Grant(id, new byte[] {1}))
                    .toCompletableFuture().join();
            assertThrows(java.util.concurrent.CompletionException.class,
                    () -> queue.enqueue(player, new PersistentDeliveryQueue.Grant(id, new byte[] {2}))
                            .toCompletableFuture().join());
        } finally {
            storage.closeAsync().toCompletableFuture().join();
        }
    }
}
