package dev.spectrecore.content.pack;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.content.ContentDefinition;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/** Loads bounded, safe YAML definition documents from one pack's definitions directory. */
public final class ContentDefinitionLoader {
    private static final long MAX_FILE_BYTES = 1_000_000;
    private static final long MAX_TOTAL_BYTES = 16_000_000;
    private static final int MAX_FILES = 2_048;

    public List<ContentDefinition> load(Path packDirectory, NamespacedId packId) {
        Objects.requireNonNull(packDirectory, "packDirectory");
        Objects.requireNonNull(packId, "packId");
        Path definitions = packDirectory.toAbsolutePath().normalize().resolve("definitions");
        if (Files.notExists(definitions, LinkOption.NOFOLLOW_LINKS)) {
            return List.of();
        }
        if (Files.isSymbolicLink(definitions)
                || !Files.isDirectory(definitions, LinkOption.NOFOLLOW_LINKS)) {
            throw new ContentPackException("Pack definitions path must be a real directory: " + definitions);
        }

        try (var paths = Files.walk(definitions)) {
            List<Path> files = paths
                    .filter(path -> !path.equals(definitions))
                    .filter(path -> path.toString().endsWith(".yml") || path.toString().endsWith(".yaml"))
                    .sorted(Comparator.comparing(path -> definitions.relativize(path).toString()))
                    .toList();
            if (files.size() > MAX_FILES) {
                throw new ContentPackException("Pack contains too many definition files: " + packId);
            }

            long totalBytes = 0;
            List<ContentDefinition> loaded = new ArrayList<>(files.size());
            for (Path file : files) {
                if (Files.isSymbolicLink(file)
                        || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
                    throw new ContentPackException("Definition files must not be symlinks or special files: " + file);
                }
                long size = Files.size(file);
                if (size > MAX_FILE_BYTES) {
                    throw new ContentPackException("Definition exceeds size limit: " + file);
                }
                totalBytes = Math.addExact(totalBytes, size);
                if (totalBytes > MAX_TOTAL_BYTES) {
                    throw new ContentPackException("Pack definitions exceed total size limit: " + packId);
                }
                String raw = Files.readString(file, StandardCharsets.UTF_8);
                loaded.add(parse(raw, packId, file));
            }
            return List.copyOf(loaded);
        } catch (IOException failure) {
            throw new ContentPackException("Could not read definitions for pack " + packId, failure);
        } catch (ArithmeticException failure) {
            throw new ContentPackException("Pack definition size overflow: " + packId, failure);
        }
    }

    private ContentDefinition parse(String raw, NamespacedId packId, Path source) {
        LoaderOptions options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        options.setMaxAliasesForCollections(0);
        options.setNestingDepthLimit(32);
        options.setCodePointLimit((int) MAX_FILE_BYTES);

        Object document;
        try {
            document = new Yaml(new SafeConstructor(options)).load(raw);
        } catch (RuntimeException failure) {
            throw new ContentPackException("Invalid definition YAML: " + source, failure);
        }
        if (!(document instanceof Map<?, ?> fields)) {
            throw new ContentPackException("Definition root must be a mapping: " + source);
        }
        Object idValue = fields.get("id");
        Object typeValue = fields.get("type");
        Object schemaValue = fields.containsKey("schema-version")
                ? fields.get("schema-version") : Integer.valueOf(1);
        if (!(idValue instanceof String idText) || !(typeValue instanceof String typeText)) {
            throw new ContentPackException("Definition requires string 'id' and 'type': " + source);
        }
        if (!(schemaValue instanceof Number schemaNumber)
                || schemaNumber.longValue() < 1
                || schemaNumber.longValue() > Integer.MAX_VALUE
                || schemaNumber.doubleValue() != schemaNumber.longValue()) {
            throw new ContentPackException("Definition schema-version must be a positive integer: " + source);
        }
        try {
            return new ContentDefinition(
                    NamespacedId.parse(idText),
                    NamespacedId.parse(typeText),
                    packId,
                    schemaNumber.intValue(),
                    raw);
        } catch (IllegalArgumentException failure) {
            throw new ContentPackException("Invalid definition metadata in " + source, failure);
        }
    }
}
