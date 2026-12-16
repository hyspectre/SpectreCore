package dev.spectrecore.api.combat;

import java.util.random.RandomGenerator;

public interface CombatService {
    DamageResult resolve(DamageRequest request, RandomGenerator random);
}
