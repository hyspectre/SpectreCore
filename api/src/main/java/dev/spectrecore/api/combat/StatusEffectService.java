package dev.spectrecore.api.combat;

import dev.spectrecore.api.combat.CombatantId;
import dev.spectrecore.api.id.NamespacedId;
import java.util.List;
import java.util.Optional;

public interface StatusEffectService {
    StatusEffectApplyResult apply(
            CombatantId target, Optional<CombatantId> source, StatusEffectDefinition definition);

    List<ActiveStatusEffect> active(CombatantId target);

    boolean remove(CombatantId target, NamespacedId effectId);

    void clear(CombatantId target);
}
