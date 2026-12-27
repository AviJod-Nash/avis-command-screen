package com.avi.client;

import com.avi.client.commandlang.diagnostics.LocalizedException;
import com.avi.client.commandlang.diagnostics.SyntaxError;
import net.minecraft.network.chat.Component;

public final class Messages {
    private Messages() {
    }

    public static Component describe(Throwable error) {
        if (error instanceof SyntaxError syntax) {
            return Component.translatable("error.avis-command-screen.at",
                    Component.translatable(syntax.key(), syntax.args()),
                    syntax.getPosition().line(),
                    syntax.getPosition().column());
        }
        if (error instanceof LocalizedException localized) {
            return Component.translatable(localized.key(), localized.args());
        }
        return Component.literal(String.valueOf(error.getMessage()));
    }
}
