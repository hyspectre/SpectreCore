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

    public static VersionRange parse(String expression) {
        Objects.requireNonNull(expression, "expression");
        String trimmed = expression.trim();
        if (trimmed.equals("*")) {
            return any();
        }
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("Version range must not be blank");
        }
        if (trimmed.startsWith(">=") && !trimmed.contains(" ")) {
            return new VersionRange(PackVersion.parse(trimmed.substring(2)), null);
        }
        if (trimmed.startsWith("<") && !trimmed.contains(" ")) {
            return new VersionRange(new PackVersion(0, 0, 0), PackVersion.parse(trimmed.substring(1)));
        }
        if (!trimmed.contains(" ")) {
            String exact = trimmed.startsWith("=") ? trimmed.substring(1) : trimmed;
            return exact(PackVersion.parse(exact));
        }

        PackVersion minimum = new PackVersion(0, 0, 0);
        PackVersion maximum = null;
        for (String token : trimmed.split("\\s+")) {
            if (token.startsWith(">=")) {
                minimum = PackVersion.parse(token.substring(2));
            } else if (token.startsWith("<")) {
                maximum = PackVersion.parse(token.substring(1));
            } else {
                throw new IllegalArgumentException("Unsupported version range token: " + token);
            }
        }
        return new VersionRange(minimum, maximum);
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
