package dev.spectrecore.api.combat;

import java.util.Objects;
import java.util.UUID;

public record CombatantId(UUID value) {
    public CombatantId {
        Objects.requireNonNull(value, "value");
    }

    public static CombatantId create() {
        return new CombatantId(UUID.randomUUID());
    }
}
