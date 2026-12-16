package dev.spectrecore.content.pack;

import java.util.Objects;

/** Inclusive minimum and exclusive maximum version constraint. */
public record VersionRange(PackVersion minimumInclusive, PackVersion maximumExclusive) {
    public VersionRange {
        Objects.requireNonNull(minimumInclusive, "minimumInclusive");
        if (maximumExclusive != null && maximumExclusive.compareTo(minimumInclusive) <= 0) {
            throw new IllegalArgumentException("maximumExclusive must be greater than minimumInclusive");
        }
    }

    public boolean includes(PackVersion version) {
        Objects.requireNonNull(version, "version");
        return version.compareTo(minimumInclusive) >= 0
                && (maximumExclusive == null || version.compareTo(maximumExclusive) < 0);
    }

    public static VersionRange any() {
        return new VersionRange(new PackVersion(0, 0, 0), null);
    }

    public static VersionRange exact(PackVersion version) {
        Objects.requireNonNull(version, "version");
        return new VersionRange(version, new PackVersion(
                version.major(), version.minor(), Math.addExact(version.patch(), 1)));
    }
}
