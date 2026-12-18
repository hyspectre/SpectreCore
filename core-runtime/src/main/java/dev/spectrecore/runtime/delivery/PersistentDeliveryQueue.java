package dev.spectrecore.runtime.delivery;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.PlayerId;
import dev.spectrecore.api.storage.StorageCondition;
import dev.spectrecore.api.storage.StorageKey;
import dev.spectrecore.api.storage.StorageMutation;
import dev.spectrecore.api.storage.StorageProvider;
import dev.spectrecore.api.storage.StorageValue;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletionStage;

/**
 * Durable per-player delivery outbox.
 *
 * <p>Grant payloads are opaque, versioned by their producer, and must be decoded by
 * the platform adapter. Enqueue is idempotent by grant UUID; acknowledgement removes
 * only the matching grant after the platform confirms delivery.</p>
 */
public final class PersistentDeliveryQueue {
    private static final NamespacedId NAMESPACE = NamespacedId.parse("spectre:delivery.pending");
    private static final int SCHEMA_VERSION = 1;
    private static final int MAX_GRANTS = 256;
    private static final int MAX_GRANT_BYTES = 65_536;
    private static final int MAX_QUEUE_BYTES = 4 * 1024 * 1024;
    private static final int MAX_CAS_ATTEMPTS = 8;

    public record Grant(UUID id, byte[] payload) {
        public Grant {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(payload, "payload");
            if (payload.length == 0 || payload.length > MAX_GRANT_BYTES) {
                throw new IllegalArgumentException("Grant payload must contain 1 to 65536 bytes");
            }
            payload = payload.clone();
        }

        @Override
        public byte[] payload() {
            return payload.clone();
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Grant grant && id.equals(grant.id)
                    && MessageDigest.isEqual(payload, grant.payload);
        }

        @Override
        public int hashCode() {
            return 31 * id.hashCode() + java.util.Arrays.hashCode(payload);
        }
    }

    private final StorageProvider storage;

    public PersistentDeliveryQueue(StorageProvider storage) {
        this.storage = Objects.requireNonNull(storage, "storage");
    }

    /** Adds a grant exactly once. Reusing its UUID with different contents is rejected. */
    public CompletionStage<Boolean> enqueue(PlayerId player, Grant grant) {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(grant, "grant");
        return mutate(player, grants -> {
            for (Grant existing : grants) {
                if (existing.id().equals(grant.id())) {
                    if (!existing.equals(grant)) {
                        throw new IllegalStateException("Delivery grant ID was reused with different payload");
                    }
                    return new MutationResult(grants, false);
                }
            }
            if (grants.size() >= MAX_GRANTS) {
                throw new IllegalStateException("Player delivery queue is full");
            }
            List<Grant> updated = new ArrayList<>(grants);
            updated.add(grant);
            return new MutationResult(List.copyOf(updated), true);
        });
    }

    /** Returns a stable snapshot in enqueue order. */
    public CompletionStage<List<Grant>> pending(PlayerId player) {
        Objects.requireNonNull(player, "player");
        return storage.read(key(player)).thenApply(value ->
                value.map(this::decode).orElseGet(List::of));
    }

    /** Acknowledges one grant after successful platform delivery; missing IDs are harmless. */
    public CompletionStage<Boolean> acknowledge(PlayerId player, UUID grantId) {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(grantId, "grantId");
        return mutate(player, grants -> {
            List<Grant> updated = grants.stream()
                    .filter(grant -> !grant.id().equals(grantId))
                    .toList();
            return new MutationResult(updated, updated.size() != grants.size());
        });
    }

    private record MutationResult(List<Grant> grants, boolean changed) { }

    private CompletionStage<Boolean> mutate(PlayerId player,
            java.util.function.Function<List<Grant>, MutationResult> operation) {
        return mutate(player, operation, 0);
    }

    private CompletionStage<Boolean> mutate(PlayerId player,
            java.util.function.Function<List<Grant>, MutationResult> operation, int attempt) {
        if (attempt >= MAX_CAS_ATTEMPTS) {
            return java.util.concurrent.CompletableFuture.failedFuture(
                    new IllegalStateException("Delivery queue remained contended"));
        }
        StorageKey key = key(player);
        return storage.read(key).thenCompose(existing -> {
            List<Grant> current = existing.map(this::decode).orElseGet(List::of);
            MutationResult result = operation.apply(current);
            if (!result.changed()) {
                return java.util.concurrent.CompletableFuture.completedFuture(false);
            }
            Optional<StorageValue> replacement = result.grants().isEmpty()
                    ? Optional.empty() : Optional.of(encode(result.grants()));
            return storage.compareAndSet(key, existing, replacement).thenCompose(committed ->
                    committed
                            ? java.util.concurrent.CompletableFuture.completedFuture(true)
                            : mutate(player, operation, attempt + 1));
        });
    }

    private StorageKey key(PlayerId player) {
        return new StorageKey(NAMESPACE, player.toString());
    }

    private StorageValue encode(List<Grant> grants) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (DataOutputStream output = new DataOutputStream(bytes)) {
                output.writeInt(grants.size());
                for (Grant grant : grants) {
                    output.writeLong(grant.id().getMostSignificantBits());
                    output.writeLong(grant.id().getLeastSignificantBits());
                    byte[] payload = grant.payload();
                    output.writeInt(payload.length);
                    output.write(payload);
                }
            }
            if (bytes.size() > MAX_QUEUE_BYTES) {
                throw new IllegalStateException("Player delivery queue exceeds the storage limit");
            }
            return new StorageValue(SCHEMA_VERSION, bytes.toByteArray());
        } catch (IOException failure) {
            throw new IllegalStateException("Could not encode pending delivery queue", failure);
        }
    }

    private List<Grant> decode(StorageValue value) {
        if (value.schemaVersion() != SCHEMA_VERSION || value.payload().length > MAX_QUEUE_BYTES) {
            throw new IllegalStateException("Unsupported or oversized pending delivery queue");
        }
        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(value.payload()))) {
            int count = input.readInt();
            if (count < 1 || count > MAX_GRANTS) {
                throw new IllegalStateException("Invalid pending delivery count");
            }
            List<Grant> grants = new ArrayList<>(count);
            java.util.Set<UUID> ids = new java.util.HashSet<>();
            for (int index = 0; index < count; index++) {
                UUID id = new UUID(input.readLong(), input.readLong());
                int length = input.readInt();
                if (length < 1 || length > MAX_GRANT_BYTES) {
                    throw new IllegalStateException("Invalid pending grant payload length");
                }
                byte[] payload = input.readNBytes(length);
                if (payload.length != length || !ids.add(id)) {
                    throw new IllegalStateException("Truncated or duplicate pending grant");
                }
                grants.add(new Grant(id, payload));
            }
            if (input.available() != 0) {
                throw new IllegalStateException("Trailing bytes in pending delivery queue");
            }
            return List.copyOf(grants);
        } catch (IOException | IllegalArgumentException failure) {
            throw new IllegalStateException("Could not decode pending delivery queue", failure);
        }
    }
}
