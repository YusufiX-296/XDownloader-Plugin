package com.xdownloader.util;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

public final class UrlCodec {
    private UrlCodec() {
    }

    public static String query(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    public static String segment(String value) {
        return query(value).replace("+", "%20");
    }
}
