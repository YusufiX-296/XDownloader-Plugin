package com.xdownloader.config;

import java.util.List;
import java.util.Locale;

public enum Language {
    EN("en", "English"),
    TR("tr", "T\u00fcrk\u00e7e"),
    RU("ru", "\u0420\u0443\u0441\u0441\u043a\u0438\u0439"),
    ES("es", "Espa\u00f1ol"),
    DE("de", "Deutsch"),
    FR("fr", "Fran\u00e7ais"),
    PT("pt", "Portugu\u00eas");

    /** The order the setup screen offers them in. */
    public static final List<Language> MENU_ORDER = List.of(EN, RU, ES, DE, FR, PT, TR);

    private final String code;
    private final String nativeName;

    Language(String code, String nativeName) {
        this.code = code;
        this.nativeName = nativeName;
    }

    public String code() {
        return code;
    }

    public String nativeName() {
        return nativeName;
    }

    public static Language byCode(String code) {
        if (code == null) {
            return null;
        }
        String normalized = code.trim().toLowerCase(Locale.ROOT);
        for (Language language : values()) {
            if (language.code.equals(normalized)) {
                return language;
            }
        }
        return null;
    }
}
