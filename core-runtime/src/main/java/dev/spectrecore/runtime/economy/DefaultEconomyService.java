package dev.spectrecore.runtime.economy;

import dev.spectrecore.api.economy.BalanceSnapshot;
import dev.spectrecore.api.economy.EconomyResult;
import dev.spectrecore.api.economy.EconomyService;
import dev.spectrecore.api.economy.EconomyStatus;
import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.PlayerId;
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
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/**
 * Persistent minor-unit economy with append-only transaction records and atomic balance updates.
 * The balance and its idempotency record are committed in one storage transaction.
 */
public final class DefaultEconomyService implements EconomyService {
    private static final int SCHEMA_VERSION = 1;
    private static final int MAX_CAS_ATTEMPTS = 8;
    private static final NamespacedId BALANCE_NAMESPACE =
            NamespacedId.parse("spectre:economy.balance");
    private static final NamespacedId LEDGER_NAMESPACE =
            NamespacedId.parse("spectre:economy.ledger");

    private enum Operation {
        DEPOSIT,
        WITHDRAW
    }

    private record LedgerEntry(
            Operation operation,
            PlayerId playerId,
            NamespacedId currencyId,
            long amount,
            long resultingBalance,
            long resultingRevision) {
    }

    private final StorageProvider storage;

    public DefaultEconomyService(StorageProvider storage) {
        this.storage = Objects.requireNonNull(storage, "storage");
    }

