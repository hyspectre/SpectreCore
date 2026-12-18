package dev.spectrecore.content.pack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class PackManifestLoaderTest {
    private static PackManifest load(String yaml) {
        return new PackManifestLoader().load(new ByteArrayInputStream(
                yaml.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void parsesValidManifestAndCapabilityDeclarations() {
        PackManifest manifest = load("""
                id: demo:adventure
                version: 1.2.0
                minimum-engine-version: 0.1.0
                dependencies:
                  demo:base: ">=1.0.0 <2.0.0"
                required-capabilities:
                  - spectre:resource.mining
                optional-capabilities:
                  - spectre:resource.fishing
                """);

        assertEquals("demo:adventure", manifest.id().toString());
        assertEquals(1, manifest.dependencies().size());
        assertTrue(manifest.requiredCapabilities().contains(
                dev.spectrecore.api.id.NamespacedId.parse("spectre:resource.mining")));
    }

    @Test
    void rejectsUnknownFieldsDuplicateKeysAndMalformedValues() {
        assertThrows(ContentPackException.class, () -> load("""
                id: demo:test
                version: 1.0.0
                minimum-engine-version: 0.1.0
                enabled: true
                """));
        assertThrows(ContentPackException.class, () -> load("""
                id: demo:test
                id: demo:other
                version: 1.0.0
                minimum-engine-version: 0.1.0
                """));
        assertThrows(ContentPackException.class, () -> load("""
                id: demo:test
                version: not-a-version
                minimum-engine-version: 0.1.0
                """));
    }

    @Test
    void parsesAndChecksVersionRanges() {
        VersionRange range = VersionRange.parse(">=1.2.0 <2.0.0");

        assertTrue(range.includes(PackVersion.parse("1.2.0")));
        assertTrue(range.includes(PackVersion.parse("1.9.9")));
        org.junit.jupiter.api.Assertions.assertFalse(range.includes(PackVersion.parse("2.0.0")));
    }
}
