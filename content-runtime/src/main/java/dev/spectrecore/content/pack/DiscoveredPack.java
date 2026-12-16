package dev.spectrecore.content.pack;

import java.nio.file.Path;
import java.util.Objects;

/** A validated pack manifest paired with its on-disk directory. */
public record DiscoveredPack(Path directory, PackManifest manifest) {
    public DiscoveredPack {
        directory = Objects.requireNonNull(directory, "directory").toAbsolutePath().normalize();
        Objects.requireNonNull(manifest, "manifest");
    }
}
