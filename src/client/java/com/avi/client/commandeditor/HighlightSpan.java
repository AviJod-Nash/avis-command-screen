
package com.avi.client.commandeditor;

import java.util.Objects;

public record HighlightSpan(
        int startOffset,
        int endOffset,
        HighlightType type
) {

    public HighlightSpan {

        if (startOffset < 0) {
            throw new IllegalArgumentException(
                    "startOffset cannot be negative"
            );
        }

        if (endOffset < startOffset) {
            throw new IllegalArgumentException(
                    "endOffset cannot be before startOffset"
            );
        }

        Objects.requireNonNull(type, "type");
    }

}
