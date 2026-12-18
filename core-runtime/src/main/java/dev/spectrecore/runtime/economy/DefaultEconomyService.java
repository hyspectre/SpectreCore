package dev.spectrecore.runtime.economy;

import dev.spectrecore.api.economy.BalanceSnapshot;
import dev.spectrecore.api.economy.EconomyResult;
import dev.spectrecore.api.economy.EconomyService;
import dev.spectrecore.api.economy.EconomyStatus;
import dev.spectrecore.api.economy.TransferResult;
import dev.spectrecore.api.economy.TransferStatus;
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
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/** Persistent minor-unit economy using the shared transaction coordinator. */
public final class DefaultEconomyService implements EconomyService {
    private static final int SCHEMA_VERSION = 1;
    private static final int MAX_CAS_ATTEMPTS = 8;
    private static final NamespacedId BALANCE_NAMESPACE =
            NamespacedId.parse("spectre:economy.balance");
    private static final NamespacedId TRANSACTION_TYPE =
            NamespacedId.parse("spectre:economy.mutation");
    private static final NamespacedId TRANSFER_TRANSACTION_TYPE =
            NamespacedId.parse("spectre:economy.transfer");

    private enum Operation {
        DEPOSIT,
        WITHDRAW
    }

    private final StorageProvider storage;
    private final TransactionExecutor transactions;

    public DefaultEconomyService(StorageProvider storage) {
        this(storage, new DefaultTransactionExecutor(storage));
    }

