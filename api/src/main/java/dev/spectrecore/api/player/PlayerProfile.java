package dev.spectrecore.api.player;

import dev.spectrecore.api.id.PlayerId;
import java.time.Instant;
import java.util.Objects;
import java.util.regex.Pattern;

/** Platform-independent persistent player identity and basic profile metadata. */
public record PlayerProfile(
        PlayerId id,
        String lastKnownName,
        String localeTag,
        Instant firstSeen,
        Instant lastSeen,
        long revision) {
    private static final Pattern LOCALE_TAG = Pattern.compile("[A-Za-z0-9-]{2,64}");

    public PlayerProfile {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(lastKnownName, "lastKnownName");
        Objects.requireNonNull(localeTag, "localeTag");
        Objects.requireNonNull(firstSeen, "firstSeen");
        Objects.requireNonNull(lastSeen, "lastSeen");
        lastKnownName = lastKnownName.strip();
        if (lastKnownName.isEmpty() || lastKnownName.length() > 64) {
            throw new IllegalArgumentException("lastKnownName must contain 1 to 64 characters");
        }
        if (!LOCALE_TAG.matcher(localeTag).matches()) {
            throw new IllegalArgumentException("Invalid locale tag");
        }
        if (lastSeen.isBefore(firstSeen)) {
            throw new IllegalArgumentException("lastSeen cannot be before firstSeen");
        }
        if (revision < 0) {
            throw new IllegalArgumentException("revision must be non-negative");
        }
    }
}