    @Override
    public CompletionStage<BalanceSnapshot> balance(PlayerId playerId, NamespacedId currencyId) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(currencyId, "currencyId");
        return storage.read(balanceKey(playerId, currencyId))
                .thenApply(value -> value.map(stored -> decodeBalance(stored, playerId, currencyId))
                        .orElseGet(() -> new BalanceSnapshot(playerId, currencyId, 0, 0)));
    }

    @Override
    public CompletionStage<EconomyResult> deposit(
            PlayerId playerId, NamespacedId currencyId, long amount, TransactionId transactionId) {
        return apply(Operation.DEPOSIT, playerId, currencyId, amount, transactionId, 0);
    }

    @Override
    public CompletionStage<EconomyResult> withdraw(
            PlayerId playerId, NamespacedId currencyId, long amount, TransactionId transactionId) {
        return apply(Operation.WITHDRAW, playerId, currencyId, amount, transactionId, 0);
    }

    private CompletionStage<EconomyResult> apply(
            Operation operation,
            PlayerId playerId,
            NamespacedId currencyId,
            long amount,
            TransactionId transactionId,
            int attempt) {
        Objects.requireNonNull(operation, "operation");
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(currencyId, "currencyId");
        Objects.requireNonNull(transactionId, "transactionId");
        if (amount < 1) {
            return CompletableFuture.failedFuture(
                    new IllegalArgumentException("Transaction amount must be positive"));
        }

        StorageKey balanceKey = balanceKey(playerId, currencyId);
        StorageKey ledgerKey = ledgerKey(transactionId);
        return storage.read(ledgerKey).thenCompose(existingLedger -> {
            if (existingLedger.isPresent()) {
                LedgerEntry previous = decodeLedger(existingLedger.orElseThrow());
                if (matches(previous, operation, playerId, currencyId, amount)) {
                    return balance(playerId, currencyId).thenApply(current ->
                            new EconomyResult(EconomyStatus.DUPLICATE, current));
                }
                return balance(playerId, currencyId).thenApply(current ->
                        new EconomyResult(EconomyStatus.TRANSACTION_ID_REUSED, current));
            }

            return storage.read(balanceKey).thenCompose(existingBalance -> {
                BalanceSnapshot current = existingBalance
                        .map(stored -> decodeBalance(stored, playerId, currencyId))
                        .orElseGet(() -> new BalanceSnapshot(playerId, currencyId, 0, 0));
                final long nextAmount;
                try {
                    if (operation == Operation.WITHDRAW && current.amount() < amount) {
                        return CompletableFuture.completedFuture(
                                new EconomyResult(EconomyStatus.INSUFFICIENT_FUNDS, current));
                    }
                    nextAmount = operation == Operation.DEPOSIT
                            ? Math.addExact(current.amount(), amount)
                            : current.amount() - amount;
                } catch (ArithmeticException failure) {
                    return CompletableFuture.completedFuture(
                            new EconomyResult(EconomyStatus.OVERFLOW, current));
                }

                final long nextRevision;
                try {
                    nextRevision = Math.incrementExact(current.revision());
                } catch (ArithmeticException failure) {
                    return CompletableFuture.completedFuture(
                            new EconomyResult(EconomyStatus.OVERFLOW, current));
                }

                BalanceSnapshot updated = new BalanceSnapshot(
                        playerId, currencyId, nextAmount, nextRevision);
                LedgerEntry ledger = new LedgerEntry(
                        operation, playerId, currencyId, amount, nextAmount, nextRevision);
                List<StorageCondition> conditions = List.of(
                        new StorageCondition(balanceKey, existingBalance),
                        new StorageCondition(ledgerKey, Optional.empty()));
                List<StorageMutation> mutations = List.of(
                        new StorageMutation.Upsert(balanceKey, encodeBalance(updated)),
                        new StorageMutation.Upsert(ledgerKey, encodeLedger(ledger)));

                return storage.compareAndSetBatch(conditions, mutations).thenCompose(committed -> {
                    if (committed) {
                        return CompletableFuture.completedFuture(
                                new EconomyResult(EconomyStatus.APPLIED, updated));
                    }
                    if (attempt + 1 >= MAX_CAS_ATTEMPTS) {
                        return balance(playerId, currencyId).thenApply(latest ->
                                new EconomyResult(EconomyStatus.CONFLICT, latest));
                    }
                    return apply(operation, playerId, currencyId, amount, transactionId, attempt + 1);
                });
            });
        });
    }

    private boolean matches(
            LedgerEntry entry,
            Operation operation,
            PlayerId playerId,
            NamespacedId currencyId,
            long amount) {
        return entry.operation() == operation
                && entry.playerId().equals(playerId)
                && entry.currencyId().equals(currencyId)
                && entry.amount() == amount;
    }

    private StorageKey balanceKey(PlayerId playerId, NamespacedId currencyId) {
        return new StorageKey(BALANCE_NAMESPACE,
                playerId + "/" + currencyId.namespace() + "/" + currencyId.value());
    }

    private StorageKey ledgerKey(TransactionId transactionId) {
        return new StorageKey(LEDGER_NAMESPACE, transactionId.toString());
    }

    private StorageValue encodeBalance(BalanceSnapshot balance) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (DataOutputStream output = new DataOutputStream(bytes)) {
                output.writeLong(balance.amount());
                output.writeLong(balance.revision());
            }
            return new StorageValue(SCHEMA_VERSION, bytes.toByteArray());
        } catch (IOException failure) {
            throw new IllegalStateException("Could not encode economy balance", failure);
        }
    }

    private BalanceSnapshot decodeBalance(
            StorageValue value, PlayerId playerId, NamespacedId currencyId) {
        requireSchema(value);
        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(value.payload()))) {
            long amount = input.readLong();
            long revision = input.readLong();
            if (input.available() != 0) {
                throw new IllegalStateException("Economy balance contains trailing bytes");
            }
            return new BalanceSnapshot(playerId, currencyId, amount, revision);
        } catch (IOException | IllegalArgumentException failure) {
            throw new IllegalStateException("Could not decode economy balance", failure);
        }
    }

    private StorageValue encodeLedger(LedgerEntry entry) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (DataOutputStream output = new DataOutputStream(bytes)) {
                output.writeUTF(entry.operation().name());
                output.writeLong(entry.playerId().value().getMostSignificantBits());
                output.writeLong(entry.playerId().value().getLeastSignificantBits());
                output.writeUTF(entry.currencyId().namespace());
                output.writeUTF(entry.currencyId().value());
                output.writeLong(entry.amount());
                output.writeLong(entry.resultingBalance());
                output.writeLong(entry.resultingRevision());
            }
            return new StorageValue(SCHEMA_VERSION, bytes.toByteArray());
        } catch (IOException failure) {
            throw new IllegalStateException("Could not encode economy ledger entry", failure);
        }
    }

    private LedgerEntry decodeLedger(StorageValue value) {
        requireSchema(value);
        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(value.payload()))) {
            Operation operation = Operation.valueOf(input.readUTF());
            PlayerId playerId = new PlayerId(
                    new java.util.UUID(input.readLong(), input.readLong()));
            NamespacedId currencyId = new NamespacedId(input.readUTF(), input.readUTF());
            long amount = input.readLong();
            long resultingBalance = input.readLong();
            long resultingRevision = input.readLong();
            if (input.available() != 0) {
                throw new IllegalStateException("Economy ledger entry contains trailing bytes");
            }
            if (amount < 1 || resultingBalance < 0 || resultingRevision < 1) {
                throw new IllegalStateException("Economy ledger entry contains invalid values");
            }
            return new LedgerEntry(
                    operation, playerId, currencyId, amount, resultingBalance, resultingRevision);
        } catch (IOException | IllegalArgumentException failure) {
            throw new IllegalStateException("Could not decode economy ledger entry", failure);
        }
    }

    private void requireSchema(StorageValue value) {
        if (value.schemaVersion() != SCHEMA_VERSION) {
            throw new IllegalStateException("Unsupported economy storage schema: " + value.schemaVersion());
        }
    }
}
