package com.dack.screentranslate.common.utils;

import java.util.Locale;
import java.util.regex.Pattern;

public final class ValidationUtils {

    private static final Pattern HEX_COLOR_PATTERN = Pattern.compile("^#[0-9A-Fa-f]{6}$");

    private ValidationUtils() {
    }

    public static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    public static String normalizeNullable(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public static boolean isValidHexColor(String colorCode) {
        if (colorCode == null) {
            return false;
        }
        return HEX_COLOR_PATTERN.matcher(colorCode.trim()).matches();
    }

    public static String normalizeHexColor(String colorCode) {
        return colorCode.trim().toUpperCase(Locale.ROOT);
    }
}
