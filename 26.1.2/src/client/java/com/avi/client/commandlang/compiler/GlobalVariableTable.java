package com.avi.client.commandlang.compiler;

import com.avi.client.commandlang.diagnostics.SourcePosition;
import com.avi.client.commandlang.diagnostics.SyntaxError;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Assigns a stable scoreboard fake-player name to each ACS global variable.
 * The mapping depends only on the variable name, not declaration order.
 */
public final class GlobalVariableTable {

    private static final String HOLDER_PREFIX = "#acs_v";
    private static final int HASH_BYTES = 12;

    private final Map<String, String> variables = new LinkedHashMap<>();
    private final Map<String, String> reverseLookup = new LinkedHashMap<>();

    public void register(String name, SourcePosition position) {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(position, "position");

        if (variables.containsKey(name)) {
            throw new SyntaxError(
                    "error.acs.already_declared",
                    position, name
            );
        }

        String holder = createHolder(name);
        String existingName = reverseLookup.putIfAbsent(holder, name);

        if (existingName != null && !existingName.equals(name)) {
            throw new IllegalStateException(
                    "Scoreboard variable hash collision: "
                            + existingName + " and " + name
            );
        }

        variables.put(name, holder);
    }

    public boolean contains(String name) {
        return variables.containsKey(name);
    }

    public String getHolder(String name, SourcePosition position) {
        String holder = variables.get(name);

        if (holder == null) {
            throw new SyntaxError("error.acs.unknown_variable", position, name);
        }

        return holder;
    }

    public Map<String, String> snapshot() {
        return Collections.unmodifiableMap(
                new LinkedHashMap<>(variables)
        );
    }

    private String createHolder(String name) {
        return HOLDER_PREFIX + hash(name, HASH_BYTES);
    }

    private static String hash(String value, int bytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] result = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(result, 0, bytes);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }
}
