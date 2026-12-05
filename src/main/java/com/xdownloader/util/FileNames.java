package com.xdownloader.util;

import java.util.Locale;
import java.util.Set;

public final class FileNames {
    private static final int MAX_LENGTH = 96;
    private static final Set<String> RESERVED = Set.of("con", "prn", "aux", "nul", "com1", "com2", "com3",
            "com4", "com5", "com6", "com7", "com8", "com9", "lpt1", "lpt2", "lpt3", "lpt4", "lpt5",
            "lpt6", "lpt7", "lpt8", "lpt9");

    private FileNames() {
    }

    /** Keeps a remote-supplied name inside the target folder and inside filesystem limits. */
    public static String sanitize(String raw, String fallback) {
        String value = raw == null ? "" : raw.trim();
        value = value.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_");
        value = value.replaceAll("\\s+", " ");
        while (value.startsWith(".")) {
            value = value.substring(1);
        }
        value = value.trim();
        if (value.isEmpty()) {
            value = fallback;
        }
        if (value.length() > MAX_LENGTH) {
            value = value.substring(0, MAX_LENGTH);
        }
        String stem = value.toLowerCase(Locale.ROOT);
        int dot = stem.indexOf('.');
        if (dot < 0) {
            dot = stem.length();
        }
        if (RESERVED.contains(stem.substring(0, dot))) {
            value = value + "_";
        }
        return value;
    }

    public static String jarName(String preferred, String slug, String version) {
        String base = sanitize(preferred, "");
        if (base.isEmpty()) {
            base = sanitize(slug, "plugin");
        }
        if (!base.toLowerCase(Locale.ROOT).endsWith(".jar")) {
            base = base + (version == null || version.isBlank() ? "" : "-" + sanitize(version, "version")) + ".jar";
        }
        return base;
    }
}
