package dev.spectrecore.combat;

import dev.spectrecore.api.combat.ActiveStatusEffect;
import dev.spectrecore.api.combat.StatusEffectApplyResult;
import dev.spectrecore.api.combat.StatusEffectApplyStatus;
import dev.spectrecore.api.combat.StatusEffectDefinition;
import dev.spectrecore.api.combat.StatusEffectService;
import dev.spectrecore.api.combat.StatusEffectStacking;
import dev.spectrecore.api.combat.CombatantId;
import dev.spectrecore.api.id.NamespacedId;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.LongSupplier;

/** Bounded monotonic-time status effect store with explicit stacking policies. */
public final class DefaultStatusEffectService implements StatusEffectService {
    private static final long MAX_DURATION_NANOS = Duration.ofDays(30).toNanos();
    private static final int MAX_COMBATANTS = 100_000;
    private static final int MAX_EFFECTS_PER_COMBATANT = 64;

    private record Instance(
            StatusEffectDefinition definition, Optional<CombatantId> source,
            int stacks, long expiresAtNanos) {
    }

    private final Map<CombatantId, Map<NamespacedId, Instance>> active = new HashMap<>();
    private final LongSupplier nanoTime;

    public DefaultStatusEffectService(LongSupplier nanoTime) {
        this.nanoTime = Objects.requireNonNull(nanoTime, "nanoTime");
    }

    public DefaultStatusEffectService() {
        this(System::nanoTime);
    }

    @Override
    public synchronized StatusEffectApplyResult apply(
            CombatantId target, Optional<CombatantId> source, StatusEffectDefinition definition) {
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(definition, "definition");
        long now = nanoTime.getAsLong();
        Map<NamespacedId, Instance> effects = active.get(target);
        if (effects != null) {
            removeExpired(effects, now);
            if (effects.isEmpty()) {
                active.remove(target);
                effects = null;
            }
        }

        Instance previous = effects == null ? null : effects.get(definition.id());
        if (previous == null && effects != null && effects.size() >= MAX_EFFECTS_PER_COMBATANT) {
            return new StatusEffectApplyResult(StatusEffectApplyStatus.CAPACITY_REACHED, Optional.empty());
        }
        if (effects == null && active.size() >= MAX_COMBATANTS) {
            cleanupExpired(now);
            if (active.size() >= MAX_COMBATANTS) {
                return new StatusEffectApplyResult(StatusEffectApplyStatus.CAPACITY_REACHED, Optional.empty());
            }
            effects = new HashMap<>();
            active.put(target, effects);
        } else if (effects == null) {
            effects = new HashMap<>();
            active.put(target, effects);
        }

        long durationNanos = definition.duration().toNanos();
        int stacks = 1;
        long expiry = now + durationNanos;
        if (previous != null) {
            stacks = switch (definition.stacking()) {
                case REFRESH -> 1;
                case STACK, EXTEND -> Math.min(
                        definition.maximumStacks(), previous.stacks() + 1);
            };
            if (definition.stacking() == StatusEffectStacking.EXTEND) {
                long remaining = Math.max(0, previous.expiresAtNanos() - now);
                long extended = Math.min(MAX_DURATION_NANOS, remaining + durationNanos);
                expiry = now + extended;
            }
        }
        Instance replacement = new Instance(definition, source, stacks, expiry);
        effects.put(definition.id(), replacement);
        return new StatusEffectApplyResult(
                StatusEffectApplyStatus.APPLIED, Optional.of(toActive(replacement, now)));
    }

    @Override
    public synchronized List<ActiveStatusEffect> active(CombatantId target) {
        Objects.requireNonNull(target, "target");
        Map<NamespacedId, Instance> effects = active.get(target);
        if (effects == null) {
            return List.of();
        }
        long now = nanoTime.getAsLong();
        removeExpired(effects, now);
        if (effects.isEmpty()) {
            active.remove(target);
            return List.of();
        }
        List<ActiveStatusEffect> result = new ArrayList<>(effects.size());
        effects.values().forEach(instance -> result.add(toActive(instance, now)));
        return List.copyOf(result);
    }

    @Override
    public synchronized boolean remove(CombatantId target, NamespacedId effectId) {
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(effectId, "effectId");
        Map<NamespacedId, Instance> effects = active.get(target);
        if (effects == null) {
            return false;
        }
        boolean removed = effects.remove(effectId) != null;
        if (effects.isEmpty()) {
            active.remove(target);
        }
        return removed;
    }

    @Override
    public synchronized void clear(CombatantId target) {
        active.remove(Objects.requireNonNull(target, "target"));
    }

    private ActiveStatusEffect toActive(Instance instance, long now) {
        long remaining = instance.expiresAtNanos() - now;
        return new ActiveStatusEffect(
                instance.definition(), instance.source(), instance.stacks(), Duration.ofNanos(remaining));
    }

    private void removeExpired(Map<NamespacedId, Instance> effects, long now) {
        Iterator<Instance> iterator = effects.values().iterator();
        while (iterator.hasNext()) {
            if (iterator.next().expiresAtNanos() - now <= 0) {
                iterator.remove();
            }
        }
    }

    private void cleanupExpired(long now) {
        Iterator<Map.Entry<CombatantId, Map<NamespacedId, Instance>>> iterator =
                active.entrySet().iterator();
        while (iterator.hasNext()) {
            Map<NamespacedId, Instance> effects = iterator.next().getValue();
            removeExpired(effects, now);
            if (effects.isEmpty()) {
                iterator.remove();
            }
        }
    }
}
