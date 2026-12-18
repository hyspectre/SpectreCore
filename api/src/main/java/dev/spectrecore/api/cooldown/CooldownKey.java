package dev.spectrecore.api.cooldown;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.PlayerId;
import java.util.Objects;

/** Player-scoped cooldown identity. */
public record CooldownKey(PlayerId playerId, NamespacedId cooldownId) {
    public CooldownKey {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(cooldownId, "cooldownId");
    }
}
