package com.xdownloader.util;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tolerant version comparison for version strings that come from five different
 * marketplaces. Numeric chunks decide; a release outranks its own pre-release.
 */
public final class Semver {
    private static final Pattern NUMBER = Pattern.compile("\\d{1,9}");
    private static final int MAX_CHUNKS = 6;

    private Semver() {
    }

    public static boolean isNewer(String candidate, String current) {
        if (candidate == null || candidate.isBlank()) {
            return false;
        }
        if (current == null || current.isBlank()) {
            return true;
        }
        return compare(candidate, current) > 0;
    }

    public static int compare(String left, String right) {
        String a = normalize(left);
        String b = normalize(right);
        List<Integer> numbersA = numbers(a);
        List<Integer> numbersB = numbers(b);
        int length = Math.max(numbersA.size(), numbersB.size());
        for (int index = 0; index < length; index++) {
            int valueA = index < numbersA.size() ? numbersA.get(index) : 0;
            int valueB = index < numbersB.size() ? numbersB.get(index) : 0;
            if (valueA != valueB) {
                return Integer.compare(valueA, valueB);
            }
        }
        boolean preA = hasLetters(a);
        boolean preB = hasLetters(b);
        if (preA != preB) {
            return preA ? -1 : 1;
        }
        return a.compareTo(b);
    }

    private static String normalize(String value) {
        String trimmed = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        while (trimmed.startsWith("v") && trimmed.length() > 1 && Character.isDigit(trimmed.charAt(1))) {
            trimmed = trimmed.substring(1);
        }
        return trimmed;
    }

    private static List<Integer> numbers(String value) {
        List<Integer> result = new ArrayList<>();
        Matcher matcher = NUMBER.matcher(value);
        while (matcher.find() && result.size() < MAX_CHUNKS) {
            result.add(Integer.parseInt(matcher.group()));
        }
        return result;
    }

    private static boolean hasLetters(String value) {
        for (int index = 0; index < value.length(); index++) {
            if (Character.isLetter(value.charAt(index))) {
                return true;
            }
        }
        return false;
    }
}
