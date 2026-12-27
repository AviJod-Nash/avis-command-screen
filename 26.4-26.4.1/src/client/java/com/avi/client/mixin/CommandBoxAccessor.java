package com.avi.client.mixin;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.client.multiplayer.ClientSuggestionContext;
import net.minecraft.commands.CommandBox;
import net.minecraft.commands.ParseContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(CommandBox.class)
public interface CommandBoxAccessor {

    @Accessor("dispatcher")
    CommandDispatcher<ClientSuggestionContext> acs$getDispatcher();

    @Invoker("runWithParseContext")
    static <T> T acs$runWithParseContext(
            ScopedValue.CallableOp<T, RuntimeException> action,
            ParseContext context
    ) {
        throw new AssertionError("mixin");
    }
}
