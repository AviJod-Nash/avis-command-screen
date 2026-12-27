package com.avi.client.commandlang.diagnostics;

public class LocalizedException extends RuntimeException {
    private final String key;
    private final transient Object[] args;

    public LocalizedException(String key, Object... args) {
        super(args.length == 0 ? key : key + " " + java.util.Arrays.toString(args));
        this.key = key;
        this.args = args;
    }

    public String key() {
        return key;
    }

    public Object[] args() {
        return args.clone();
    }
}
