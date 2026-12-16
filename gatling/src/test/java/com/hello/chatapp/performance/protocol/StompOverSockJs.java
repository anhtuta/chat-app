package com.hello.chatapp.performance.protocol;

/**
 * Builds STOMP frames as they travel over the SockJS WebSocket transport.
 *
 * <p>A STOMP frame is {@code COMMAND\nheader:value\n\nbody\0}. On the SockJS
 * transport the client sends each frame as a JSON array of strings, so
 * {@code ["CONNECT\n...\u0000"]}, and the server sends {@code o} (open),
 * {@code h} (heartbeat), {@code a[...]} (frames) and {@code c[...]} (close).
 *
 * <p>Header and body values may contain Gatling EL such as {@code #{groupId}};
 * escaping leaves it untouched.
 */
public final class StompOverSockJs {

    /** Matches the SockJS open frame. */
    public static final String SOCKJS_OPEN = "^o$";

    /** A STOMP heartbeat (a single EOL) in SockJS framing. */
    public static final String HEARTBEAT = "[\"\\n\"]";

    private StompOverSockJs() {
    }

    /**
     * Returns a regex matching a SockJS message whose first STOMP frame has the given command.
     */
    public static String inboundCommand(String command) {
        return "^a\\[\"" + command + "\\\\n";
    }

    /**
     * Returns the frame wrapped for the SockJS transport.
     *
     * @param headers {@code name:value} lines
     */
    public static String frame(String command, String body, String... headers) {
        StringBuilder frame = new StringBuilder(command).append('\n');
        for (String header : headers) {
            frame.append(header).append('\n');
        }
        frame.append('\n').append(body).append('\0');
        return "[\"" + jsonEscape(frame.toString()) + "\"]";
    }

    /**
     * Returns {@code value} escaped for use inside a JSON string literal: quotes, backslashes
     * and control characters are escaped; everything else, including Gatling EL, is kept.
     */
    private static String jsonEscape(String value) {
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
