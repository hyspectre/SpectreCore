package dev.spectrecore.runtime.transaction;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.TransactionId;
import java.util.Optional;
import java.util.concurrent.CompletionStage;

public interface TransactionExecutor {
    CompletionStage<Optional<TransactionExecutionStatus>> find(
            TransactionId transactionId, NamespacedId type, byte[] fingerprint);

    CompletionStage<TransactionExecutionResult> execute(TransactionPlan plan);
}
