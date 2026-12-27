package com.avi.client.commandlang.compiler;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;

/**
 * Allocates temporary scoreboard fake-player names in a program-specific
 * namespace. Use a stable, unique programId for each command-block program.
 */
public final class TemporaryVariableAllocator {

    private final String prefix;
    private long counter;

    public TemporaryVariableAllocator(String programId) {
        Objects.requireNonNull(programId, "programId");

        if (programId.isBlank()) {
            throw new IllegalArgumentException("programId cannot be blank");
        }

        this.prefix = "#acs_t" + hash(programId) + "_";
        this.counter = 0;
    }

    public String next() {
        if (counter == Long.MAX_VALUE) {
            throw new IllegalStateException("Temporary variable limit reached");
        }

        return prefix + counter++;
    }

    private static String hash(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] result = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(result, 0, 8);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }
}
