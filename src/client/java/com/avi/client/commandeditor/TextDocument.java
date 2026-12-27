package com.avi.client.commandeditor;

public final class TextDocument {

    private final StringBuilder content = new StringBuilder();

    public TextDocument() {
    }

    public TextDocument(String text) {
        content.append(text == null ? "" : text);
    }

    // CONTENT

    public String getText() {
        return content.toString();
    }

    public int length() {
        return content.length();
    }

    public void setText(String text) {

        String value = text == null ? "" : text;

        if (content.toString().equals(value)) {
            return;
        }

        content.setLength(0);
        content.append(value);

    }

    // EDITING

    // LINES

    public int getLineCount() {

        int count = 1;

        for (int i = 0; i < content.length(); i++) {

            char c = content.charAt(i);

            if (c == '\r') {

                count++;

                if (i + 1 < content.length()
                        && content.charAt(i + 1) == '\n') {
                    i++;
                }

            } else if (c == '\n') {

                count++;
            }
        }

        return count;
    }

    public int getLineStartOffset(int lineIndex) {

        if (lineIndex < 0 || lineIndex >= getLineCount()) {
            throw new IndexOutOfBoundsException(
                    "Invalid line index: " + lineIndex
            );
        }

        if (lineIndex == 0) {
            return 0;
        }

        int currentLine = 0;

        for (int i = 0; i < content.length(); i++) {

            char c = content.charAt(i);

            if (c == '\r') {

                if (content.length() > i + 1
                        && content.charAt(i + 1) == '\n') {
                    i++;
                }

                currentLine++;

                if (currentLine == lineIndex) {
                    return i + 1;
                }

            } else if (c == '\n') {

                currentLine++;

                if (currentLine == lineIndex) {
                    return i + 1;
                }
            }
        }

        return content.length();
    }

    public int getLineEndOffset(int lineIndex) {

        int start = getLineStartOffset(lineIndex);

        int end = start;

        while (end < content.length()) {

            char c = content.charAt(end);

            if (c == '\n' || c == '\r') {
                break;
            }

            end++;
        }

        return end;
    }

    public String getLineText(int lineIndex) {

        int start = getLineStartOffset(lineIndex);
        int end = getLineEndOffset(lineIndex);

        return content.substring(start, end);
    }

    // POSITIONS
    public Position getPosition(int offset) {

        checkOffset(offset);

        int currentLine = 0;
        int lineStart = 0;

        for (int i = 0; i < offset; i++) {

            char c = content.charAt(i);

            if (c == '\r') {

                if (i + 1 < content.length()
                        && content.charAt(i + 1) == '\n') {

                    if (i + 1 >= offset) {
                        break;
                    }

                    i++;
                }

                currentLine++;
                lineStart = i + 1;

            } else if (c == '\n') {

                currentLine++;
                lineStart = i + 1;
            }
        }

        return new Position(
                currentLine,
                offset - lineStart
        );
    }

    // VALIDATION

    private void checkOffset(int offset) {
        int maximum = content.length();

        if (offset < 0 || offset > maximum) {
            throw new IndexOutOfBoundsException(
                    "Invalid offset: " + offset
            );
        }
    }

    // POSITION RECORD

    public record Position(
            int line,
            int column
    ) {
    }
}