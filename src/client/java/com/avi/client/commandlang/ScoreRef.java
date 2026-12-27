package com.avi.client.commandlang;

public record ScoreRef(String objective, String holder) {
    public static final String DEFAULT_HOLDER = "@p";

    public static String encode(String objective, String holder) {
        return ":" + objective + " " + holder;
    }

    public static boolean isEncoded(String name) {
        return name.startsWith(":");
    }

    public static ScoreRef decode(String name) {
        int space = name.indexOf(' ');
        return new ScoreRef(name.substring(1, space), name.substring(space + 1));
    }
}
