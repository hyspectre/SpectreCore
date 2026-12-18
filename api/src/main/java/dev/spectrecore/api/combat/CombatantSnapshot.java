package dev.spectrecore.api.combat;

import dev.spectrecore.api.attribute.AttributeSnapshot;
import java.util.Objects;

public record CombatantSnapshot(CombatantId id, AttributeSnapshot attributes) {
    public CombatantSnapshot {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(attributes, "attributes");
    }
}
