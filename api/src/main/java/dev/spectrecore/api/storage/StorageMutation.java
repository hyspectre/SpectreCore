package dev.spectrecore.api.storage;

import java.util.Objects;

/** One mutation inside an atomic storage batch. */
public sealed interface StorageMutation permits StorageMutation.Upsert, StorageMutation.Delete {
    StorageKey key();

    record Upsert(StorageKey key, StorageValue value) implements StorageMutation {
        public Upsert {
            Objects.requireNonNull(key, "key");
            Objects.requireNonNull(value, "value");
        }
    }

    record Delete(StorageKey key) implements StorageMutation {
        public Delete {
            Objects.requireNonNull(key, "key");
        }
    }
}
