package com.xdownloader.http;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Minimal, dependency-free JSON reader.
 *
 * <p>Deliberately small: the plugin ships no third-party libraries so a marketplace
 * review sees exactly the code that runs. Numbers stay integral when they have no
 * fraction or exponent so project ids do not lose precision.
 */
public final class Json {
    private static final int MAX_DEPTH = 64;
    private static final int MAX_INPUT = 8 * 1024 * 1024;

    private Json() {
    }

    public static Object parse(String text) {
        if (text == null) {
            throw new JsonException("Empty document");
        }
        if (text.length() > MAX_INPUT) {
            throw new JsonException("Document exceeds the JSON size limit");
        }
        return new Parser(text).parseDocument();
    }

    public static Map<String, Object> object(Object value) {
        if (value instanceof Map<?, ?> map) {
            @SuppressWarnings("unchecked")
            Map<String, Object> typed = (Map<String, Object>) map;
            return typed;
        }
        return Collections.emptyMap();
    }

    public static List<Object> array(Object value) {
        if (value instanceof List<?> list) {
            @SuppressWarnings("unchecked")
            List<Object> typed = (List<Object>) list;
            return typed;
        }
        return Collections.emptyList();
    }

    public static Map<String, Object> objectField(Map<String, Object> source, String key) {
        return object(source.get(key));
    }

    public static List<Object> arrayField(Map<String, Object> source, String key) {
        return array(source.get(key));
    }

    public static String string(Map<String, Object> source, String key) {
        Object value = source.get(key);
        return value instanceof String text ? text : null;
    }

    public static String string(Map<String, Object> source, String key, String fallback) {
        String value = string(source, key);
        return value == null ? fallback : value;
    }

    public static long longValue(Map<String, Object> source, String key, long fallback) {
        Object value = source.get(key);
        return value instanceof Number number ? number.longValue() : fallback;
    }

    public static double doubleValue(Map<String, Object> source, String key, double fallback) {
        Object value = source.get(key);
        return value instanceof Number number ? number.doubleValue() : fallback;
    }

    public static boolean bool(Map<String, Object> source, String key, boolean fallback) {
        Object value = source.get(key);
        return value instanceof Boolean flag ? flag : fallback;
    }

    public static List<String> stringList(Map<String, Object> source, String key) {
        List<String> result = new ArrayList<>();
        for (Object element : arrayField(source, key)) {
            if (element instanceof String text) {
                result.add(text);
            }
        }
        return result;
    }

    private static final class Parser {
        private final String text;
        private int pos;
        private int depth;

        private Parser(String text) {
            this.text = text;
        }

        private Object parseDocument() {
            Object value = value();
            skipWhitespace();
            if (pos != text.length()) {
                throw error("Trailing content after document");
            }
            return value;
        }

        private Object value() {
            skipWhitespace();
            if (pos >= text.length()) {
                throw error("Unexpected end of document");
            }
            char current = text.charAt(pos);
            if (current == '{') {
                return object();
            }
            if (current == '[') {
                return array();
            }
            if (current == '"') {
                return string();
            }
            if (current == 't') {
                expect("true");
                return Boolean.TRUE;
            }
            if (current == 'f') {
                expect("false");
                return Boolean.FALSE;
            }
            if (current == 'n') {
                expect("null");
                return null;
            }
            if (current == '-' || (current >= '0' && current <= '9')) {
                return number();
            }
            throw error("Unexpected character");
        }

        private Map<String, Object> object() {
            enter();
            pos++;
            Map<String, Object> result = new LinkedHashMap<>();
            skipWhitespace();
            if (peek('}')) {
                pos++;
                depth--;
                return result;
            }
            while (true) {
                skipWhitespace();
                if (!peek('"')) {
                    throw error("Expected an object key");
                }
                String key = string();
                skipWhitespace();
                if (!peek(':')) {
                    throw error("Expected ':' after object key");
                }
                pos++;
                result.put(key, value());
                skipWhitespace();
                if (peek(',')) {
                    pos++;
                    continue;
                }
                if (peek('}')) {
                    pos++;
                    break;
                }
                throw error("Expected ',' or '}' in object");
            }
            depth--;
            return result;
        }

