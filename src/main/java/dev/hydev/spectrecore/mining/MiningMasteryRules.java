package dev.hydev.spectrecore.mining;

/** Relative bonuses, not percentage points. Fixed point keeps fractional resonance. */
public final class MiningMasteryRules {
    private MiningMasteryRules() { }
    public static double multiplier(int bonusPercent) { return 1 + Math.clamp(bonusPercent, 0, 200) / 100.0; }
    public static double chance(double base, int bonusPercent) { return Math.clamp(base * multiplier(bonusPercent), 0, 100); }
    public static long charge(int base, int bonusPercent, int remainder) {
        return (long) base * (100 + Math.clamp(bonusPercent, 0, 200)) + Math.clamp(remainder, 0, 99);
    }
}
