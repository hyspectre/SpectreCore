package dev.spectrecore.paper.item;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.item.ItemDefinition;
import dev.spectrecore.api.item.ItemInstance;
import dev.spectrecore.runtime.item.ItemStackOperations;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

/** Converts logical SpectreCore items to and from Paper ItemStacks using PDC identity. */
public final class PaperItemAdapter {
    private static final int DATA_FORMAT_VERSION = 1;
    private static final int MAX_DATA_ENTRIES = 128;
    private static final int MAX_ENCODED_DATA_LENGTH = 32_768;

    private final NamespacedKey definitionKey;
    private final NamespacedKey instanceKey;
    private final NamespacedKey dataKey;
    private final ItemStackOperations stackOperations = new ItemStackOperations();

    public PaperItemAdapter(JavaPlugin plugin) {
        definitionKey = new NamespacedKey(plugin, "item_id");
        instanceKey = new NamespacedKey(plugin, "instance_id");
        dataKey = new NamespacedKey(plugin, "item_data");
    }

    public ItemStack toBukkit(ItemInstance instance, ItemDefinition definition) {
        stackOperations.validate(instance, definition);
        Material material = definition.baseMaterial()
                .map(this::resolveMaterial)
                .orElse(Material.PAPER);

        ItemStack stack = new ItemStack(material, instance.amount());
        ItemMeta meta = stack.getItemMeta();
        // The logical item definition owns its stack limit, not the vanilla
        // material default. Paper persists this limit in the item's metadata.
        meta.setMaxStackSize(definition.maxStackSize());
        meta.customName(Component.text(definition.displayName()));
        PersistentDataContainer data = meta.getPersistentDataContainer();
        data.set(definitionKey, PersistentDataType.STRING, definition.id().toString());
        instance.instanceId().ifPresent(id ->
                data.set(instanceKey, PersistentDataType.STRING, id.toString()));
        if (!instance.data().isEmpty()) {
            data.set(dataKey, PersistentDataType.STRING, encodeData(instance.data()));
        }
        stack.setItemMeta(meta);
        return stack;
    }

    public Optional<ItemInstance> fromBukkit(ItemStack stack) {
        if (stack == null || stack.getType().isAir() || !stack.hasItemMeta()) {
            return Optional.empty();
        }
        PersistentDataContainer data = stack.getItemMeta().getPersistentDataContainer();
        String definitionText = data.get(definitionKey, PersistentDataType.STRING);
        if (definitionText == null) {
            return Optional.empty();
        }
        NamespacedId definitionId = NamespacedId.parse(definitionText);
        String instanceText = data.get(instanceKey, PersistentDataType.STRING);
        Optional<UUID> instanceId = instanceText == null
                ? Optional.empty() : Optional.of(UUID.fromString(instanceText));
        String encodedData = data.get(dataKey, PersistentDataType.STRING);
        Map<String, String> instanceData = encodedData == null
                ? Map.of() : decodeData(encodedData);
        return Optional.of(new ItemInstance(
                definitionId, stack.getAmount(), instanceId, instanceData));
    }

    private Material resolveMaterial(NamespacedId materialId) {
        NamespacedKey key = NamespacedKey.fromString(materialId.toString());
        if (key == null) {
            throw new IllegalArgumentException("Invalid base material ID: " + materialId);
        }
        Material material = Registry.MATERIAL.get(key);
        if (material == null || material.isAir()) {
            throw new IllegalArgumentException("Unknown or invalid base material: " + materialId);
        }
        return material;
    }

    private String encodeData(Map<String, String> values) {
        if (values.size() > MAX_DATA_ENTRIES) {
            throw new IllegalArgumentException("Too many item instance data entries");
        }
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (DataOutputStream output = new DataOutputStream(bytes)) {
                output.writeInt(DATA_FORMAT_VERSION);
                output.writeInt(values.size());
                for (Map.Entry<String, String> entry : values.entrySet()) {
                    output.writeUTF(entry.getKey());
                    output.writeUTF(entry.getValue());
                }
            }
            String encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes.toByteArray());
            if (encoded.length() > MAX_ENCODED_DATA_LENGTH) {
                throw new IllegalArgumentException("Item instance data exceeds size limit");
            }
            return encoded;
        } catch (IOException failure) {
            throw new IllegalArgumentException("Could not encode item instance data", failure);
        }
    }

    private Map<String, String> decodeData(String encoded) {
        if (encoded.length() > MAX_ENCODED_DATA_LENGTH) {
            throw new IllegalArgumentException("Item instance data exceeds size limit");
        }
        try {
            byte[] bytes = Base64.getUrlDecoder().decode(encoded);
            if (bytes.length > MAX_ENCODED_DATA_LENGTH) {
                throw new IllegalArgumentException("Item instance data exceeds size limit");
            }
            try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(bytes))) {
                int version = input.readInt();
                if (version != DATA_FORMAT_VERSION) {
                    throw new IllegalArgumentException("Unsupported item instance data version: " + version);
                }
                int count = input.readInt();
                if (count < 0 || count > MAX_DATA_ENTRIES) {
                    throw new IllegalArgumentException("Invalid item instance data entry count");
                }
                Map<String, String> values = new TreeMap<>();
                for (int index = 0; index < count; index++) {
                    String key = input.readUTF();
                    String value = input.readUTF();
                    if (values.putIfAbsent(key, value) != null) {
                        throw new IllegalArgumentException("Duplicate item instance data key: " + key);
                    }
                }
                if (input.available() != 0) {
                    throw new IllegalArgumentException("Trailing bytes in item instance data");
                }
                return Map.copyOf(values);
            }
        } catch (IOException | IllegalArgumentException failure) {
            throw new IllegalArgumentException("Invalid item instance data", failure);
        }
    }
}
