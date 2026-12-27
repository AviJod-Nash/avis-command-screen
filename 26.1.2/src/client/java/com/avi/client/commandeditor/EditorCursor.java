package com.avi.client.commandeditor;

import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.MultilineTextField;
import net.minecraft.client.gui.components.Whence;

import java.lang.reflect.Field;

final class EditorCursor {

    private static final Field TEXT_FIELD = findTextField();

    private EditorCursor() {
    }

    static int get(MultiLineEditBox editor) {
        MultilineTextField field = textField(editor);
        return field == null ? editor.getValue().length() : field.cursor();
    }

    static void set(MultiLineEditBox editor, int position) {
        MultilineTextField field = textField(editor);

        if (field != null) {
            field.setSelecting(false);
            field.seekCursor(Whence.ABSOLUTE, position);
        }
    }

    static void replace(MultiLineEditBox editor, int start, int end, String text) {
        MultilineTextField field = textField(editor);

        if (field == null) {
            String value = editor.getValue();
            editor.setValue(value.substring(0, start) + text + value.substring(end));
            return;
        }

        field.setSelecting(false);
        field.seekCursor(Whence.ABSOLUTE, start);
        field.setSelecting(true);
        field.seekCursor(Whence.ABSOLUTE, end);
        field.insertText(text);
        field.setSelecting(false);
    }

    private static MultilineTextField textField(MultiLineEditBox editor) {
        if (TEXT_FIELD == null) {
            return null;
        }
        try {
            return (MultilineTextField) TEXT_FIELD.get(editor);
        } catch (IllegalAccessException exception) {
            return null;
        }
    }

    private static Field findTextField() {
        for (Field field : MultiLineEditBox.class.getDeclaredFields()) {
            if (field.getType() == MultilineTextField.class) {
                field.setAccessible(true);
                return field;
            }
        }
        return null;
    }
}