package dev.spectrecore.api.storage;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletionStage;

/** Asynchronous persistence contract. Implementations must make batches and CAS atomic. */
public interface StorageProvider {
    CompletionStage<Optional<StorageValue>> read(StorageKey key);

    CompletionStage<Void> writeBatch(List<? extends StorageMutation> mutations);

    CompletionStage<Boolean> compareAndSetBatch(
            List<StorageCondition> conditions, List<? extends StorageMutation> mutations);

    default CompletionStage<Boolean> compareAndSet(
            StorageKey key, Optional<StorageValue> expected, Optional<StorageValue> replacement) {
        StorageMutation mutation = replacement
                .<StorageMutation>map(value -> new StorageMutation.Upsert(key, value))
                .orElseGet(() -> new StorageMutation.Delete(key));
        return compareAndSetBatch(
                List.of(new StorageCondition(key, expected)), List.of(mutation));
    }

    CompletionStage<Void> closeAsync();
}