        private List<Object> array() {
            enter();
            pos++;
            List<Object> result = new ArrayList<>();
            skipWhitespace();
            if (peek(']')) {
                pos++;
                depth--;
                return result;
            }
            while (true) {
                result.add(value());
                skipWhitespace();
                if (peek(',')) {
                    pos++;
                    continue;
                }
                if (peek(']')) {
                    pos++;
                    break;
                }
                throw error("Expected ',' or ']' in array");
            }
            depth--;
            return result;
        }

        private String string() {
            pos++;
            StringBuilder builder = new StringBuilder();
            while (pos < text.length()) {
                char current = text.charAt(pos++);
                if (current == '"') {
                    return builder.toString();
                }
                if (current != '\\') {
                    builder.append(current);
                    continue;
                }
                if (pos >= text.length()) {
                    throw error("Truncated escape sequence");
                }
                char escaped = text.charAt(pos++);
                switch (escaped) {
                    case '"':
                        builder.append('"');
                        break;
                    case '\\':
                        builder.append('\\');
                        break;
                    case '/':
                        builder.append('/');
                        break;
                    case 'b':
                        builder.append('\b');
                        break;
                    case 'f':
                        builder.append('\f');
                        break;
                    case 'n':
                        builder.append('\n');
                        break;
                    case 'r':
                        builder.append('\r');
                        break;
                    case 't':
                        builder.append('\t');
                        break;
                    case 'u':
                        builder.append(unicodeEscape());
                        break;
                    default:
                        throw error("Invalid escape sequence");
                }
            }
            throw error("Unterminated string");
        }

        private char unicodeEscape() {
            if (pos + 4 > text.length()) {
                throw error("Truncated unicode escape");
            }
            int codePoint = 0;
            for (int index = 0; index < 4; index++) {
                int digit = Character.digit(text.charAt(pos + index), 16);
                if (digit < 0) {
                    throw error("Invalid unicode escape");
                }
                codePoint = codePoint * 16 + digit;
            }
            pos += 4;
            return (char) codePoint;
        }

        private Object number() {
            int start = pos;
            if (peek('-')) {
                pos++;
            }
            while (pos < text.length() && Character.isDigit(text.charAt(pos))) {
                pos++;
            }
            boolean floating = false;
            if (pos < text.length() && text.charAt(pos) == '.') {
                floating = true;
                pos++;
                while (pos < text.length() && Character.isDigit(text.charAt(pos))) {
                    pos++;
                }
            }
            if (pos < text.length() && (text.charAt(pos) == 'e' || text.charAt(pos) == 'E')) {
                floating = true;
                pos++;
                if (pos < text.length() && (text.charAt(pos) == '+' || text.charAt(pos) == '-')) {
                    pos++;
                }
                while (pos < text.length() && Character.isDigit(text.charAt(pos))) {
                    pos++;
                }
            }
            String token = text.substring(start, pos);
            if (!floating) {
                try {
                    return Long.parseLong(token);
                } catch (NumberFormatException ignored) {
                    // Fall through: values beyond long range become doubles.
                }
            }
            try {
                return Double.parseDouble(token);
            } catch (NumberFormatException failure) {
                throw error("Invalid number");
            }
        }

        private void enter() {
            if (++depth > MAX_DEPTH) {
                throw error("Document nests deeper than the limit");
            }
        }

        private void expect(String literal) {
            if (!text.startsWith(literal, pos)) {
                throw error("Invalid literal");
            }
            pos += literal.length();
        }

        private boolean peek(char expected) {
            return pos < text.length() && text.charAt(pos) == expected;
        }

        private void skipWhitespace() {
            while (pos < text.length()) {
                char current = text.charAt(pos);
                if (current != ' ' && current != '\t' && current != '\n' && current != '\r') {
                    return;
                }
                pos++;
            }
        }

        private JsonException error(String message) {
            return new JsonException(message + " at offset " + pos);
        }
    }
}
