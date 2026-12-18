package dev.spectrecore.api.resource;

import dev.spectrecore.api.item.ItemInstance;
import java.time.Duration;
import java.util.List;
import java.util.Objects;

public record ResourceActionResult(
        ResourceActionStatus status, List<ItemInstance> rewards, Duration remainingCooldown) {
    public ResourceActionResult {
        Objects.requireNonNull(status, "status");
        rewards = List.copyOf(Objects.requireNonNull(rewards, "rewards"));
        Objects.requireNonNull(remainingCooldown, "remainingCooldown");
        if (remainingCooldown.isNegative()) {
            throw new IllegalArgumentException("remainingCooldown must not be negative");
        }
        if (status != ResourceActionStatus.SUCCESS && !rewards.isEmpty()) {
            throw new IllegalArgumentException("Only successful actions can return rewards");
        }
    }
}
