package dev.spectrecore.storage.sqlite;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.storage.StorageKey;
import dev.spectrecore.api.storage.StorageMutation;
import dev.spectrecore.api.storage.StorageValue;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SqliteStorageProviderTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void writesReadsAndDeletesVersionedPayloads() {
        SqliteStorageProvider provider = SqliteStorageProvider.open(
                temporaryDirectory.resolve("data/spectre.db"), 64).toCompletableFuture().join();
        StorageKey key = new StorageKey(NamespacedId.parse("spectre:player"), "profile/test");

        try {
            byte[] payload = new byte[] {1, 2, 3, 4};
            provider.writeBatch(List.of(new StorageMutation.Upsert(key, new StorageValue(1, payload))))
                    .toCompletableFuture().join();
            payload[0] = 99;

            StorageValue stored = provider.read(key).toCompletableFuture().join().orElseThrow();
            assertEquals(1, stored.schemaVersion());
            assertArrayEquals(new byte[] {1, 2, 3, 4}, stored.payload());

            provider.writeBatch(List.of(new StorageMutation.Delete(key))).toCompletableFuture().join();
            assertTrue(provider.read(key).toCompletableFuture().join().isEmpty());
        } finally {
            provider.closeAsync().toCompletableFuture().join();
        }
    }

    @Test
    void commitsBatchAndPreservesPayloadIsolation() {
        SqliteStorageProvider provider = SqliteStorageProvider.open(
                temporaryDirectory.resolve("batch.db"), 64).toCompletableFuture().join();
        StorageKey first = new StorageKey(NamespacedId.parse("spectre:test"), "first");
        StorageKey second = new StorageKey(NamespacedId.parse("spectre:test"), "second");
        try {
            provider.writeBatch(List.of(
                    new StorageMutation.Upsert(first, new StorageValue(1, new byte[] {7})),
                    new StorageMutation.Upsert(second, new StorageValue(2, new byte[] {8}))))
                    .toCompletableFuture().join();

            assertEquals(7, provider.read(first).toCompletableFuture().join().orElseThrow().payload()[0]);
            assertEquals(8, provider.read(second).toCompletableFuture().join().orElseThrow().payload()[0]);
        } finally {
            provider.closeAsync().toCompletableFuture().join();
        }
    }
}
