package dev.spectrecore.combat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.spectrecore.api.combat.StatusEffectDefinition;
import dev.spectrecore.api.combat.StatusEffectStacking;
import dev.spectrecore.api.combat.CombatantId;
import dev.spectrecore.api.id.NamespacedId;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class DefaultStatusEffectServiceTest {
    private static StatusEffectDefinition effect(StatusEffectStacking stacking, int maxStacks) {
        return new StatusEffectDefinition(
                NamespacedId.parse("demo:poison"), Duration.ofSeconds(5), maxStacks, stacking, List.of());
    }

    @Test
    void stackPolicyIncrementsUntilMaximumAndRefreshesDuration() {
        AtomicLong clock = new AtomicLong();
        DefaultStatusEffectService service = new DefaultStatusEffectService(clock::get);
        CombatantId target = CombatantId.create();
        var definition = effect(StatusEffectStacking.STACK, 3);

        service.apply(target, Optional.empty(), definition);
        clock.addAndGet(Duration.ofSeconds(1).toNanos());
        var second = service.apply(target, Optional.empty(), definition);
        var third = service.apply(target, Optional.empty(), definition);
        var fourth = service.apply(target, Optional.empty(), definition);

        assertEquals(2, second.effect().orElseThrow().stacks());
        assertEquals(3, third.effect().orElseThrow().stacks());
        assertEquals(3, fourth.effect().orElseThrow().stacks());
        assertEquals(Duration.ofSeconds(5), fourth.effect().orElseThrow().remaining());
    }

    @Test
    void extendPolicyAddsRemainingDurationAndExpiredEffectsAreRemoved() {
        AtomicLong clock = new AtomicLong();
        DefaultStatusEffectService service = new DefaultStatusEffectService(clock::get);
        CombatantId target = CombatantId.create();
        var definition = effect(StatusEffectStacking.EXTEND, 5);

        service.apply(target, Optional.empty(), definition);
        clock.addAndGet(Duration.ofSeconds(2).toNanos());
        var extended = service.apply(target, Optional.empty(), definition);
        assertEquals(Duration.ofSeconds(8), extended.effect().orElseThrow().remaining());

        clock.addAndGet(Duration.ofSeconds(8).toNanos());
        assertTrue(service.active(target).isEmpty());
    }

    @Test
    void refreshResetsStacksAndEffectsCanBeRemoved() {
        DefaultStatusEffectService service = new DefaultStatusEffectService();
        CombatantId target = CombatantId.create();
        var stacking = effect(StatusEffectStacking.STACK, 5);
        service.apply(target, Optional.empty(), stacking);
        service.apply(target, Optional.empty(), stacking);
        var refreshed = service.apply(target, Optional.empty(),
                effect(StatusEffectStacking.REFRESH, 5));

        assertEquals(1, refreshed.effect().orElseThrow().stacks());
        assertTrue(service.remove(target, NamespacedId.parse("demo:poison")));
        assertFalse(service.remove(target, NamespacedId.parse("demo:poison")));
    }
}
