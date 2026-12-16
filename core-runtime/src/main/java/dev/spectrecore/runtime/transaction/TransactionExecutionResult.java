package dev.spectrecore.runtime.transaction;

import java.util.Objects;

public record TransactionExecutionResult(TransactionExecutionStatus status) {
    public TransactionExecutionResult {
        Objects.requireNonNull(status, "status");
    }
}
