package dev.spectrecore.api.cooldown;

/** Outcome of attempting to acquire a cooldown. */
public enum CooldownStatus {
    ACQUIRED,
    ACTIVE,
    CAPACITY_REACHED
}
