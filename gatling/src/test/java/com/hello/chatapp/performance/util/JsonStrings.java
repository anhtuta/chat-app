package com.hello.chatapp.performance.util;

/**
 * Escaping for values written into hand-built JSON request bodies and frames.
 */
public final class JsonStrings {

    private JsonStrings() {
    }

    /**
     * Returns {@code value} escaped for use inside a JSON string literal: quotes, backslashes
     * and control characters are escaped; everything else, including Gatling EL, is kept.
     */
    public static String escape(String value) {
        StringBuilder escaped = new StringBuilder(value.length() + 16);
        for (char c : value.toCharArray()) {
            switch (c) {
                case '"' -> escaped.append("\\\"");
                case '\\' -> escaped.append("\\\\");
                case '\n' -> escaped.append("\\n");
                case '\r' -> escaped.append("\\r");
                case '\t' -> escaped.append("\\t");
                default -> {
                    if (c < 0x20) {
                        escaped.append(String.format("\\u%04x", (int) c));
                    } else {
                        escaped.append(c);
                    }
                }
            }
        }
        return escaped.toString();
    }
}
