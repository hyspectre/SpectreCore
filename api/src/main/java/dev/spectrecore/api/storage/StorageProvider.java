package dev.spectrecore.api.storage;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletionStage;

/** Asynchronous persistence contract. Implementations must make each batch and CAS atomic. */
public interface StorageProvider {
    CompletionStage<Optional<StorageValue>> read(StorageKey key);

    CompletionStage<Void> writeBatch(List<? extends StorageMutation> mutations);

    CompletionStage<Boolean> compareAndSet(
            StorageKey key, Optional<StorageValue> expected, Optional<StorageValue> replacement);

    CompletionStage<Void> closeAsync();
}
