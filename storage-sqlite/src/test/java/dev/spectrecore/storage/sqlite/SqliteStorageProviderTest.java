package dev.spectrecore.storage.sqlite;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.storage.StorageCondition;
import dev.spectrecore.api.storage.StorageKey;
import dev.spectrecore.api.storage.StorageMutation;
import dev.spectrecore.api.storage.StorageValue;
import java.nio.file.Path;
import java.nio.file.Files;
import java.util.concurrent.CompletionException;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SqliteStorageProviderTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void createsConsistentOnlineBackupThatCanBeReopened() {
        Path sourceFile = temporaryDirectory.resolve("live.db");
        Path backupFile = temporaryDirectory.resolve("backups/snapshot.db");
        SqliteStorageProvider source = SqliteStorageProvider.open(sourceFile, 64)
                .toCompletableFuture().join();
        StorageKey key = new StorageKey(NamespacedId.parse("spectre:test"), "backup-record");
        StorageValue expected = new StorageValue(1, new byte[] {4, 8, 15, 16, 23, 42});
        try {
            source.writeBatch(List.of(new StorageMutation.Upsert(key, expected)))
                    .toCompletableFuture().join();
            assertEquals(backupFile.toAbsolutePath().normalize(),
                    source.backup(backupFile).toCompletableFuture().join());
            assertTrue(Files.isRegularFile(backupFile));
        } finally {
            source.closeAsync().toCompletableFuture().join();
        }

        SqliteStorageProvider restored = SqliteStorageProvider.open(backupFile, 64)
                .toCompletableFuture().join();
        try {
            StorageValue actual = restored.read(key).toCompletableFuture().join().orElseThrow();
            assertEquals(expected, actual);
        } finally {
            restored.closeAsync().toCompletableFuture().join();
        }
    }

    @Test
    void backupNeverOverwritesAnExistingDestination() throws Exception {
        Path destination = temporaryDirectory.resolve("existing.db");
        Files.writeString(destination, "keep this file");
        SqliteStorageProvider provider = SqliteStorageProvider.open(
                temporaryDirectory.resolve("source.db"), 64).toCompletableFuture().join();
        try {
            org.junit.jupiter.api.Assertions.assertThrows(
                    CompletionException.class,
                    () -> provider.backup(destination).toCompletableFuture().join());
            assertEquals("keep this file", Files.readString(destination));
        } finally {
            provider.closeAsync().toCompletableFuture().join();
        }
    }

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

    @Test
    void compareAndSetBatchIsAtomicAcrossMultipleRecords() {
        SqliteStorageProvider provider = SqliteStorageProvider.open(
                temporaryDirectory.resolve("cas.db"), 64).toCompletableFuture().join();
        StorageKey first = new StorageKey(NamespacedId.parse("spectre:test"), "first");
        StorageKey second = new StorageKey(NamespacedId.parse("spectre:test"), "second");
        StorageValue firstOld = new StorageValue(1, new byte[] {1});
        StorageValue secondOld = new StorageValue(1, new byte[] {2});
        StorageValue firstNew = new StorageValue(1, new byte[] {3});
        StorageValue secondNew = new StorageValue(1, new byte[] {4});
        try {
            provider.writeBatch(List.of(
                    new StorageMutation.Upsert(first, firstOld),
                    new StorageMutation.Upsert(second, secondOld))).toCompletableFuture().join();

            boolean rejected = provider.compareAndSetBatch(
                    List.of(
                            new StorageCondition(first, Optional.of(firstOld)),
                            new StorageCondition(second, Optional.of(new StorageValue(1, new byte[] {9})))),
                    List.of(
                            new StorageMutation.Upsert(first, firstNew),
                            new StorageMutation.Upsert(second, secondNew)))
                    .toCompletableFuture().join();
            assertFalse(rejected);
            assertArrayEquals(firstOld.payload(),
                    provider.read(first).toCompletableFuture().join().orElseThrow().payload());

            boolean committed = provider.compareAndSetBatch(
                    List.of(
                            new StorageCondition(first, Optional.of(firstOld)),
                            new StorageCondition(second, Optional.of(secondOld))),
                    List.of(
                            new StorageMutation.Upsert(first, firstNew),
                            new StorageMutation.Upsert(second, secondNew)))
                    .toCompletableFuture().join();
            assertTrue(committed);
            assertArrayEquals(firstNew.payload(),
                    provider.read(first).toCompletableFuture().join().orElseThrow().payload());
            assertArrayEquals(secondNew.payload(),
                    provider.read(second).toCompletableFuture().join().orElseThrow().payload());
        } finally {
            provider.closeAsync().toCompletableFuture().join();
        }
    }
}
