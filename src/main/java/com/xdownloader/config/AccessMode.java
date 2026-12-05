package com.xdownloader.config;

import java.util.Locale;

public enum AccessMode {
    DEFAULT,
    SELECTED;

    public static AccessMode parse(String raw) {
        if (raw == null) {
            return DEFAULT;
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        for (AccessMode mode : values()) {
            if (mode.name().equals(normalized)) {
                return mode;
            }
        }
        return DEFAULT;
    }
}
