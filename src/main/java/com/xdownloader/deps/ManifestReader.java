package com.xdownloader.deps;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

/** Reads dependency metadata without loading any class from the archive. */
public final class ManifestReader {
    private static final int MAX_DESCRIPTOR_BYTES = 64 * 1024;
    private static final int MAX_DEPENDENCIES = 100;

    private ManifestReader() {
    }

    public static PluginManifest read(Path jar) {
        if (jar == null) {
            return null;
        }
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            String text = descriptor(zip, "plugin.yml");
            if (text == null) {
                text = descriptor(zip, "paper-plugin.yml");
            }
            if (text == null) {
                return null;
            }
            YamlConfiguration yaml = new YamlConfiguration();
            yaml.load(new StringReader(text));
            String name = trim(yaml.getString("name"));
            if (name == null) {
                return null;
            }
            Set<String> required = new LinkedHashSet<>();
            Set<String> optional = new LinkedHashSet<>();
            addAll(required, yaml.getStringList("depend"));
            addAll(optional, yaml.getStringList("softdepend"));
            if (yaml.isList("dependencies.server")) {
                addPaperDependencies(required, optional, yaml.getMapList("dependencies.server"));
            }
            if (yaml.isList("dependencies.bootstrap")) {
                addPaperDependencies(required, optional, yaml.getMapList("dependencies.bootstrap"));
            }
            addPaperSections(required, optional, yaml.getConfigurationSection("dependencies.server"));
            addPaperSections(required, optional, yaml.getConfigurationSection("dependencies.bootstrap"));
            return new PluginManifest(name, trim(yaml.getString("version")),
                    List.copyOf(required), List.copyOf(optional));
        } catch (IOException | InvalidConfigurationException | RuntimeException failure) {
            return null;
        }
    }

    private static String descriptor(ZipFile zip, String name) throws IOException {
        ZipEntry entry = zip.getEntry(name);
        if (entry == null || entry.isDirectory() || entry.getSize() > MAX_DESCRIPTOR_BYTES) {
            return null;
        }
        try (InputStream stream = zip.getInputStream(entry)) {
            byte[] bytes = stream.readNBytes(MAX_DESCRIPTOR_BYTES + 1);
            if (bytes.length > MAX_DESCRIPTOR_BYTES) {
                return null;
            }
            return new String(bytes, StandardCharsets.UTF_8);
        }
    }

    private static void addPaperDependencies(Set<String> required, Set<String> optional, List<Map<?, ?>> rows) {
        for (Map<?, ?> row : rows) {
            Object rawName = row.get("name");
            if (!(rawName instanceof String name) || name.isBlank()) {
                continue;
            }
            Object rawRequired = row.get("required");
            boolean isRequired = rawRequired instanceof Boolean flag ? flag
                    : rawRequired instanceof String text && text.equalsIgnoreCase("true");
            add(required, optional, name, isRequired);
        }
    }

    /** Paper also allows a map keyed by plugin name instead of a list of rows. */
    private static void addPaperSections(Set<String> required, Set<String> optional, ConfigurationSection section) {
        if (section == null) {
            return;
        }
        for (String name : section.getKeys(false)) {
            boolean isRequired = section.getBoolean(name + ".required", true);
            add(required, optional, name, isRequired);
        }
    }

    private static void addAll(Set<String> target, List<String> values) {
        for (String value : values) {
            if (value != null && !value.isBlank() && target.size() < MAX_DEPENDENCIES) {
                target.add(value.trim());
            }
        }
    }

    private static void add(Set<String> required, Set<String> optional, String name, boolean isRequired) {
        if (required.size() + optional.size() >= MAX_DEPENDENCIES) {
            return;
        }
        String cleaned = name.trim();
        if (isRequired) {
            required.add(cleaned);
        } else {
            optional.add(cleaned);
        }
    }

    private static String trim(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
