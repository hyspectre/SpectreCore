package dev.spectrecore.runtime.transaction;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.TransactionId;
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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;

/** Shared idempotency ledger and atomic commit coordinator for domain transactions. */
public final class DefaultTransactionExecutor implements TransactionExecutor {
    private static final int SCHEMA_VERSION = 1;
    private static final NamespacedId LEDGER_NAMESPACE =
            NamespacedId.parse("spectre:transaction.ledger");

    private record LedgerFingerprint(NamespacedId type, byte[] digest) {
    }

    private record InFlight(NamespacedId type, byte[] digest,
                            CompletableFuture<TransactionExecutionResult> completion) {
    }

    private final StorageProvider storage;
    private final ConcurrentHashMap<TransactionId, InFlight> inFlight = new ConcurrentHashMap<>();

    public DefaultTransactionExecutor(StorageProvider storage) {
        this.storage = Objects.requireNonNull(storage, "storage");
    }

    @Override
    public CompletionStage<Optional<TransactionExecutionStatus>> find(
            TransactionId transactionId, NamespacedId type, byte[] fingerprint) {
        Objects.requireNonNull(transactionId, "transactionId");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(fingerprint, "fingerprint");
        byte[] requestedDigest = digest(fingerprint);
        return storage.read(ledgerKey(transactionId)).thenApply(existing -> existing.map(value ->
                classify(decode(value), type, requestedDigest).status()));
    }

    @Override
    public CompletionStage<TransactionExecutionResult> execute(TransactionPlan plan) {
        Objects.requireNonNull(plan, "plan");
        byte[] requestedDigest = digest(plan.fingerprint());
        CompletableFuture<TransactionExecutionResult> completion = new CompletableFuture<>();
        InFlight candidate = new InFlight(plan.type(), requestedDigest, completion);
        InFlight active = inFlight.putIfAbsent(plan.id(), candidate);
        if (active != null) {
            if (!active.type().equals(plan.type())
                    || !MessageDigest.isEqual(active.digest(), requestedDigest)) {
                return CompletableFuture.completedFuture(
                        new TransactionExecutionResult(TransactionExecutionStatus.ID_REUSED));
            }
            return active.completion().thenApply(result ->
                    result.status() == TransactionExecutionStatus.APPLIED
                            ? new TransactionExecutionResult(TransactionExecutionStatus.DUPLICATE)
                            : result);
        }

        CompletionStage<TransactionExecutionResult> persisted;
        try {
            persisted = executePersisted(plan, requestedDigest);
        } catch (Throwable failure) {
            inFlight.remove(plan.id(), candidate);
            completion.completeExceptionally(failure);
            return completion;
        }
        persisted.whenComplete((result, failure) -> {
            inFlight.remove(plan.id(), candidate);
            if (failure != null) {
                completion.completeExceptionally(failure);
            } else {
                completion.complete(result);
            }
        });
        return completion;
    }

    private CompletionStage<TransactionExecutionResult> executePersisted(
            TransactionPlan plan, byte[] requestedDigest) {
        StorageKey ledgerKey = ledgerKey(plan.id());
        for (StorageCondition condition : plan.conditions()) {
            if (condition.key().namespace().equals(LEDGER_NAMESPACE)) {
                return CompletableFuture.failedFuture(
                        new IllegalArgumentException("Transaction plan cannot inspect the transaction ledger"));
            }
        }
        for (StorageMutation mutation : plan.mutations()) {
            if (mutation.key().namespace().equals(LEDGER_NAMESPACE)) {
                return CompletableFuture.failedFuture(
                        new IllegalArgumentException("Transaction plan cannot mutate the transaction ledger"));
            }
        }

        return storage.read(ledgerKey).thenCompose(existing -> {
            if (existing.isPresent()) {
                return CompletableFuture.completedFuture(
                        classify(decode(existing.orElseThrow()), plan.type(), requestedDigest));
            }

            List<StorageCondition> conditions = new ArrayList<>(plan.conditions());
            conditions.add(new StorageCondition(ledgerKey, Optional.empty()));
            List<StorageMutation> mutations = new ArrayList<>(plan.mutations());
            mutations.add(new StorageMutation.Upsert(
                    ledgerKey, encode(plan.type(), requestedDigest)));

            return storage.compareAndSetBatch(conditions, mutations).thenCompose(committed -> {
                if (committed) {
                    return CompletableFuture.completedFuture(
                            new TransactionExecutionResult(TransactionExecutionStatus.APPLIED));
                }
                return storage.read(ledgerKey).thenApply(afterConflict -> afterConflict
                        .map(value -> classify(decode(value), plan.type(), requestedDigest))
                        .orElseGet(() -> new TransactionExecutionResult(
                                TransactionExecutionStatus.CONFLICT)));
            });
        });
    }

    private StorageKey ledgerKey(TransactionId transactionId) {
        return new StorageKey(LEDGER_NAMESPACE, transactionId.toString());
    }

    private TransactionExecutionResult classify(
            LedgerFingerprint existing, NamespacedId requestedType, byte[] requestedDigest) {
        boolean same = existing.type().equals(requestedType)
                && MessageDigest.isEqual(existing.digest(), requestedDigest);
        return new TransactionExecutionResult(
                same ? TransactionExecutionStatus.DUPLICATE : TransactionExecutionStatus.ID_REUSED);
    }

    private byte[] digest(byte[] fingerprint) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(fingerprint);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is unavailable", impossible);
        }
    }

    private StorageValue encode(NamespacedId type, byte[] digest) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (DataOutputStream output = new DataOutputStream(bytes)) {
                output.writeUTF(type.toString());
                output.writeInt(digest.length);
                output.write(digest);
            }
            return new StorageValue(SCHEMA_VERSION, bytes.toByteArray());
        } catch (IOException failure) {
            throw new IllegalStateException("Could not encode transaction ledger record", failure);
        }
    }

    private LedgerFingerprint decode(StorageValue value) {
        if (value.schemaVersion() != SCHEMA_VERSION) {
            throw new IllegalStateException("Unsupported transaction ledger schema: "
                    + value.schemaVersion());
        }
        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(value.payload()))) {
            NamespacedId type = NamespacedId.parse(input.readUTF());
            int length = input.readInt();
            if (length != 32) {
                throw new IllegalStateException("Invalid transaction fingerprint digest length");
            }
            byte[] digest = input.readNBytes(length);
            if (digest.length != length || input.available() != 0) {
                throw new IllegalStateException("Corrupt transaction ledger record");
            }
            return new LedgerFingerprint(type, digest);
        } catch (IOException | IllegalArgumentException failure) {
            throw new IllegalStateException("Could not decode transaction ledger record", failure);
        }
    }
}
