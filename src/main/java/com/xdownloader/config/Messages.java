package com.xdownloader.config;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Localised strings loaded from {@code lang/<code>.yml}.
 *
 * <p>Falls back to English per key, then to a neutral notice, so a missing
 * translation never prints a raw key. Until a language is chosen every prompt
 * goes out in Turkish and English through {@link #dual(String, Object...)}.
 */
public final class Messages {
    private final EnumMap<Language, Map<String, String>> bundles;
    private volatile Language active;

    private Messages(EnumMap<Language, Map<String, String>> bundles, Language active) {
        this.bundles = bundles;
        this.active = active;
    }

    public static Messages load(JavaPlugin plugin, Language active) {
        EnumMap<Language, Map<String, String>> bundles = new EnumMap<>(Language.class);
        for (Language language : Language.values()) {
            bundles.put(language, read(plugin, language));
        }
        return new Messages(bundles, active);
    }

    private static Map<String, String> read(JavaPlugin plugin, Language language) {
        String resource = "lang/" + language.code() + ".yml";
        try (InputStream stream = plugin.getResource(resource)) {
            if (stream == null) {
                plugin.getLogger().warning("Missing language resource " + resource);
                return Collections.emptyMap();
            }
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(stream, StandardCharsets.UTF_8));
            Map<String, String> values = new LinkedHashMap<>();
            // Bukkit nests dotted YAML keys while loading, so flatten leaves back
            // to the exact lookup keys used by every screen.
            for (Map.Entry<String, Object> entry : yaml.getValues(true).entrySet()) {
                if (entry.getValue() instanceof String value) {
                    values.put(entry.getKey(), value);
                }
            }
            return values;
        } catch (Exception failure) {
            plugin.getLogger().warning("Could not load " + resource + ": " + failure.getMessage());
            return Collections.emptyMap();
        }
    }

    public void setActive(Language language) {
        this.active = language;
    }

    public Language active() {
        return active;
    }

    public boolean selected() {
        return active != null;
    }

    public String get(String key, Object... placeholders) {
        Language language = active == null ? Language.EN : active;
        return lookup(language, key, placeholders);
    }

    public String get(Language language, String key, Object... placeholders) {
        return lookup(language, key, placeholders);
    }

    /** Turkish then English, used until setup stores a language. */
    public String dual(String key, Object... placeholders) {
        if (active != null) {
            return lookup(active, key, placeholders);
        }
        return lookup(Language.TR, key, placeholders) + "\n" + lookup(Language.EN, key, placeholders);
    }

    private String lookup(Language language, String key, Object... placeholders) {
        String value = bundles.getOrDefault(language, Collections.emptyMap()).get(key);
        if (value == null) {
            value = bundles.getOrDefault(Language.EN, Collections.emptyMap()).get(key);
        }
        if (value == null) {
            return "Message unavailable.";
        }
        String result = value;
        for (int index = 0; index + 1 < placeholders.length; index += 2) {
            result = result.replace("{" + placeholders[index] + "}", String.valueOf(placeholders[index + 1]));
        }
        return result;
    }
}
