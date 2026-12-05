package com.xdownloader.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * Surgical config.yml writer.
 *
 * <p>Bukkit's YAML saver drops comments. This path edits only the target scalar
 * and leaves every other line, including comments, untouched.
 */
public final class ConfigFile {
    private ConfigFile() {
    }

    /** Reads a scalar without touching the live Bukkit configuration object. */
    public static String getString(Path file, String dottedKey) throws IOException {
        if (file == null || !Files.isRegularFile(file)) {
            return "";
        }
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(file.toFile());
        } catch (InvalidConfigurationException failure) {
            throw new IOException("config-invalid: " + failure.getMessage(), failure);
        }
        Object value = yaml.get(dottedKey);
        return value == null ? "" : String.valueOf(value);
    }

    public static void setString(Path file, String dottedKey, String value) throws IOException {
        if (file == null || dottedKey == null || dottedKey.isBlank()) {
            throw new IOException("invalid-config-key");
        }
        String[] parts = dottedKey.split("\\.");
        List<String> lines = new ArrayList<>(Files.readAllLines(file, StandardCharsets.UTF_8));
        int parentIndent = -1;
        int searchFrom = 0;
        int leafLine = -1;
        int leafIndent = 0;
        for (int part = 0; part < parts.length; part++) {
            String segment = parts[part];
            int foundLine = -1;
            int foundIndent = 0;
            for (int index = searchFrom; index < lines.size(); index++) {
                String raw = lines.get(index);
                String trimmed = raw.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                    continue;
                }
                int indent = indentOf(raw);
                if (indent <= parentIndent) {
                    break;
                }
                if (isKey(trimmed, segment)) {
                    foundLine = index;
                    foundIndent = indent;
                    break;
                }
            }
            if (foundLine < 0) {
                if (part == parts.length - 1 && parentIndent >= 0) {
                    leafLine = -1;
                    leafIndent = parentIndent + 2;
                    searchFrom = insertionPoint(lines, searchFrom, parentIndent);
                    break;
                }
                throw new IOException("config-key-not-found: " + dottedKey);
            }
            parentIndent = foundIndent;
            searchFrom = foundLine + 1;
            if (part == parts.length - 1) {
                leafLine = foundLine;
                leafIndent = foundIndent;
            }
        }
        String replacement = " ".repeat(Math.max(0, leafIndent)) + parts[parts.length - 1] + ": "
                + quote(value);
        if (leafLine >= 0) {
            lines.set(leafLine, replacement);
        } else {
            if (searchFrom < 0 || searchFrom > lines.size()) {
                searchFrom = lines.size();
            }
            lines.add(searchFrom, replacement);
        }
        writeAtomic(file, lines);
    }

    private static int insertionPoint(List<String> lines, int start, int parentIndent) {
        int index = start;
        while (index < lines.size()) {
            String raw = lines.get(index);
            if (raw.trim().isEmpty() || raw.trim().startsWith("#")) {
                index++;
                continue;
            }
            if (indentOf(raw) <= parentIndent) {
                break;
            }
            index++;
        }
        return index;
    }

    private static boolean isKey(String trimmed, String segment) {
        if (!trimmed.startsWith(segment + ":")) {
            return false;
        }
        return trimmed.length() == segment.length() + 1
                || Character.isWhitespace(trimmed.charAt(segment.length() + 1));
    }

    private static int indentOf(String raw) {
        int count = 0;
        while (count < raw.length() && raw.charAt(count) == ' ') {
            count++;
        }
        return count;
    }

    private static String quote(String value) {
        String safe = value == null ? "" : value;
        return "\"" + safe.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private static void writeAtomic(Path file, List<String> lines) throws IOException {
        Path parent = file.toAbsolutePath().getParent();
        if (parent == null) {
            throw new IOException("config-has-no-parent");
        }
        Path temp = parent.resolve(file.getFileName().toString() + ".tmp");
        Files.writeString(temp, String.join(System.lineSeparator(), lines) + System.lineSeparator(),
                StandardCharsets.UTF_8);
        try {
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException fallback) {
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** True when a dotted key exists in the file; used for validation tests. */
    public static boolean contains(Path file, String dottedKey) {
        try {
            String text = Files.readString(file, StandardCharsets.UTF_8);
            return text.toLowerCase(Locale.ROOT).contains(dottedKey.toLowerCase(Locale.ROOT));
        } catch (IOException failure) {
            return false;
        }
    }
}
