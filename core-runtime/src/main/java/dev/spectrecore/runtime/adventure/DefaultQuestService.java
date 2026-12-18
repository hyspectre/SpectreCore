package dev.spectrecore.runtime.adventure;

import dev.spectrecore.api.adventure.QuestDefinition;
import dev.spectrecore.api.adventure.QuestObjectiveDefinition;
import dev.spectrecore.api.adventure.QuestProgressResult;
import dev.spectrecore.api.adventure.QuestProgressStatus;
import dev.spectrecore.api.adventure.QuestService;
import dev.spectrecore.api.adventure.QuestSnapshot;
import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.PlayerId;
import dev.spectrecore.api.id.TransactionId;
import dev.spectrecore.api.storage.StorageCondition;
import dev.spectrecore.api.storage.StorageKey;
import dev.spectrecore.api.storage.StorageMutation;
import dev.spectrecore.api.storage.StorageProvider;
import dev.spectrecore.api.storage.StorageValue;
import dev.spectrecore.runtime.transaction.DefaultTransactionExecutor;
import dev.spectrecore.runtime.transaction.TransactionExecutionStatus;
import dev.spectrecore.runtime.transaction.TransactionExecutor;
import dev.spectrecore.runtime.transaction.TransactionPlan;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/** Persistent, idempotent quest objective progress. */
public final class DefaultQuestService implements QuestService {
    private static final int SCHEMA_VERSION = 1;
    private static final int MAX_CAS_ATTEMPTS = 8;
    private static final NamespacedId STATE_NAMESPACE =
            NamespacedId.parse("spectre:adventure.quest");
    private static final NamespacedId TRANSACTION_TYPE =
            NamespacedId.parse("spectre:adventure.quest_progress");

    private final StorageProvider storage;
    private final TransactionExecutor transactions;

    public DefaultQuestService(StorageProvider storage, TransactionExecutor transactions) {
        this.storage = Objects.requireNonNull(storage, "storage");
        this.transactions = Objects.requireNonNull(transactions, "transactions");
    }

    public DefaultQuestService(StorageProvider storage) {
        this(storage, new DefaultTransactionExecutor(storage));
    }

