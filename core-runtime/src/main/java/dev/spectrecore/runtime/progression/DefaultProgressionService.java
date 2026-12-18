package dev.spectrecore.runtime.progression;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.PlayerId;
import dev.spectrecore.api.id.TransactionId;
import dev.spectrecore.api.progression.ProgressionResult;
import dev.spectrecore.api.progression.ProgressionService;
import dev.spectrecore.api.progression.ProgressionSnapshot;
import dev.spectrecore.api.progression.ProgressionStatus;
import dev.spectrecore.api.progression.ProgressionTrackDefinition;
import dev.spectrecore.api.storage.StorageCondition;
import dev.spectrecore.api.storage.StorageKey;
import dev.spectrecore.api.storage.StorageMutation;
import dev.spectrecore.api.storage.StorageProvider;
import dev.spectrecore.api.storage.StorageValue;
import dev.spectrecore.runtime.transaction.TransactionExecutionStatus;
import dev.spectrecore.runtime.transaction.TransactionExecutor;
import dev.spectrecore.runtime.transaction.TransactionPlan;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/** Persistent experience tracks with idempotent grants and atomic state revisions. */
public final class DefaultProgressionService implements ProgressionService {
    private static final int SCHEMA_VERSION = 1;
    private static final int MAX_CAS_ATTEMPTS = 8;
    private static final NamespacedId STATE_NAMESPACE =
            NamespacedId.parse("spectre:progression.state");
    private static final NamespacedId TRANSACTION_TYPE =
            NamespacedId.parse("spectre:progression.grant");

    private final StorageProvider storage;
    private final TransactionExecutor transactions;

    public DefaultProgressionService(StorageProvider storage, TransactionExecutor transactions) {
        this.storage = Objects.requireNonNull(storage, "storage");
        this.transactions = Objects.requireNonNull(transactions, "transactions");
    }

    @Override
    public CompletionStage<ProgressionSnapshot> state(
            PlayerId playerId, ProgressionTrackDefinition track) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(track, "track");
        return storage.read(key(playerId, track)).thenApply(value -> value
                .map(stored -> decode(stored, playerId, track))
                .orElseGet(() -> snapshot(playerId, track, 0, 0)));
    }

    @Override
    public CompletionStage<ProgressionResult> grant(
            PlayerId playerId,
            ProgressionTrackDefinition track,
            long experience,
            TransactionId transactionId) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(track, "track");
        Objects.requireNonNull(transactionId, "transactionId");
        if (experience < 1) {
            return CompletableFuture.failedFuture(
                    new IllegalArgumentException("Experience grant must be positive"));
        }
        byte[] fingerprint = fingerprint(playerId, track, experience);
        return transactions.find(transactionId, TRANSACTION_TYPE, fingerprint).thenCompose(existing -> {
            if (existing.isPresent()) {
                ProgressionStatus status = existing.orElseThrow() == TransactionExecutionStatus.DUPLICATE
                        ? ProgressionStatus.DUPLICATE : ProgressionStatus.TRANSACTION_ID_REUSED;
                return state(playerId, track).thenApply(current -> new ProgressionResult(status, current));
            }
            return grantAttempt(playerId, track, experience, transactionId, fingerprint, 0);
        });
    }

    private CompletionStage<ProgressionResult> grantAttempt(
            PlayerId playerId,
            ProgressionTrackDefinition track,
            long amount,
            TransactionId transactionId,
            byte[] fingerprint,
            int attempt) {
        StorageKey key = key(playerId, track);
        return storage.read(key).thenCompose(existing -> {
            ProgressionSnapshot current = existing
                    .map(stored -> decode(stored, playerId, track))
                    .orElseGet(() -> snapshot(playerId, track, 0, 0));
            long remaining = track.maximumExperience() - current.experience();
            long nextExperience = amount >= remaining
                    ? track.maximumExperience() : current.experience() + amount;
            final long nextRevision;
            try {
                nextRevision = Math.incrementExact(current.revision());
            } catch (ArithmeticException failure) {
                return CompletableFuture.failedFuture(failure);
            }
            ProgressionSnapshot updated = snapshot(
                    playerId, track, nextExperience, nextRevision);
            TransactionPlan plan = new TransactionPlan(
                    transactionId,
                    TRANSACTION_TYPE,
                    fingerprint,
                    List.of(new StorageCondition(key, existing)),
                    List.of(new StorageMutation.Upsert(key, encode(updated))));

            return transactions.execute(plan).thenCompose(result -> switch (result.status()) {
                case APPLIED -> CompletableFuture.completedFuture(new ProgressionResult(
                        nextExperience == current.experience()
                                ? ProgressionStatus.MAX_LEVEL : ProgressionStatus.APPLIED,
                        updated));
                case DUPLICATE -> state(playerId, track).thenApply(latest ->
                        new ProgressionResult(ProgressionStatus.DUPLICATE, latest));
                case ID_REUSED -> state(playerId, track).thenApply(latest ->
                        new ProgressionResult(ProgressionStatus.TRANSACTION_ID_REUSED, latest));
                case CONFLICT -> {
                    if (attempt + 1 >= MAX_CAS_ATTEMPTS) {
                        yield state(playerId, track).thenApply(latest ->
                                new ProgressionResult(ProgressionStatus.CONFLICT, latest));
                    }
                    yield grantAttempt(playerId, track, amount, transactionId, fingerprint, attempt + 1);
                }
            });
        });
    }

    private ProgressionSnapshot snapshot(
            PlayerId playerId, ProgressionTrackDefinition track, long experience, long revision) {
        long capped = Math.min(experience, track.maximumExperience());
        return new ProgressionSnapshot(
                playerId, track.id(), capped, track.levelForExperience(capped), revision);
    }

    private StorageKey key(PlayerId playerId, ProgressionTrackDefinition track) {
        return new StorageKey(STATE_NAMESPACE,
                playerId + "/" + track.id().namespace() + "/" + track.id().value());
    }

    private byte[] fingerprint(
            PlayerId playerId, ProgressionTrackDefinition track, long experience) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (DataOutputStream output = new DataOutputStream(bytes)) {
                output.writeLong(playerId.value().getMostSignificantBits());
                output.writeLong(playerId.value().getLeastSignificantBits());
                output.writeUTF(track.id().toString());
                output.writeLong(experience);
            }
            return bytes.toByteArray();
        } catch (IOException failure) {
            throw new IllegalStateException("Could not encode progression grant fingerprint", failure);
        }
    }

    private StorageValue encode(ProgressionSnapshot progression) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (DataOutputStream output = new DataOutputStream(bytes)) {
                output.writeLong(progression.experience());
                output.writeLong(progression.revision());
            }
            return new StorageValue(SCHEMA_VERSION, bytes.toByteArray());
        } catch (IOException failure) {
            throw new IllegalStateException("Could not encode progression state", failure);
        }
    }

    private ProgressionSnapshot decode(
            StorageValue value, PlayerId playerId, ProgressionTrackDefinition track) {
        if (value.schemaVersion() != SCHEMA_VERSION) {
            throw new IllegalStateException("Unsupported progression schema: " + value.schemaVersion());
        }
        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(value.payload()))) {
            long experience = input.readLong();
            long revision = input.readLong();
            if (input.available() != 0 || experience < 0 || revision < 0) {
                throw new IllegalStateException("Corrupt progression state");
            }
            return snapshot(playerId, track, experience, revision);
        } catch (IOException failure) {
            throw new IllegalStateException("Could not decode progression state", failure);
        }
    }
}
