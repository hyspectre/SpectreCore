package dev.spectrecore.api.economy;

public enum TransferStatus {
    APPLIED,
    DUPLICATE,
    SELF_TRANSFER,
    INSUFFICIENT_FUNDS,
    TRANSACTION_ID_REUSED,
    CONFLICT,
    OVERFLOW
}