    public DefaultEconomyService(StorageProvider storage, TransactionExecutor transactions) {
        this.storage = Objects.requireNonNull(storage, "storage");
        this.transactions = Objects.requireNonNull(transactions, "transactions");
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

    @Override
    public CompletionStage<TransferResult> transfer(
            PlayerId sender, PlayerId recipient, NamespacedId currencyId,
            long amount, TransactionId transactionId) {
        Objects.requireNonNull(sender, "sender");
        Objects.requireNonNull(recipient, "recipient");
        Objects.requireNonNull(currencyId, "currencyId");
        Objects.requireNonNull(transactionId, "transactionId");
        if (amount < 1) {
            return CompletableFuture.failedFuture(
                    new IllegalArgumentException("Transfer amount must be positive"));
        }
        if (sender.equals(recipient)) {
            return balance(sender, currencyId).thenApply(current ->
                    new TransferResult(TransferStatus.SELF_TRANSFER, current, current));
        }
        byte[] fingerprint = transferFingerprint(sender, recipient, currencyId, amount);
        return transactions.find(transactionId, TRANSFER_TRANSACTION_TYPE, fingerprint)
                .thenCompose(existing -> {
                    if (existing.isPresent()) {
                        TransferStatus status = existing.orElseThrow() == TransactionExecutionStatus.DUPLICATE
                                ? TransferStatus.DUPLICATE : TransferStatus.TRANSACTION_ID_REUSED;
                        return balances(sender, recipient, currencyId)
                                .thenApply(current -> new TransferResult(
                                        status, current.sender(), current.recipient()));
                    }
                    return transferAttempt(
                            sender, recipient, currencyId, amount, transactionId, fingerprint, 0);
                });
    }

    private CompletionStage<TransferResult> transferAttempt(
            PlayerId sender,
            PlayerId recipient,
            NamespacedId currencyId,
            long amount,
            TransactionId transactionId,
            byte[] fingerprint,
            int attempt) {
        StorageKey senderKey = balanceKey(sender, currencyId);
        StorageKey recipientKey = balanceKey(recipient, currencyId);
        return storage.read(senderKey).thenCombine(storage.read(recipientKey), (fromValue, toValue) -> {
            BalanceSnapshot from = fromValue
                    .map(value -> decodeBalance(value, sender, currencyId))
                    .orElseGet(() -> new BalanceSnapshot(sender, currencyId, 0, 0));
            BalanceSnapshot to = toValue
                    .map(value -> decodeBalance(value, recipient, currencyId))
                    .orElseGet(() -> new BalanceSnapshot(recipient, currencyId, 0, 0));
            return new AccountPair(from, to, fromValue, toValue);
        }).thenCompose(pair -> {
            if (pair.sender().amount() < amount) {
                return CompletableFuture.completedFuture(new TransferResult(
                        TransferStatus.INSUFFICIENT_FUNDS, pair.sender(), pair.recipient()));
            }
            final long recipientAmount;
            final long senderRevision;
            final long recipientRevision;
            try {
                recipientAmount = Math.addExact(pair.recipient().amount(), amount);
                senderRevision = Math.incrementExact(pair.sender().revision());
                recipientRevision = Math.incrementExact(pair.recipient().revision());
            } catch (ArithmeticException failure) {
                return CompletableFuture.completedFuture(new TransferResult(
                        TransferStatus.OVERFLOW, pair.sender(), pair.recipient()));
            }
            BalanceSnapshot updatedSender = new BalanceSnapshot(
                    sender, currencyId, pair.sender().amount() - amount, senderRevision);
            BalanceSnapshot updatedRecipient = new BalanceSnapshot(
                    recipient, currencyId, recipientAmount, recipientRevision);
            TransactionPlan plan = new TransactionPlan(
                    transactionId,
                    TRANSFER_TRANSACTION_TYPE,
                    fingerprint,
                    List.of(
                            new StorageCondition(senderKey, pair.senderValue()),
                            new StorageCondition(recipientKey, pair.recipientValue())),
                    List.of(
                            new StorageMutation.Upsert(senderKey, encodeBalance(updatedSender)),
                            new StorageMutation.Upsert(recipientKey, encodeBalance(updatedRecipient))));
            return transactions.execute(plan).thenCompose(result -> switch (result.status()) {
                case APPLIED -> CompletableFuture.completedFuture(new TransferResult(
                        TransferStatus.APPLIED, updatedSender, updatedRecipient));
                case DUPLICATE -> balances(sender, recipient, currencyId).thenApply(current ->
                        new TransferResult(
                                TransferStatus.DUPLICATE, current.sender(), current.recipient()));
                case ID_REUSED -> balances(sender, recipient, currencyId).thenApply(current ->
                        new TransferResult(
                                TransferStatus.TRANSACTION_ID_REUSED,
                                current.sender(), current.recipient()));
                case CONFLICT -> {
                    if (attempt + 1 >= MAX_CAS_ATTEMPTS) {
                        yield balances(sender, recipient, currencyId).thenApply(current ->
                                new TransferResult(
                                        TransferStatus.CONFLICT, current.sender(), current.recipient()));
                    }
                    yield transferAttempt(
                            sender, recipient, currencyId, amount, transactionId, fingerprint, attempt + 1);
                }
            });
        });
    }

    private record AccountPair(
            BalanceSnapshot sender,
            BalanceSnapshot recipient,
            Optional<StorageValue> senderValue,
            Optional<StorageValue> recipientValue) {
    }

    private record BalancePair(BalanceSnapshot sender, BalanceSnapshot recipient) {
    }

    private CompletionStage<BalancePair> balances(
            PlayerId sender, PlayerId recipient, NamespacedId currencyId) {
        return balance(sender, currencyId).thenCombine(balance(recipient, currencyId), BalancePair::new);
    }

    private byte[] transferFingerprint(
            PlayerId sender, PlayerId recipient, NamespacedId currencyId, long amount) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (DataOutputStream output = new DataOutputStream(bytes)) {
                output.writeUTF("TRANSFER");
                output.writeLong(sender.value().getMostSignificantBits());
                output.writeLong(sender.value().getLeastSignificantBits());
                output.writeLong(recipient.value().getMostSignificantBits());
                output.writeLong(recipient.value().getLeastSignificantBits());
                output.writeUTF(currencyId.toString());
                output.writeLong(amount);
            }
            return bytes.toByteArray();
        } catch (IOException failure) {
            throw new IllegalStateException("Could not encode economy transfer fingerprint", failure);
        }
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
        byte[] fingerprint = fingerprint(operation, playerId, currencyId, amount);
        if (attempt == 0) {
            return transactions.find(transactionId, TRANSACTION_TYPE, fingerprint).thenCompose(existing -> {
                if (existing.isPresent()) {
                    EconomyStatus status = existing.orElseThrow() == TransactionExecutionStatus.DUPLICATE
                            ? EconomyStatus.DUPLICATE : EconomyStatus.TRANSACTION_ID_REUSED;
                    return balance(playerId, currencyId).thenApply(current -> new EconomyResult(status, current));
                }
                return applyBalance(operation, playerId, currencyId, amount, transactionId, fingerprint, attempt);
            });
        }
        return applyBalance(operation, playerId, currencyId, amount, transactionId, fingerprint, attempt);
    }

    private CompletionStage<EconomyResult> applyBalance(
            Operation operation,
            PlayerId playerId,
            NamespacedId currencyId,
            long amount,
            TransactionId transactionId,
            byte[] fingerprint,
            int attempt) {
        StorageKey key = balanceKey(playerId, currencyId);
        return storage.read(key).thenCompose(existing -> {
            BalanceSnapshot current = existing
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
            TransactionPlan plan = new TransactionPlan(
                    transactionId,
                    TRANSACTION_TYPE,
                    fingerprint,
                    List.of(new StorageCondition(key, existing)),
                    List.of(new StorageMutation.Upsert(key, encodeBalance(updated))));

            return transactions.execute(plan).thenCompose(result -> switch (result.status()) {
                case APPLIED -> CompletableFuture.completedFuture(
                        new EconomyResult(EconomyStatus.APPLIED, updated));
                case DUPLICATE -> balance(playerId, currencyId).thenApply(latest ->
                        new EconomyResult(EconomyStatus.DUPLICATE, latest));
                case ID_REUSED -> balance(playerId, currencyId).thenApply(latest ->
                        new EconomyResult(EconomyStatus.TRANSACTION_ID_REUSED, latest));
                case CONFLICT -> {
                    if (attempt + 1 >= MAX_CAS_ATTEMPTS) {
                        yield balance(playerId, currencyId).thenApply(latest ->
                                new EconomyResult(EconomyStatus.CONFLICT, latest));
                    }
                    yield applyBalance(
                            operation, playerId, currencyId, amount, transactionId, fingerprint, attempt + 1);
                }
            });
        });
    }

    private byte[] fingerprint(
            Operation operation, PlayerId playerId, NamespacedId currencyId, long amount) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (DataOutputStream output = new DataOutputStream(bytes)) {
                output.writeUTF(operation.name());
                output.writeLong(playerId.value().getMostSignificantBits());
                output.writeLong(playerId.value().getLeastSignificantBits());
                output.writeUTF(currencyId.toString());
                output.writeLong(amount);
            }
            return bytes.toByteArray();
        } catch (IOException failure) {
            throw new IllegalStateException("Could not encode economy transaction fingerprint", failure);
        }
    }

    private StorageKey balanceKey(PlayerId playerId, NamespacedId currencyId) {
        return new StorageKey(BALANCE_NAMESPACE,
                playerId + "/" + currencyId.namespace() + "/" + currencyId.value());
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
        if (value.schemaVersion() != SCHEMA_VERSION) {
            throw new IllegalStateException("Unsupported economy balance schema: " + value.schemaVersion());
        }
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
}
