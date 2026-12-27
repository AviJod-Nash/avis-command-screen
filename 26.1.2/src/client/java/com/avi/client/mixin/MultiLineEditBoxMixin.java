package com.avi.client.mixin;

import com.avi.client.commandeditor.HighlightSpan;
import com.avi.client.commandeditor.HighlightType;
import com.avi.client.commandeditor.HighlightableText;
import com.avi.client.commandeditor.EditorTheme;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.MultilineTextField;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;

import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(MultiLineEditBox.class)
public abstract class MultiLineEditBoxMixin implements HighlightableText {

    @Shadow
    @Final
    private MultilineTextField textField;

    @Unique
    private List<HighlightSpan> acs$highlightSpans = List.of();

    @Unique
    private int acs$renderSearchOffset;

    // HIGHLIGHT API

    @Override
    @Unique
    public void acs$setHighlightSpans(List<HighlightSpan> spans) {

        acs$highlightSpans = spans == null
                ? List.of()
                : List.copyOf(spans);
    }

    // RENDER RESET

    @Inject(
            method = "extractContents(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V",
            at = @At("HEAD")
    )
    private void acs$beginRender(
            GuiGraphicsExtractor graphics,
            int mouseX,
            int mouseY,
            float partialTick,
            CallbackInfo ci
    ) {

        acs$renderSearchOffset = 0;
    }

    // TEXT REDIRECTION

    @Redirect(
            method = "extractContents(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;text(Lnet/minecraft/client/gui/Font;Ljava/lang/String;IIIZ)V"
            )
    )
    private void acs$redirectText(
            GuiGraphicsExtractor graphics,
            Font font,
            String text,
            int x,
            int y,
            int originalColor,
            boolean shadow
    ) {

        if (text == null || text.isEmpty()) {
            return;
        }

        String source = textField.value();

        /*
         * Находим исходное положение отображаемого фрагмента
         * в полном тексте редактора.
         */
        int startOffset = source.indexOf(
                text,
                acs$renderSearchOffset
        );

        /*
         * Если совпадение не найдено, не пытаемся
         * применять подсветку к неправильному диапазону.
         */
        if (startOffset < 0) {

            graphics.text(
                    font,
                    text,
                    x,
                    y,
                    originalColor,
                    shadow
            );

            return;
        }

        int endOffset = startOffset + text.length();

        acs$renderSearchOffset = endOffset;

        // Нет токенов — обычная отрисовка.
        if (acs$highlightSpans.isEmpty()) {

            graphics.text(
                    font,
                    text,
                    x,
                    y,
                    originalColor,
                    shadow
            );

            return;
        }

        acs$drawHighlightedText(
                graphics,
                font,
                source,
                startOffset,
                endOffset,
                x,
                y,
                originalColor,
                shadow
        );
    }

    // HIGHLIGHT DRAWING

    @Unique
    private void acs$drawHighlightedText(
            GuiGraphicsExtractor graphics,
            Font font,
            String source,
            int startOffset,
            int endOffset,
            int x,
            int y,
            int defaultColor,
            boolean shadow
    ) {

        int currentOffset = startOffset;
        int currentX = x;

        for (HighlightSpan span : acs$highlightSpans) {

            // Токен расположен до текущего фрагмента.
            if (span.endOffset() <= currentOffset) {
                continue;
            }

            // Токен расположен после текущего фрагмента.
            if (span.startOffset() >= endOffset) {
                break;
            }

            int tokenStart = Math.max(
                    currentOffset,
                    span.startOffset()
            );

            int tokenEnd = Math.min(
                    endOffset,
                    span.endOffset()
            );

            // TEXT BEFORE TOKEN

            if (tokenStart > currentOffset) {

                String part = source.substring(
                        currentOffset,
                        tokenStart
                );

                graphics.text(
                        font,
                        part,
                        currentX,
                        y,
                        defaultColor,
                        shadow
                );

                currentX += font.width(part);

                currentOffset = tokenStart;
            }

            // TOKEN

            if (tokenEnd > currentOffset) {

                String part = source.substring(
                        currentOffset,
                        tokenEnd
                );

                int color = EditorTheme.syntaxColor(span.type());

                graphics.text(
                        font,
                        part,
                        currentX,
                        y,
                        color,
                        shadow
                );

                currentX += font.width(part);

                currentOffset = tokenEnd;
            }
        }

        // TEXT AFTER LAST TOKEN

        if (currentOffset < endOffset) {

            String part = source.substring(
                    currentOffset,
                    endOffset
            );

            graphics.text(
                    font,
                    part,
                    currentX,
                    y,
                    defaultColor,
                    shadow
            );
        }
    }
}