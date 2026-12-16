package dev.spectrecore.api.economy;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.PlayerId;
import java.util.Objects;

/** Minor-unit balance and optimistic revision for one player currency pair. */
public record BalanceSnapshot(PlayerId playerId, NamespacedId currencyId, long amount, long revision) {
    public BalanceSnapshot {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(currencyId, "currencyId");
        if (amount < 0 || revision < 0) {
            throw new IllegalArgumentException("Balance amount and revision must be non-negative");
        }
    }
}
