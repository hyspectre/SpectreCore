package dev.spectrecore.api.economy;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.PlayerId;
import dev.spectrecore.api.id.TransactionId;
import java.util.concurrent.CompletionStage;

public interface EconomyService {
    CompletionStage<BalanceSnapshot> balance(PlayerId playerId, NamespacedId currencyId);

    CompletionStage<EconomyResult> deposit(
            PlayerId playerId, NamespacedId currencyId, long amount, TransactionId transactionId);

    CompletionStage<EconomyResult> withdraw(
            PlayerId playerId, NamespacedId currencyId, long amount, TransactionId transactionId);

    CompletionStage<TransferResult> transfer(
            PlayerId sender, PlayerId recipient, NamespacedId currencyId,
            long amount, TransactionId transactionId);
}
