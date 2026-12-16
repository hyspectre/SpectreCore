package dev.spectrecore.runtime.transaction;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.TransactionId;
import dev.spectrecore.api.storage.StorageCondition;
import dev.spectrecore.api.storage.StorageKey;
import dev.spectrecore.api.storage.StorageMutation;
import java.util.HashSet;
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
        var conditionKeys = new HashSet<StorageKey>();
        for (StorageCondition condition : conditions) {
            if (!conditionKeys.add(condition.key())) {
                throw new IllegalArgumentException("Transaction contains duplicate condition: "
                        + condition.key());
            }
        }
        var mutationKeys = new HashSet<StorageKey>();
        for (StorageMutation mutation : mutations) {
            if (!mutationKeys.add(mutation.key())) {
                throw new IllegalArgumentException("Transaction contains duplicate mutation: "
                        + mutation.key());
            }
        }
    }

    @Override
    public byte[] fingerprint() {
        return fingerprint.clone();
    }
}
