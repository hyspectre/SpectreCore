package dev.spectrecore.api.economy;

import java.util.Objects;

public record TransferResult(
        TransferStatus status, BalanceSnapshot senderBalance, BalanceSnapshot recipientBalance) {
    public TransferResult {
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(senderBalance, "senderBalance");
        Objects.requireNonNull(recipientBalance, "recipientBalance");
        if (!senderBalance.currencyId().equals(recipientBalance.currencyId())) {
            throw new IllegalArgumentException("Transfer balances must use the same currency");
        }
    }
}
