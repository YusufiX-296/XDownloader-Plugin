package com.xdownloader.util;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Reads a downloaded archive before it is allowed into the plugin folder.
 *
 * <p>Checks the ZIP local-file header, opens the central directory and requires a
 * Bukkit descriptor. Nothing from the archive is loaded, extracted or executed.
 */
public final class JarInspector {
    private static final int MAX_DESCRIPTOR_BYTES = 64 * 1024;
    private static final Pattern NAME = Pattern.compile("(?m)^name:\\s*['\"]?([^'\"\\r\\n#]+)");
    private static final Pattern VERSION = Pattern.compile("(?m)^version:\\s*['\"]?([^'\"\\r\\n#]+)");

    private JarInspector() {
    }

    public record Result(boolean valid, String pluginName, String pluginVersion, long size, String reason) {
        public static Result invalid(String reason) {
            return new Result(false, null, null, 0L, reason);
        }
    }

    public static Result inspect(Path archive) {
        if (archive == null || !Files.isRegularFile(archive)) {
            return Result.invalid("missing-file");
        }
        try {
            long size = Files.size(archive);
            if (size <= 0L) {
                return Result.invalid("empty-file");
            }
            if (size < 4L || !hasZipHeader(archive)) {
                return Result.invalid("bad-zip-header");
            }
            try (ZipFile zip = new ZipFile(archive.toFile())) {
                ZipEntry descriptor = zip.getEntry("plugin.yml");
                if (descriptor == null) {
                    descriptor = zip.getEntry("paper-plugin.yml");
                }
                if (descriptor == null) {
                    return new Result(false, null, null, size, "no-plugin-descriptor");
                }
                String text = readDescriptor(zip, descriptor);
                if (text == null) {
                    return new Result(false, null, null, size, "unreadable-descriptor");
                }
                return new Result(true, match(NAME, text), match(VERSION, text), size, null);
            }
        } catch (IOException failure) {
            return Result.invalid("corrupt-archive");
        }
    }

    private static boolean hasZipHeader(Path archive) throws IOException {
        byte[] header = new byte[4];
        try (InputStream input = Files.newInputStream(archive)) {
            int read = input.read(header);
            if (read < 4) {
                return false;
            }
        }
        return header[0] == 'P' && header[1] == 'K'
                && ((header[2] == 3 && header[3] == 4) || (header[2] == 5 && header[3] == 6)
                        || (header[2] == 7 && header[3] == 8));
    }

    private static String readDescriptor(ZipFile zip, ZipEntry entry) {
        if (entry.getSize() > MAX_DESCRIPTOR_BYTES) {
            return null;
        }
        try (InputStream input = zip.getInputStream(entry)) {
            byte[] buffer = new byte[8192];
            StringBuilder builder = new StringBuilder();
            int total = 0;
            int count;
            while ((count = input.read(buffer)) != -1) {
                total += count;
                if (total > MAX_DESCRIPTOR_BYTES) {
                    return null;
                }
                builder.append(new String(buffer, 0, count, StandardCharsets.UTF_8));
            }
            return builder.toString();
        } catch (IOException failure) {
            return null;
        }
    }

    private static String match(Pattern pattern, String text) {
        Matcher matcher = pattern.matcher(text);
        if (!matcher.find()) {
            return null;
        }
        String value = matcher.group(1).trim();
        return value.isEmpty() ? null : value;
    }
}
