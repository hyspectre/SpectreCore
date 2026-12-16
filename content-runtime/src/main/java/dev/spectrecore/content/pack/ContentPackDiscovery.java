package dev.spectrecore.content.pack;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/** Discovers directory-based content packs without following pack-directory symlinks. */
public final class ContentPackDiscovery {
    private final PackManifestLoader manifestLoader;

    public ContentPackDiscovery(PackManifestLoader manifestLoader) {
        this.manifestLoader = Objects.requireNonNull(manifestLoader, "manifestLoader");
    }

    public List<DiscoveredPack> discover(Path contentDirectory) {
        Objects.requireNonNull(contentDirectory, "contentDirectory");
        Path root = contentDirectory.toAbsolutePath().normalize();
        if (Files.isSymbolicLink(root)) {
            throw new ContentPackException("Content root must not be a symbolic link: " + root);
        }
        try {
            Files.createDirectories(root);
            if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) {
                throw new ContentPackException("Content root is not a directory: " + root);
            }
            try (var children = Files.list(root)) {
                return children
                        .filter(path -> Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS))
                        .sorted(Comparator.comparing(path -> path.getFileName().toString()))
                        .map(this::readPack)
                        .toList();
            }
        } catch (IOException failure) {
            throw new ContentPackException("Could not discover content packs in " + root, failure);
        }
    }

    private DiscoveredPack readPack(Path directory) {
        Path manifest = directory.resolve("manifest.yml").normalize();
        if (!manifest.startsWith(directory.toAbsolutePath().normalize())
                || Files.isSymbolicLink(manifest)
                || !Files.isRegularFile(manifest, LinkOption.NOFOLLOW_LINKS)) {
            throw new ContentPackException("Pack directory is missing a regular manifest.yml: " + directory);
        }
        try (var input = Files.newInputStream(manifest)) {
            return new DiscoveredPack(directory, manifestLoader.load(input));
        } catch (IOException failure) {
            throw new ContentPackException("Could not read pack manifest: " + manifest, failure);
        }
    }
}
