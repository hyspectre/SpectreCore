package dev.spectrecore.runtime.transaction;

public enum TransactionExecutionStatus {
    APPLIED,
    DUPLICATE,
    ID_REUSED,
    CONFLICT
}
