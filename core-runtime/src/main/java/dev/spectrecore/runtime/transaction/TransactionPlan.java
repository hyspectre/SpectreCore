package dev.spectrecore.runtime.transaction;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.TransactionId;
import dev.spectrecore.api.storage.StorageCondition;
import dev.spectrecore.api.storage.StorageMutation;
import java.util.List;
import java.util.Objects;

/** Persistence-level plan for one atomic, idempotent domain transaction. */
public record TransactionPlan(
        TransactionId id,
        NamespacedId type,
        byte[] fingerprint,
        List<StorageCondition> conditions,
        List<StorageMutation> mutations) {
    public TransactionPlan {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(fingerprint, "fingerprint");
        Objects.requireNonNull(conditions, "conditions");
        Objects.requireNonNull(mutations, "mutations");
        if (fingerprint.length == 0 || fingerprint.length > 65_536) {
            throw new IllegalArgumentException("fingerprint must contain 1 to 65536 bytes");
        }
        fingerprint = fingerprint.clone();
        conditions = List.copyOf(conditions);
        mutations = List.copyOf(mutations);
        if (conditions.isEmpty() || mutations.isEmpty()) {
            throw new IllegalArgumentException("Transaction requires conditions and mutations");
        }
    }

    @Override
    public byte[] fingerprint() {
        return fingerprint.clone();
    }
}
