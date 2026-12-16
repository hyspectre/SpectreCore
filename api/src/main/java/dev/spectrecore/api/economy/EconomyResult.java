package dev.spectrecore.api.economy;

import java.util.Objects;

public record EconomyResult(EconomyStatus status, BalanceSnapshot balance) {
    public EconomyResult {
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(balance, "balance");
    }
}
