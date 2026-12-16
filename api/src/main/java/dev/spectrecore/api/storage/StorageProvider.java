package dev.spectrecore.api.storage;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletionStage;

/** Asynchronous persistence contract. Implementations must make each batch atomic. */
public interface StorageProvider {
    CompletionStage<Optional<StorageValue>> read(StorageKey key);

    CompletionStage<Void> writeBatch(List<? extends StorageMutation> mutations);

    CompletionStage<Void> closeAsync();
}
