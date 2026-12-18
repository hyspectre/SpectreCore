package dev.spectrecore.runtime.economy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.spectrecore.api.economy.EconomyStatus;
import dev.spectrecore.api.economy.TransferStatus;
import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.PlayerId;
import dev.spectrecore.api.id.TransactionId;
import dev.spectrecore.storage.sqlite.SqliteStorageProvider;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DefaultEconomyServiceTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void appliesDepositsWithdrawalsAndIdempotentRetries() {
        SqliteStorageProvider storage = SqliteStorageProvider.open(
                temporaryDirectory.resolve("economy.db"), 128).toCompletableFuture().join();
        DefaultEconomyService economy = new DefaultEconomyService(storage);
        PlayerId player = new PlayerId(UUID.randomUUID());
        NamespacedId currency = NamespacedId.parse("demo:coin");
        TransactionId depositId = TransactionId.create();
        try {
            var deposit = economy.deposit(player, currency, 100, depositId).toCompletableFuture().join();
            assertEquals(EconomyStatus.APPLIED, deposit.status());
            assertEquals(100, deposit.balance().amount());

            var duplicate = economy.deposit(player, currency, 100, depositId).toCompletableFuture().join();
            assertEquals(EconomyStatus.DUPLICATE, duplicate.status());
            assertEquals(100, economy.balance(player, currency).toCompletableFuture().join().amount());

            var reused = economy.deposit(player, currency, 101, depositId).toCompletableFuture().join();
            assertEquals(EconomyStatus.TRANSACTION_ID_REUSED, reused.status());

            var withdraw = economy.withdraw(
                    player, currency, 40, TransactionId.create()).toCompletableFuture().join();
            assertEquals(EconomyStatus.APPLIED, withdraw.status());
            assertEquals(60, withdraw.balance().amount());

            var duplicateAfterSpend = economy.deposit(player, currency, 100, depositId)
                    .toCompletableFuture().join();
            assertEquals(EconomyStatus.DUPLICATE, duplicateAfterSpend.status());
            assertEquals(60, duplicateAfterSpend.balance().amount());

            var insufficient = economy.withdraw(
                    player, currency, 100, TransactionId.create()).toCompletableFuture().join();
            assertEquals(EconomyStatus.INSUFFICIENT_FUNDS, insufficient.status());
            assertEquals(60, economy.balance(player, currency).toCompletableFuture().join().amount());
        } finally {
            storage.closeAsync().toCompletableFuture().join();
        }
    }

    @Test
    void concurrentDepositsDoNotLoseUpdates() {
        SqliteStorageProvider storage = SqliteStorageProvider.open(
                temporaryDirectory.resolve("concurrent-economy.db"), 128).toCompletableFuture().join();
        DefaultEconomyService economy = new DefaultEconomyService(storage);
        PlayerId player = new PlayerId(UUID.randomUUID());
        NamespacedId currency = NamespacedId.parse("demo:coin");
        try {
            CompletableFuture.allOf(
                    economy.deposit(player, currency, 10, TransactionId.create()).toCompletableFuture(),
                    economy.deposit(player, currency, 20, TransactionId.create()).toCompletableFuture(),
                    economy.deposit(player, currency, 30, TransactionId.create()).toCompletableFuture())
                    .join();

            assertEquals(60, economy.balance(player, currency).toCompletableFuture().join().amount());
        } finally {
            storage.closeAsync().toCompletableFuture().join();
        }
    }

    @Test
    void transfersAreAtomicAndIdempotentAcrossBothBalances() {
        SqliteStorageProvider storage = SqliteStorageProvider.open(
                temporaryDirectory.resolve("transfers.db"), 128).toCompletableFuture().join();
        DefaultEconomyService economy = new DefaultEconomyService(storage);
        PlayerId sender = new PlayerId(UUID.randomUUID());
        PlayerId recipient = new PlayerId(UUID.randomUUID());
        NamespacedId currency = NamespacedId.parse("demo:coin");
        TransactionId transferId = TransactionId.create();
        try {
            economy.deposit(sender, currency, 100, TransactionId.create()).toCompletableFuture().join();

            var transfer = economy.transfer(sender, recipient, currency, 40, transferId)
                    .toCompletableFuture().join();
            assertEquals(TransferStatus.APPLIED, transfer.status());
            assertEquals(60, transfer.senderBalance().amount());
            assertEquals(40, transfer.recipientBalance().amount());

            var duplicate = economy.transfer(sender, recipient, currency, 40, transferId)
                    .toCompletableFuture().join();
            assertEquals(TransferStatus.DUPLICATE, duplicate.status());
            assertEquals(60, economy.balance(sender, currency).toCompletableFuture().join().amount());
            assertEquals(40, economy.balance(recipient, currency).toCompletableFuture().join().amount());

            var reused = economy.transfer(sender, recipient, currency, 41, transferId)
                    .toCompletableFuture().join();
            assertEquals(TransferStatus.TRANSACTION_ID_REUSED, reused.status());

            var insufficient = economy.transfer(
                    sender, recipient, currency, 100, TransactionId.create()).toCompletableFuture().join();
            assertEquals(TransferStatus.INSUFFICIENT_FUNDS, insufficient.status());
            assertEquals(60, economy.balance(sender, currency).toCompletableFuture().join().amount());

            var self = economy.transfer(
                    sender, sender, currency, 10, TransactionId.create()).toCompletableFuture().join();
            assertEquals(TransferStatus.SELF_TRANSFER, self.status());
        } finally {
            storage.closeAsync().toCompletableFuture().join();
        }
    }

    @Test
    void concurrentTransfersCannotOverspendOrLoseCredits() {
        SqliteStorageProvider storage = SqliteStorageProvider.open(
                temporaryDirectory.resolve("concurrent-transfers.db"), 128).toCompletableFuture().join();
        DefaultEconomyService economy = new DefaultEconomyService(storage);
        PlayerId sender = new PlayerId(UUID.randomUUID());
        PlayerId firstRecipient = new PlayerId(UUID.randomUUID());
        PlayerId secondRecipient = new PlayerId(UUID.randomUUID());
        NamespacedId currency = NamespacedId.parse("demo:coin");
        try {
            economy.deposit(sender, currency, 100, TransactionId.create()).toCompletableFuture().join();
            var first = economy.transfer(sender, firstRecipient, currency, 80, TransactionId.create())
                    .toCompletableFuture();
            var second = economy.transfer(sender, secondRecipient, currency, 80, TransactionId.create())
                    .toCompletableFuture();
            CompletableFuture.allOf(first, second).join();

            long senderBalance = economy.balance(sender, currency).toCompletableFuture().join().amount();
            long credited = economy.balance(firstRecipient, currency).toCompletableFuture().join().amount()
                    + economy.balance(secondRecipient, currency).toCompletableFuture().join().amount();
            assertEquals(20, senderBalance);
            assertEquals(80, credited);
        } finally {
            storage.closeAsync().toCompletableFuture().join();
        }
    }

    @Test
    void rejectsNonPositiveAmounts() {
        SqliteStorageProvider storage = SqliteStorageProvider.open(
                temporaryDirectory.resolve("invalid-economy.db"), 64).toCompletableFuture().join();
        DefaultEconomyService economy = new DefaultEconomyService(storage);
        try {
            assertThrows(CompletionException.class, () -> economy.deposit(
                    new PlayerId(UUID.randomUUID()), NamespacedId.parse("demo:coin"),
                    0, TransactionId.create()).toCompletableFuture().join());
        } finally {
            storage.closeAsync().toCompletableFuture().join();
        }
    }
}
