package com.avi.client.commandeditor;

import com.mojang.brigadier.suggestion.Suggestion;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;

import java.util.Set;
import java.util.TreeSet;

public final class ScoreboardObjectives {
    private static volatile Set<String> names = Set.of();

    private ScoreboardObjectives() {
    }

    public static Set<String> get() {
        return names;
    }

    public static void refresh(Runnable whenDone) {
        names = Set.of();
        Minecraft minecraft = Minecraft.getInstance();
        ClientPacketListener connection = minecraft.getConnection();
        if (connection == null) {
            return;
        }
        var parsed = connection.getCommands()
                .parse("scoreboard players set @p ", connection.getSuggestionsProvider());
        connection.getCommands().getCompletionSuggestions(parsed).thenAccept(result -> {
            Set<String> found = new TreeSet<>();
            for (Suggestion suggestion : result.getList()) {
                if (!suggestion.getText().equals("acs_vars")) {
                    found.add(suggestion.getText());
                }
            }
            names = Set.copyOf(found);
            minecraft.execute(whenDone);
        });
    }
}
