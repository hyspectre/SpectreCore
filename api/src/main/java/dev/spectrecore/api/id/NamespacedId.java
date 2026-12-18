package dev.spectrecore.api.id;

import java.util.Objects;
import java.util.regex.Pattern;

/** Stable identifier in namespace:value form. */
public record NamespacedId(String namespace, String value) implements Comparable<NamespacedId> {
    private static final Pattern PART = Pattern.compile("[a-z0-9._-]+");

    public NamespacedId {
        Objects.requireNonNull(namespace, "namespace");
        Objects.requireNonNull(value, "value");
        if (!PART.matcher(namespace).matches() || !PART.matcher(value).matches()) {
            throw new IllegalArgumentException("Identifier parts must match [a-z0-9._-]+");
        }
    }

    public static NamespacedId parse(String input) {
        Objects.requireNonNull(input, "input");
        int separator = input.indexOf(':');
        if (separator <= 0 || separator != input.lastIndexOf(':') || separator == input.length() - 1) {
            throw new IllegalArgumentException("Expected namespace:value");
        }
        return new NamespacedId(input.substring(0, separator), input.substring(separator + 1));
    }

    @Override
    public String toString() {
        return namespace + ":" + value;
    }

    @Override
    public int compareTo(NamespacedId other) {
        Objects.requireNonNull(other, "other");
        return toString().compareTo(other.toString());
    }
}
