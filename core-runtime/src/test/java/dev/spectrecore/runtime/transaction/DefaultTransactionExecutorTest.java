package dev.spectrecore.runtime.transaction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.TransactionId;
import dev.spectrecore.api.storage.StorageCondition;
import dev.spectrecore.api.storage.StorageKey;
import dev.spectrecore.api.storage.StorageMutation;
import dev.spectrecore.api.storage.StorageValue;
import dev.spectrecore.storage.sqlite.SqliteStorageProvider;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DefaultTransactionExecutorTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void appliesOnceAndClassifiesDuplicateAndReusedIds() {
        SqliteStorageProvider storage = SqliteStorageProvider.open(
                temporaryDirectory.resolve("transactions.db"), 64).toCompletableFuture().join();
        DefaultTransactionExecutor executor = new DefaultTransactionExecutor(storage);
        StorageKey account = new StorageKey(NamespacedId.parse("demo:account"), "one");
        TransactionId transactionId = TransactionId.create();
        TransactionPlan plan = new TransactionPlan(
                transactionId,
                NamespacedId.parse("demo:deposit"),
                new byte[] {1, 2, 3},
                List.of(new StorageCondition(account, Optional.empty())),
                List.of(new StorageMutation.Upsert(account, new StorageValue(1, new byte[] {9}))));

        try {
            assertEquals(TransactionExecutionStatus.APPLIED,
                    executor.execute(plan).toCompletableFuture().join().status());
            assertEquals(TransactionExecutionStatus.DUPLICATE,
                    executor.execute(plan).toCompletableFuture().join().status());

            TransactionPlan reused = new TransactionPlan(
                    transactionId,
                    NamespacedId.parse("demo:deposit"),
                    new byte[] {3, 2, 1},
                    List.of(new StorageCondition(account,
                            Optional.of(new StorageValue(1, new byte[] {9})))),
                    List.of(new StorageMutation.Upsert(account, new StorageValue(1, new byte[] {8}))));
            assertEquals(TransactionExecutionStatus.ID_REUSED,
                    executor.execute(reused).toCompletableFuture().join().status());
        } finally {
            storage.closeAsync().toCompletableFuture().join();
        }
    }

    @Test
    void rejectsDuplicateConditionAndMutationKeysBeforeExecution() {
        StorageKey account = new StorageKey(NamespacedId.parse("demo:account"), "one");
        StorageCondition condition = new StorageCondition(account, Optional.empty());
        StorageMutation mutation = new StorageMutation.Upsert(
                account, new StorageValue(1, new byte[] {1}));

        assertThrows(IllegalArgumentException.class, () -> new TransactionPlan(
                TransactionId.create(), NamespacedId.parse("demo:update"), new byte[] {1},
                List.of(condition, condition), List.of(mutation)));
        assertThrows(IllegalArgumentException.class, () -> new TransactionPlan(
                TransactionId.create(), NamespacedId.parse("demo:update"), new byte[] {1},
                List.of(condition), List.of(mutation, mutation)));
    }

    @Test
    void fingerprintIsDefensivelyCopiedOnInputAndOutput() {
        byte[] fingerprint = {1, 2, 3};
        StorageKey account = new StorageKey(NamespacedId.parse("demo:account"), "one");
        TransactionPlan plan = new TransactionPlan(
                TransactionId.create(), NamespacedId.parse("demo:update"), fingerprint,
                List.of(new StorageCondition(account, Optional.empty())),
                List.of(new StorageMutation.Upsert(account, new StorageValue(1, new byte[] {1}))));

        fingerprint[0] = 9;
        byte[] returned = plan.fingerprint();
        returned[1] = 9;

        org.junit.jupiter.api.Assertions.assertEquals(1, plan.fingerprint()[0]);
        org.junit.jupiter.api.Assertions.assertEquals(2, plan.fingerprint()[1]);
    }

    @Test
    void concurrentRetriesWithSameIdCommitExactlyOnce() {
        SqliteStorageProvider storage = SqliteStorageProvider.open(
                temporaryDirectory.resolve("concurrent-transactions.db"), 64).toCompletableFuture().join();
        DefaultTransactionExecutor executor = new DefaultTransactionExecutor(storage);
        StorageKey account = new StorageKey(NamespacedId.parse("demo:account"), "concurrent");
        TransactionPlan plan = new TransactionPlan(
                TransactionId.create(),
                NamespacedId.parse("demo:deposit"),
                new byte[] {4, 5, 6},
                List.of(new StorageCondition(account, Optional.empty())),
                List.of(new StorageMutation.Upsert(account, new StorageValue(1, new byte[] {7}))));

        try {
            var first = executor.execute(plan).toCompletableFuture();
            var second = executor.execute(plan).toCompletableFuture();
            var results = java.util.concurrent.CompletableFuture.allOf(first, second).thenApply(ignored ->
                    List.of(first.join().status(), second.join().status())).join();

            assertEquals(1, results.stream()
                    .filter(status -> status == TransactionExecutionStatus.APPLIED).count());
            assertEquals(1, results.stream()
                    .filter(status -> status == TransactionExecutionStatus.DUPLICATE).count());
            StorageValue committed = storage.read(account).toCompletableFuture().join().orElseThrow();
            assertEquals(1, committed.schemaVersion());
            org.junit.jupiter.api.Assertions.assertArrayEquals(new byte[] {7}, committed.payload());
        } finally {
            storage.closeAsync().toCompletableFuture().join();
        }
    }
}