    @Override
    public CompletionStage<QuestSnapshot> state(PlayerId playerId, QuestDefinition quest) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(quest, "quest");
        return storage.read(key(playerId, quest)).thenApply(value -> value
                .map(stored -> decode(stored, playerId, quest))
                .orElseGet(() -> empty(playerId, quest)));
    }

    @Override
    public CompletionStage<QuestProgressResult> recordProgress(
            PlayerId playerId,
            QuestDefinition quest,
            NamespacedId eventType,
            NamespacedId targetId,
            long amount,
            TransactionId transactionId) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(quest, "quest");
        Objects.requireNonNull(eventType, "eventType");
        Objects.requireNonNull(targetId, "targetId");
        Objects.requireNonNull(transactionId, "transactionId");
        if (amount < 1 || amount > 1_000_000_000_000L) {
            return CompletableFuture.failedFuture(
                    new IllegalArgumentException("Quest progress amount must be positive and bounded"));
        }
        byte[] fingerprint = fingerprint(playerId, quest, eventType, targetId, amount);
        return transactions.find(transactionId, TRANSACTION_TYPE, fingerprint).thenCompose(existing -> {
            if (existing.isPresent()) {
                QuestProgressStatus status = existing.orElseThrow() == TransactionExecutionStatus.DUPLICATE
                        ? QuestProgressStatus.DUPLICATE : QuestProgressStatus.TRANSACTION_ID_REUSED;
                return state(playerId, quest).thenApply(snapshot -> new QuestProgressResult(status, snapshot));
            }
            return recordAttempt(playerId, quest, eventType, targetId, amount, transactionId, fingerprint, 0);
        });
    }

    private CompletionStage<QuestProgressResult> recordAttempt(
            PlayerId playerId,
            QuestDefinition quest,
            NamespacedId eventType,
            NamespacedId targetId,
            long amount,
            TransactionId transactionId,
            byte[] fingerprint,
            int attempt) {
        StorageKey key = key(playerId, quest);
        return storage.read(key).thenCompose(existing -> {
            QuestSnapshot current = existing
                    .map(stored -> decode(stored, playerId, quest))
                    .orElseGet(() -> empty(playerId, quest));
            if (current.completed()) {
                return CompletableFuture.completedFuture(
                        new QuestProgressResult(QuestProgressStatus.ALREADY_COMPLETED, current));
            }

            Map<NamespacedId, Long> progress = new HashMap<>(current.progress());
            boolean changed = false;
            for (QuestObjectiveDefinition objective : quest.objectives()) {
                if (!objective.eventType().equals(eventType) || !objective.targetId().equals(targetId)) {
                    continue;
                }
                long previous = Math.min(
                        objective.requiredAmount(), progress.getOrDefault(objective.id(), 0L));
                long next = previous + Math.min(amount, objective.requiredAmount() - previous);
                if (next > previous) {
                    progress.put(objective.id(), next);
                    changed = true;
                }
            }
            if (!changed) {
                return CompletableFuture.completedFuture(
                        new QuestProgressResult(QuestProgressStatus.NOT_APPLICABLE, current));
            }

            final long revision;
            try {
                revision = Math.incrementExact(current.revision());
            } catch (ArithmeticException failure) {
                return CompletableFuture.failedFuture(failure);
            }
            boolean completed = quest.objectives().stream()
                    .allMatch(objective -> progress.getOrDefault(objective.id(), 0L)
                            >= objective.requiredAmount());
            QuestSnapshot updated = new QuestSnapshot(
                    playerId, quest.id(), progress, completed, revision);
            TransactionPlan plan = new TransactionPlan(
                    transactionId,
                    TRANSACTION_TYPE,
                    fingerprint,
                    List.of(new StorageCondition(key, existing)),
                    List.of(new StorageMutation.Upsert(key, encode(updated))));

            return transactions.execute(plan).thenCompose(result -> switch (result.status()) {
                case APPLIED -> CompletableFuture.completedFuture(new QuestProgressResult(
                        completed ? QuestProgressStatus.COMPLETED : QuestProgressStatus.APPLIED, updated));
                case DUPLICATE -> state(playerId, quest).thenApply(latest ->
                        new QuestProgressResult(QuestProgressStatus.DUPLICATE, latest));
                case ID_REUSED -> state(playerId, quest).thenApply(latest ->
                        new QuestProgressResult(QuestProgressStatus.TRANSACTION_ID_REUSED, latest));
                case CONFLICT -> {
                    if (attempt + 1 >= MAX_CAS_ATTEMPTS) {
                        yield state(playerId, quest).thenApply(latest ->
                                new QuestProgressResult(QuestProgressStatus.CONFLICT, latest));
                    }
                    yield recordAttempt(
                            playerId, quest, eventType, targetId, amount, transactionId, fingerprint, attempt + 1);
                }
            });
        });
    }

    private QuestSnapshot empty(PlayerId playerId, QuestDefinition quest) {
        Map<NamespacedId, Long> progress = new HashMap<>();
        quest.objectives().forEach(objective -> progress.put(objective.id(), 0L));
        return new QuestSnapshot(playerId, quest.id(), progress, false, 0);
    }

    private StorageKey key(PlayerId playerId, QuestDefinition quest) {
        return new StorageKey(STATE_NAMESPACE,
                playerId + "/" + quest.id().namespace() + "/" + quest.id().value());
    }

    private byte[] fingerprint(
            PlayerId playerId, QuestDefinition quest, NamespacedId eventType,
            NamespacedId targetId, long amount) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (DataOutputStream output = new DataOutputStream(bytes)) {
                output.writeLong(playerId.value().getMostSignificantBits());
                output.writeLong(playerId.value().getLeastSignificantBits());
                output.writeUTF(quest.id().toString());
                output.writeUTF(eventType.toString());
                output.writeUTF(targetId.toString());
                output.writeLong(amount);
            }
            return bytes.toByteArray();
        } catch (IOException failure) {
            throw new IllegalStateException("Could not encode quest progress fingerprint", failure);
        }
    }

    private StorageValue encode(QuestSnapshot snapshot) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (DataOutputStream output = new DataOutputStream(bytes)) {
                output.writeLong(snapshot.revision());
                output.writeInt(snapshot.progress().size());
                for (Map.Entry<NamespacedId, Long> entry : snapshot.progress().entrySet()) {
                    output.writeUTF(entry.getKey().toString());
                    output.writeLong(entry.getValue());
                }
            }
            return new StorageValue(SCHEMA_VERSION, bytes.toByteArray());
        } catch (IOException failure) {
            throw new IllegalStateException("Could not encode quest progress", failure);
        }
    }

    private QuestSnapshot decode(StorageValue value, PlayerId playerId, QuestDefinition quest) {
        if (value.schemaVersion() != SCHEMA_VERSION) {
            throw new IllegalStateException("Unsupported quest state schema: " + value.schemaVersion());
        }
        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(value.payload()))) {
            long revision = input.readLong();
            int count = input.readInt();
            if (revision < 0 || count < 0 || count > 64) {
                throw new IllegalStateException("Corrupt quest state bounds");
            }
            Map<NamespacedId, Long> storedProgress = new HashMap<>();
            for (int index = 0; index < count; index++) {
                NamespacedId objectiveId = NamespacedId.parse(input.readUTF());
                long amount = input.readLong();
                if (amount < 0 || amount > 1_000_000_000_000L
                        || storedProgress.putIfAbsent(objectiveId, amount) != null) {
                    throw new IllegalStateException("Corrupt quest objective progress");
                }
            }
            if (input.available() != 0) {
                throw new IllegalStateException("Quest state contains trailing bytes");
            }
            Map<NamespacedId, Long> progress = new HashMap<>();
            for (QuestObjectiveDefinition objective : quest.objectives()) {
                progress.put(objective.id(), Math.min(
                        objective.requiredAmount(), storedProgress.getOrDefault(objective.id(), 0L)));
            }
            boolean completed = quest.objectives().stream()
                    .allMatch(objective -> progress.getOrDefault(objective.id(), 0L)
                            >= objective.requiredAmount());
            return new QuestSnapshot(playerId, quest.id(), progress, completed, revision);
        } catch (IOException | IllegalArgumentException failure) {
            throw new IllegalStateException("Could not decode quest state", failure);
        }
    }
}
