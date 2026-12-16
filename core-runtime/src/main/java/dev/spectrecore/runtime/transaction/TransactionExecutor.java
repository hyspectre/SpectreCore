package dev.spectrecore.runtime.transaction;

import java.util.concurrent.CompletionStage;

public interface TransactionExecutor {
    CompletionStage<TransactionExecutionResult> execute(TransactionPlan plan);
}
