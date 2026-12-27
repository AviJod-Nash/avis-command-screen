package com.avi.client.commandeditor;

import com.avi.client.Messages;
import java.util.Locale;
import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public final class CommandEditorScreen extends Screen {

    private static final int OUTER_MARGIN = 20;
    private static final int FOOTER_HEIGHT = 48;
    private static final int EDITOR_PADDING = 16;

    private static final int DIALOG_WIDTH = 370;
    private static final int DIALOG_HEIGHT = 60;

    private static final int AUTOCOMPLETE_MAX_ITEMS = 6;
    private static final int AUTOCOMPLETE_ITEM_HEIGHT = 14;
    private static final int AUTOCOMPLETE_WIDTH = 160;
    private static final int SCROLLBAR_WIDTH = 4;
    private static final int SCROLLBAR_MIN_THUMB = 8;

    private static final int GEAR_SIZE = 18;
    private static final int OPTION_WIDTH = 40;
    private static final int OPTION_HEIGHT = 16;

    private static final int SETTINGS_WIDTH = 200;
    private static final int SETTINGS_ROWS = 5;

    private static final HighlightType[] COLOR_TYPES = {
            HighlightType.DEFAULT, HighlightType.DIRECTIVE, HighlightType.KEYWORD,
            HighlightType.FUNCTION, HighlightType.VARIABLE, HighlightType.STRING,
            HighlightType.NUMBER, HighlightType.BOOLEAN, HighlightType.COMMAND,
            HighlightType.SELECTOR, HighlightType.NBT_KEY, HighlightType.OPERATOR,
            HighlightType.PUNCTUATION, HighlightType.COMMENT, HighlightType.ERROR
    };

    private static final String[] COLOR_SAMPLES = {
            "text", "@impulse", "while", "track()", "score",
            "\"Hello\"", "128", "true", "say", "@a",
            "Items:", "+ - =", "{ [ ] }", "// note", "$?"
    };

    private static final int KEY_BACKSPACE = GLFW.GLFW_KEY_BACKSPACE;
    private static final int KEY_KEYPAD_ENTER = GLFW.GLFW_KEY_KP_ENTER;
    private static final int KEY_KEYPAD_0 = GLFW.GLFW_KEY_KP_0;
    private static final int KEY_KEYPAD_9 = GLFW.GLFW_KEY_KP_9;

    private static final String[] GEAR_ICON = {
            "...###...",
            ".#.###.#.",
            ".#######.",
            "###...###",
            "###...###",
            "###...###",
            ".#######.",
            ".#.###.#.",
            "...###..."
    };

    // GLFW key codes.
    private static final int KEY_TAB = GLFW.GLFW_KEY_TAB;
    private static final int KEY_ENTER = GLFW.GLFW_KEY_ENTER;
    private static final int KEY_SPACE = GLFW.GLFW_KEY_SPACE;
    private static final int KEY_DOWN = GLFW.GLFW_KEY_DOWN;
    private static final int KEY_UP = GLFW.GLFW_KEY_UP;

    private final TextDocument document;

    private final SyntaxHighlighter syntaxHighlighter =
            new SyntaxHighlighter();

    private final AutoCompleter autoCompleter =
            new AutoCompleter();

    private final EditorMode mode;
    private final EditorApplyHandler applyHandler;

    private MultiLineEditBox editor;

    private Button saveExitButton;
    private Button exitButton;
    private Button cancelButton;

    private int panelX;
    private int panelY;
    private int panelWidth;
    private int panelHeight;

    private int editorX;
    private int editorY;
    private int editorWidth;
    private int editorHeight;

    private String savedText;

    private boolean exitDialogOpen;
    private boolean applyFailed;
    private boolean suppressCompletion;

    private AutoCompleter.CompletionResult completion =
            AutoCompleter.CompletionResult.EMPTY;

    private int selectedCompletionIndex;

    private int completionScroll;
    private String lastClickedSuggestion;
    private boolean draggingScrollbar;
    private double scrollbarGrabOffset;

    private boolean settingsOpen;
    private Button gearButton;

    private int colorTypeIndex;
    private int activeChannel = -1;
    private String channelInput = "";
    private boolean replaceInput;

    private final List<Button> fileButtons = new ArrayList<>();
    private Component statusMessage = Component.empty();

    private long completionRequestId;

    // CONSTRUCTORS

    public CommandEditorScreen(
            TextDocument document,
            EditorMode mode,
            EditorApplyHandler applyHandler
    ) {
        super(Component.empty());

        this.document = Objects.requireNonNull(document);
        this.mode = Objects.requireNonNull(mode);
        this.applyHandler = applyHandler;

        EditorDocumentStore.loadSettings();
    }

    // OPEN

    public static void open(
            TextDocument document,
            EditorMode mode,
            EditorApplyHandler applyHandler
    ) {
        Minecraft.getInstance().setScreen(
                new CommandEditorScreen(document, mode, applyHandler)
        );
    }

    // INITIALIZATION

    @Override
    protected void init() {
        ScoreboardObjectives.refresh(() -> {
            if (editor != null && !exitDialogOpen) {
                updateCompletion(false);
            }
        });
        calculateLayout();
        closeCompletion();

        createEditor(document.getText());
        createFileButtons();

        if (exitDialogOpen) {
            editor.active = false;
            createExitDialogButtons();
        }
    }

    private void calculateLayout() {
        panelX = OUTER_MARGIN;
        panelY = OUTER_MARGIN;

        panelWidth = Math.max(
                200,
                width - OUTER_MARGIN * 2
        );

        panelHeight = Math.max(
                120,
                height - OUTER_MARGIN * 2
        );

        editorX = panelX + EDITOR_PADDING;
        editorY = panelY + EDITOR_PADDING;

        editorWidth = Math.max(
                100,
                panelWidth - EDITOR_PADDING * 2
        );

        editorHeight = Math.max(
                50,
                panelHeight - FOOTER_HEIGHT - EDITOR_PADDING * 2
        );
    }

    // EDITOR

    private void createEditor(String initialText) {
        EditorTheme.Palette theme = EditorTheme.current();

        editor = MultiLineEditBox.builder()
                .setX(editorX)
                .setY(editorY)
                .setPlaceholder(Component.empty())
                .setTextColor(EditorTheme.syntaxColor(HighlightType.DEFAULT))
                .setCursorColor(theme.cursor())
                .setTextShadow(false)
                .setShowBackground(false)
                .setShowDecorations(false)
                .build(
                        font,
                        editorWidth,
                        editorHeight,
                        Component.empty()
                );

        editor.setValue(initialText);

        highlight(initialText);

        editor.setValueListener(this::onEditorTextChanged);

        addRenderableWidget(editor);

        if (!exitDialogOpen) {
            setInitialFocus(editor);
        }
    }

    private void onEditorTextChanged(String newText) {
        document.setText(newText);

        applyFailed = false;
        highlight(newText);

        if (suppressCompletion) {
            closeCompletion();
        } else {
            updateCompletion(false);
        }
    }

    private void highlight(String text) {
        if ((Object) editor instanceof HighlightableText highlightable) {
            highlightable.acs$setHighlightSpans(
                    syntaxHighlighter.highlight(text)
            );
        }
    }

    // AUTOCOMPLETE

    private void updateCompletion(boolean force) {
        if (exitDialogOpen || editor == null) {
            closeCompletion();
            return;
        }

        String source = getEditorText();
        int cursor = EditorCursor.get(editor);

        long requestId = ++completionRequestId;

        AutoCompleter.CompletionResult acsResult =
                autoCompleter.complete(source, cursor, force);

        completion = acsResult;
        selectedCompletionIndex = 0;
        completionScroll = 0;

        autoCompleter.completeMinecraftAsync(source, cursor)
                .thenAccept(minecraftResult -> {
                    Minecraft minecraft = Minecraft.getInstance();

                    minecraft.execute(() -> {
                        if (requestId != completionRequestId
                                || exitDialogOpen
                                || editor == null) {
                            return;
                        }

                        if (!getEditorText().equals(source)
                                || EditorCursor.get(editor) != cursor) {
                            return;
                        }

                        if (minecraftResult == null
                                || minecraftResult.isEmpty()) {
                            return;
                        }

                        completion = mergeCompletions(
                                acsResult,
                                minecraftResult
                        );

                        selectedCompletionIndex = 0;
                        completionScroll = 0;
                    });
                })
                .exceptionally(exception -> {
                    return null;
                });
    }

    private AutoCompleter.CompletionResult mergeCompletions(
            AutoCompleter.CompletionResult acsResult,
            AutoCompleter.CompletionResult minecraftResult
    ) {
        if (acsResult == null || acsResult.isEmpty()) {
            return minecraftResult;
        }

        if (minecraftResult == null || minecraftResult.isEmpty()) {
            return acsResult;
        }

        if (acsResult.replaceStart() != minecraftResult.replaceStart()
                || acsResult.replaceEnd() != minecraftResult.replaceEnd()) {
            return minecraftResult;
        }

        Set<String> merged = new LinkedHashSet<>();

        merged.addAll(acsResult.suggestions());
        merged.addAll(minecraftResult.suggestions());

        return new AutoCompleter.CompletionResult(
                acsResult.replaceStart(),
                acsResult.replaceEnd(),
                List.copyOf(merged)
        );
    }

    private void closeCompletion() {
        completionRequestId++;

        completion = AutoCompleter.CompletionResult.EMPTY;
        selectedCompletionIndex = 0;
        completionScroll = 0;
        lastClickedSuggestion = null;
        draggingScrollbar = false;
    }

    private boolean isCompletionOpen() {
        if (completion.isEmpty() || editor == null) {
            return false;
        }

        if (EditorCursor.get(editor) != completion.replaceEnd()) {
            closeCompletion();
            return false;
        }

        return !exitDialogOpen;
    }

    private void acceptCompletion() {
        if (!isCompletionOpen()) {
            return;
        }

        AutoCompleter.CompletionResult accepted = completion;

        if (selectedCompletionIndex < 0
                || selectedCompletionIndex >= accepted.suggestions().size()) {
            selectedCompletionIndex = 0;
        }

        String suggestion =
                accepted.suggestions().get(selectedCompletionIndex);

        suppressCompletion = true;

        try {
            EditorCursor.replace(
                    editor,
                    accepted.replaceStart(),
                    accepted.replaceEnd(),
                    suggestion
            );

            document.setText(editor.getValue());
            highlight(editor.getValue());
        } finally {
            suppressCompletion = false;
        }

        closeCompletion();
    }

    // IMPORT / EXPORT

    private void createFileButtons() {
        fileButtons.clear();

        int x = panelX + EDITOR_PADDING;
        int y = panelY + panelHeight - 24;

        addFileButton(x, y, 56, Component.translatable("screen.avis-command-screen.import"),
                () -> FileDialogs.open(this::importFile));

        addFileButton(x + 60, y, 56, Component.literal("> .acs"),
                () -> FileDialogs.save(
                        "acs",
                        path -> exportFile(path, false)
                ));

        addFileButton(x + 120, y, 90, Component.literal("> .mcfunction"),
                () -> FileDialogs.save(
                        "mcfunction",
                        path -> exportFile(path, true)
                ));

        gearButton = new ThemedDialogButton(
                panelX + panelWidth - EDITOR_PADDING - GEAR_SIZE,
                y,
                GEAR_SIZE,
                GEAR_SIZE,
                Component.empty(),
                this::toggleSettings
        );

        gearButton.active = !exitDialogOpen;

        fileButtons.add(gearButton);
        addRenderableWidget(gearButton);
    }

    private void addFileButton(
            int x,
            int y,
            int w,
            Component label,
            Runnable action
    ) {
        Button button = new ThemedDialogButton(
                x,
                y,
                w,
                18,
                label,
                action
        );

        button.active = !exitDialogOpen;

        fileButtons.add(button);
        addRenderableWidget(button);
    }

    private void importFile(Path path) {
        suppressCompletion = true;

        try {
            String text = EditorDocumentStore.read(path);

            if (path.getFileName().toString()
                    .toLowerCase(Locale.ROOT)
                    .endsWith(".mcfunction")) {
                text = McFunctionConverter.toAcs(text);
            }

            document.setText(text);
            editor.setValue(text);

            highlight(text);
            closeCompletion();

            statusMessage = Component.translatable("screen.avis-command-screen.imported");
        } catch (IOException | RuntimeException exception) {
            statusMessage = Component.translatable("screen.avis-command-screen.import_failed", Messages.describe(exception));
        } finally {
            suppressCompletion = false;
        }
    }

    private void exportFile(Path path, boolean asFunction) {
        try {
            String text = getEditorText();

            EditorDocumentStore.write(
                    path,
                    asFunction
                            ? McFunctionConverter.fromAcs(text, ScoreboardObjectives.get(),
                            (key, args) -> Component.translatable(key, args).getString())
                            : text
            );

            statusMessage = Component.translatable("screen.avis-command-screen.exported", String.valueOf(path.getFileName()));
        } catch (IOException | RuntimeException exception) {
            statusMessage = Component.translatable("screen.avis-command-screen.export_failed", Messages.describe(exception));
        }
    }

    // KEYBOARD

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (exitDialogOpen) {
            if (event.isEscape()) {
                closeExitDialog();
                return true;
            }

            return super.keyPressed(event);
        }

        if (settingsOpen && activeChannel >= 0 && !event.hasControlDown()) {
            typeChannel(event);
            return true;
        }

        if (settingsOpen && event.isEscape()) {
            closeSettings();
            return true;
        }

        if (isCompletionOpen()) {
            int count = completion.suggestions().size();

            if (event.isEscape()) {
                closeCompletion();
                return true;
            }

            if (event.key() == KEY_DOWN) {
                selectedCompletionIndex =
                        (selectedCompletionIndex + 1) % count;

                scrollToSelected();
                return true;
            }

            if (event.key() == KEY_UP) {
                selectedCompletionIndex =
                        (selectedCompletionIndex - 1 + count) % count;

                scrollToSelected();
                return true;
            }

            if (event.key() == KEY_TAB
                    || event.key() == KEY_ENTER) {
                acceptCompletion();
                return true;
            }
        }

        if (event.isEscape()) {
            showExitDialog();
            return true;
        }

        if (event.hasControlDown()
                && event.key() == KEY_SPACE) {
            updateCompletion(true);
            return true;
        }

        if (event.hasControlDown()
                && event.key() == GLFW.GLFW_KEY_S) {
            saveCurrentDocument();
            return true;
        }

        if (event.hasControlDown()
                && event.key() == GLFW.GLFW_KEY_W) {
            exitWithoutSaving();
            return true;
        }

        return super.keyPressed(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (settingsOpen && activeChannel >= 0) {
            return true;
        }

        return super.charTyped(event);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public void onClose() {
        showExitDialog();
    }

    // MOUSE

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (exitDialogOpen
                || event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
            return super.mouseClicked(event, doubleClick);
        }

        double x = event.x();
        double y = event.y();

        if (gearButton.isMouseOver(x, y)) {
            gearButton.playDownSound(Minecraft.getInstance().getSoundManager());
            toggleSettings();
            return true;
        }

        if (settingsOpen) {
            if (settingsBounds().contains(x, y)) {
                clickSettings(x, y);
                return true;
            }

            closeSettings();
        }

        if (isCompletionOpen()) {
            Rect popup = popupBounds();

            if (popup.contains(x, y)) {
                clickCompletion(popup, x, y, doubleClick);
                return true;
            }
        }

        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (draggingScrollbar && isCompletionOpen()) {
            dragScrollbar(popupBounds(), event.y());
            return true;
        }

        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (draggingScrollbar) {
            draggingScrollbar = false;
            return true;
        }

        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        if (!exitDialogOpen) {
            if (settingsOpen && settingsBounds().contains(x, y)) {
                return true;
            }

            if (isCompletionOpen() && popupBounds().contains(x, y)) {
                setCompletionScroll(
                        completionScroll - (int) Math.signum(scrollY)
                );
                return true;
            }
        }

        return super.mouseScrolled(x, y, scrollX, scrollY);
    }

    private void clickCompletion(
            Rect popup,
            double x,
            double y,
            boolean doubleClick
    ) {
        if (maxCompletionScroll() > 0
                && x >= popup.right() - SCROLLBAR_WIDTH - 2) {
            int thumbY = thumbY(popup);

            scrollbarGrabOffset = y >= thumbY && y < thumbY + thumbHeight()
                    ? y - thumbY
                    : thumbHeight() / 2.0;

            draggingScrollbar = true;
            lastClickedSuggestion = null;
            dragScrollbar(popup, y);
            return;
        }

        double relativeY = y - popup.y() - 2;

        if (relativeY < 0
                || relativeY >= visibleCompletions() * AUTOCOMPLETE_ITEM_HEIGHT) {
            return;
        }

        int index = completionScroll
                + (int) relativeY / AUTOCOMPLETE_ITEM_HEIGHT;

        String suggestion = completion.suggestions().get(index);
        boolean sameItem = suggestion.equals(lastClickedSuggestion);

        selectedCompletionIndex = index;
        lastClickedSuggestion = suggestion;

        if (doubleClick && sameItem) {
            acceptCompletion();
        }
    }

    // COMPLETION SCROLL

    private int visibleCompletions() {
        return Math.min(completion.suggestions().size(), AUTOCOMPLETE_MAX_ITEMS);
    }

    private int maxCompletionScroll() {
        return completion.suggestions().size() - visibleCompletions();
    }

    private void setCompletionScroll(int value) {
        completionScroll = Math.max(0, Math.min(value, maxCompletionScroll()));
    }

    private void scrollToSelected() {
        if (selectedCompletionIndex < completionScroll) {
            setCompletionScroll(selectedCompletionIndex);
        } else if (selectedCompletionIndex >= completionScroll + visibleCompletions()) {
            setCompletionScroll(selectedCompletionIndex - visibleCompletions() + 1);
        }
    }

    private int thumbHeight() {
        int track = visibleCompletions() * AUTOCOMPLETE_ITEM_HEIGHT;

        return Math.max(
                SCROLLBAR_MIN_THUMB,
                track * visibleCompletions() / completion.suggestions().size()
        );
    }

    private int thumbY(Rect popup) {
        int travel = visibleCompletions() * AUTOCOMPLETE_ITEM_HEIGHT - thumbHeight();

        return popup.y() + 2
                + travel * completionScroll / Math.max(1, maxCompletionScroll());
    }

    private void dragScrollbar(Rect popup, double mouseY) {
        int travel = visibleCompletions() * AUTOCOMPLETE_ITEM_HEIGHT - thumbHeight();

        if (travel <= 0) {
            return;
        }

        double progress = (mouseY - scrollbarGrabOffset - popup.y() - 2) / travel;

        setCompletionScroll((int) Math.round(progress * maxCompletionScroll()));
    }

    // SETTINGS

    private void toggleSettings() {
        if (settingsOpen) {
            closeSettings();
            return;
        }

        settingsOpen = true;
        closeCompletion();
    }

    private void closeSettings() {
        settingsOpen = false;
        activeChannel = -1;
    }

    private Rect settingsBounds() {
        int boxHeight = SETTINGS_ROWS * (OPTION_HEIGHT + 4) + 8;

        return new Rect(
                panelX + panelWidth - EDITOR_PADDING - SETTINGS_WIDTH,
                gearButton.getY() - boxHeight - 4,
                SETTINGS_WIDTH,
                boxHeight
        );
    }

    private int rowY(int row) {
        return settingsBounds().y() + 6 + row * (OPTION_HEIGHT + 4);
    }

    private Rect themeBounds(int column) {
        return new Rect(
                settingsBounds().right() - 6 - (2 - column) * OPTION_WIDTH - (1 - column) * 4,
                rowY(0),
                OPTION_WIDTH,
                OPTION_HEIGHT
        );
    }

    private Rect arrowBounds(int side) {
        return new Rect(
                settingsBounds().right() - (side == 0 ? 106 : 22),
                rowY(1),
                16,
                OPTION_HEIGHT
        );
    }

    private Rect channelBounds(int channel) {
        return new Rect(
                settingsBounds().x() + 16 + channel * 58,
                rowY(2),
                36,
                OPTION_HEIGHT
        );
    }

    private Rect resetBounds() {
        return new Rect(
                settingsBounds().right() - 50,
                rowY(3),
                44,
                OPTION_HEIGHT
        );
    }

    private Rect replaceBounds() {
        return new Rect(settingsBounds().right() - 50, rowY(4), 44, OPTION_HEIGHT);
    }

    private void clickSettings(double x, double y) {
        activeChannel = -1;

        if (themeBounds(0).contains(x, y)) {
            applyTheme(EditorTheme.Mode.DARK);
        } else if (themeBounds(1).contains(x, y)) {
            applyTheme(EditorTheme.Mode.LIGHT);
        } else if (arrowBounds(0).contains(x, y)) {
            colorTypeIndex = Math.floorMod(colorTypeIndex - 1, COLOR_TYPES.length);
        } else if (arrowBounds(1).contains(x, y)) {
            colorTypeIndex = Math.floorMod(colorTypeIndex + 1, COLOR_TYPES.length);
        } else if (replaceBounds().contains(x, y)) {
            EditorDocumentStore.setReplaceVanillaScreen(
                    !EditorDocumentStore.isReplaceVanillaScreen());
            persistSettings();
        } else if (resetBounds().contains(x, y)) {
            applyColor(null);
        } else {
            for (int channel = 0; channel < 3; channel++) {
                if (channelBounds(channel).contains(x, y)) {
                    selectChannel(channel);
                }
            }
        }
    }

    private int channelValue(int channel) {
        int color = EditorTheme.syntaxColor(COLOR_TYPES[colorTypeIndex]);

        return (color >> (16 - channel * 8)) & 0xFF;
    }

    private void selectChannel(int channel) {
        activeChannel = channel;
        channelInput = String.valueOf(channelValue(channel));
        replaceInput = true;
    }

    private void typeChannel(KeyEvent event) {
        int key = event.key();
        int digit = -1;

        if (key >= '0' && key <= '9') {
            digit = key - '0';
        } else if (key >= KEY_KEYPAD_0 && key <= KEY_KEYPAD_9) {
            digit = key - KEY_KEYPAD_0;
        }

        if (digit >= 0) {
            String next = (replaceInput ? "" : channelInput) + digit;

            if (next.length() > 3) {
                return;
            }

            int value = Math.min(255, Integer.parseInt(next));

            channelInput = String.valueOf(value);
            replaceInput = false;
            applyChannel(value);
        } else if (key == KEY_BACKSPACE) {
            channelInput = replaceInput || channelInput.isEmpty()
                    ? ""
                    : channelInput.substring(0, channelInput.length() - 1);
            replaceInput = false;
            applyChannel(channelInput.isEmpty() ? 0 : Integer.parseInt(channelInput));
        } else if (key == KEY_TAB) {
            selectChannel((activeChannel + 1) % 3);
        } else if (key == KEY_ENTER
                || key == KEY_KEYPAD_ENTER
                || event.isEscape()) {
            activeChannel = -1;
        }
    }

    private void applyChannel(int value) {
        int shift = 16 - activeChannel * 8;
        int color = EditorTheme.syntaxColor(COLOR_TYPES[colorTypeIndex]);

        applyColor((color & ~(0xFF << shift)) | (value << shift));
    }

    private void applyColor(Integer color) {
        HighlightType type = COLOR_TYPES[colorTypeIndex];

        EditorTheme.setCustomColor(EditorTheme.getMode(), type, color);

        if (type == HighlightType.DEFAULT) {
            refreshTheme();
        } else {
            highlight(editor.getValue());
        }

        persistSettings();
    }

    private void applyTheme(EditorTheme.Mode mode) {
        if (mode == EditorTheme.getMode()) {
            return;
        }

        EditorTheme.setMode(mode);
        refreshTheme();
        persistSettings();
    }

    private void persistSettings() {
        try {
            EditorDocumentStore.saveSettings();
        } catch (IOException exception) {
            statusMessage = Component.translatable("screen.avis-command-screen.save_failed", Messages.describe(exception));
        }
    }

    private void drawSettings(
            GuiGraphicsExtractor graphics,
            EditorTheme.Palette theme
    ) {
        Rect box = settingsBounds();

        graphics.fill(box.x(), box.y(), box.right(), box.bottom(), theme.border());
        graphics.fill(
                box.x() + 1, box.y() + 1,
                box.right() - 1, box.bottom() - 1,
                theme.header()
        );

        int textOffset = (OPTION_HEIGHT - font.lineHeight) / 2 + 1;

        drawLabel(graphics, Component.translatable("screen.avis-command-screen.theme").getString(), box.x() + 6, rowY(0) + textOffset, theme.text());
        drawOption(graphics, theme, themeBounds(0), Component.translatable("screen.avis-command-screen.dark").getString(), EditorTheme.isDark());
        drawOption(graphics, theme, themeBounds(1), Component.translatable("screen.avis-command-screen.light").getString(), !EditorTheme.isDark());

        drawLabel(graphics, Component.translatable("screen.avis-command-screen.highlight").getString(), box.x() + 6, rowY(1) + textOffset, theme.text());
        drawOption(graphics, theme, arrowBounds(0), "<", false);
        drawOption(graphics, theme, arrowBounds(1), ">", false);

        String name = Component.translatable("color.avis-command-screen."
                + COLOR_TYPES[colorTypeIndex].name().toLowerCase(Locale.ROOT)).getString();
        int center = (arrowBounds(0).right() + arrowBounds(1).x()) / 2;

        drawLabel(graphics, name, center - font.width(name) / 2, rowY(1) + textOffset, theme.text());

        for (int channel = 0; channel < 3; channel++) {
            Rect field = channelBounds(channel);
            boolean active = channel == activeChannel;
            String value = active ? channelInput : String.valueOf(channelValue(channel));

            drawLabel(graphics, "RGB".substring(channel, channel + 1),
                    field.x() - 10, field.y() + textOffset, theme.text());

            graphics.fill(field.x(), field.y(), field.right(), field.bottom(),
                    active ? theme.accent() : theme.border());
            graphics.fill(field.x() + 1, field.y() + 1,
                    field.right() - 1, field.bottom() - 1, theme.panel());

            drawLabel(graphics, active ? value + "_" : value,
                    field.x() + 4, field.y() + textOffset, theme.text());
        }

        graphics.fill(box.x() + 6, rowY(3),
                resetBounds().x() - 4, rowY(3) + OPTION_HEIGHT, theme.panel());

        drawLabel(graphics, COLOR_SAMPLES[colorTypeIndex],
                box.x() + 10, rowY(3) + textOffset,
                EditorTheme.syntaxColor(COLOR_TYPES[colorTypeIndex]));

        drawOption(graphics, theme, resetBounds(), Component.translatable("screen.avis-command-screen.reset").getString(), false);

        boolean replace = EditorDocumentStore.isReplaceVanillaScreen();
        drawLabel(graphics, Component.translatable("screen.avis-command-screen.replace").getString(), box.x() + 6, rowY(4) + textOffset, theme.text());
        drawOption(graphics, theme, replaceBounds(),
                (replace ? Component.translatable("screen.avis-command-screen.on") : Component.translatable("screen.avis-command-screen.off")).getString(), replace);
    }

    private void drawLabel(
            GuiGraphicsExtractor graphics,
            String text,
            int x,
            int y,
            int color
    ) {
        graphics.text(font, Component.literal(text), x, y, color);
    }

    private void drawOption(
            GuiGraphicsExtractor graphics,
            EditorTheme.Palette theme,
            Rect option,
            String value,
            boolean active
    ) {
        graphics.fill(
                option.x(), option.y(), option.right(), option.bottom(),
                active ? theme.accent() : theme.panel()
        );

        drawLabel(
                graphics,
                value,
                option.x() + (option.width() - font.width(value)) / 2,
                option.y() + (OPTION_HEIGHT - font.lineHeight) / 2 + 1,
                active ? theme.background() : theme.text()
        );
    }

    // SAVE

    private boolean saveCurrentDocument() {
        String currentText = getEditorText();

        document.setText(currentText);

        try {
            EditorDocumentStore.save(currentText, mode);

            savedText = currentText;
            statusMessage = Component.translatable("screen.avis-command-screen.saved");

            return true;
        } catch (IOException exception) {
            statusMessage = Component.translatable("screen.avis-command-screen.save_failed", Messages.describe(exception));

            return false;
        }
    }

    // EXIT DIALOG

    private void showExitDialog() {
        if (exitDialogOpen) {
            return;
        }

        exitDialogOpen = true;
        closeSettings();
        closeCompletion();

        if (editor != null) {
            editor.setFocused(false);
            editor.active = false;
        }

        clearFocus();

        fileButtons.forEach(button -> button.active = false);

        createExitDialogButtons();
    }

    private void createExitDialogButtons() {
        removeExitDialogButtons();

        int dialogX = (width - DIALOG_WIDTH) / 2;
        int dialogY = (height - DIALOG_HEIGHT) / 2;

        int buttonY = dialogY + 16;

        saveExitButton = new ThemedDialogButton(
                dialogX + 10,
                buttonY,
                110,
                28,
                Component.translatable("screen.avis-command-screen.save_exit"),
                this::saveAndExit
        );

        exitButton = new ThemedDialogButton(
                dialogX + 130,
                buttonY,
                110,
                28,
                Component.translatable("screen.avis-command-screen.exit"),
                this::exitWithoutSaving
        );

        cancelButton = new ThemedDialogButton(
                dialogX + 250,
                buttonY,
                110,
                28,
                Component.translatable("screen.avis-command-screen.cancel"),
                this::closeExitDialog
        );

        addRenderableWidget(saveExitButton);
        addRenderableWidget(exitButton);
        addRenderableWidget(cancelButton);

        setInitialFocus(saveExitButton);
    }

    private void removeExitDialogButtons() {
        if (saveExitButton != null) {
            removeWidget(saveExitButton);
            saveExitButton = null;
        }

        if (exitButton != null) {
            removeWidget(exitButton);
            exitButton = null;
        }

        if (cancelButton != null) {
            removeWidget(cancelButton);
            cancelButton = null;
        }
    }

    private void closeExitDialog() {
        exitDialogOpen = false;

        removeExitDialogButtons();

        fileButtons.forEach(button -> button.active = true);

        if (editor != null) {
            editor.active = true;
            setInitialFocus(editor);
        }
    }

    // EXIT ACTIONS

    private void saveAndExit() {
        if (!saveCurrentDocument()) {
            closeExitDialog();
            return;
        }

        if (!applySavedVersion()) {
            applyFailed = true;
            closeExitDialog();
            return;
        }

        closeEditor();
    }

    private void exitWithoutSaving() {
        if (!applyFailed && !applySavedVersion()) {
            applyFailed = true;
            closeExitDialog();
            return;
        }

        closeEditor();
    }

    private boolean applySavedVersion() {
        if (mode == EditorMode.STANDALONE) {
            return true;
        }

        if (savedText == null) {
            return true;
        }

        if (applyHandler == null) {
            statusMessage = Component.translatable("screen.avis-command-screen.no_handler");
            return false;
        }

        try {
            boolean success = applyHandler.apply(savedText);

            if (!success) {
                statusMessage = Component.translatable("screen.avis-command-screen.not_compiled");
                return false;
            }

            statusMessage = Component.translatable("screen.avis-command-screen.applied");
            return true;
        } catch (RuntimeException exception) {
            statusMessage = Component.translatable("screen.avis-command-screen.apply_error", Messages.describe(exception));

            return false;
        }
    }

    private void closeEditor() {
        exitDialogOpen = false;

        removeExitDialogButtons();

        super.onClose();
    }

    // THEME REFRESH

    private void refreshTheme() {
        if (editor == null) {
            return;
        }

        String currentText = editor.getValue();
        int cursor = EditorCursor.get(editor);
        double scroll = editor.scrollAmount();

        closeCompletion();

        editor.setFocused(false);

        removeWidget(editor);

        createEditor(currentText);

        EditorCursor.set(editor, cursor);
        editor.setScrollAmount(scroll);

        editor.active = !exitDialogOpen;
    }

    // BACKGROUND

    @Override
    public void extractBackground(
            GuiGraphicsExtractor graphics,
            int mouseX,
            int mouseY,
            float partialTick
    ) {
        EditorTheme.Palette theme = EditorTheme.current();

        graphics.fill(
                0,
                0,
                width,
                height,
                theme.background()
        );
    }

    // RENDER

    @Override
    public void extractRenderState(
            GuiGraphicsExtractor graphics,
            int mouseX,
            int mouseY,
            float partialTick
    ) {
        EditorTheme.Palette theme = EditorTheme.current();

        drawPanel(graphics, theme);
        drawFooter(graphics, theme);

        super.extractRenderState(
                graphics,
                mouseX,
                mouseY,
                partialTick
        );

        if (isCompletionOpen()) {
            drawCompletionPopup(graphics, theme);
        }

        if (settingsOpen) {
            drawSettings(graphics, theme);
        }

        if (exitDialogOpen) {
            drawExitDialogBackground(graphics);

            if (saveExitButton != null) {
                saveExitButton.extractRenderState(
                        graphics, mouseX, mouseY, partialTick
                );
            }

            if (exitButton != null) {
                exitButton.extractRenderState(
                        graphics, mouseX, mouseY, partialTick
                );
            }

            if (cancelButton != null) {
                cancelButton.extractRenderState(
                        graphics, mouseX, mouseY, partialTick
                );
            }
        }
    }

    // AUTOCOMPLETE POPUP

    private Rect popupBounds() {
        int popupHeight =
                visibleCompletions() * AUTOCOMPLETE_ITEM_HEIGHT + 4;

        int offset = Math.min(
                completion.replaceStart(),
                document.length()
        );

        TextDocument.Position position =
                document.getPosition(offset);

        String linePrefix = document
                .getLineText(position.line())
                .substring(0, position.column());

        int rawX = editorX + 4 + font.width(linePrefix);
        int rawY = editorY + 6
                + (position.line() + 1) * font.lineHeight
                - (int) editor.scrollAmount();

        int popupX = Math.max(
                editorX,
                Math.min(
                        rawX,
                        editorX + editorWidth - AUTOCOMPLETE_WIDTH
                )
        );

        int popupY = Math.max(
                editorY,
                Math.min(
                        rawY,
                        editorY + editorHeight - popupHeight
                )
        );

        return new Rect(popupX, popupY, AUTOCOMPLETE_WIDTH, popupHeight);
    }

    private void drawCompletionPopup(
            GuiGraphicsExtractor graphics,
            EditorTheme.Palette theme
    ) {
        List<String> items = completion.suggestions();

        int visible = visibleCompletions();
        Rect popup = popupBounds();

        int popupX = popup.x();
        int popupY = popup.y();
        int right = popup.right();
        int bottom = popup.bottom();

        boolean scrollable = maxCompletionScroll() > 0;
        int itemRight = scrollable ? right - SCROLLBAR_WIDTH - 2 : right - 1;

        graphics.fill(
                popupX,
                popupY,
                right,
                bottom,
                theme.border()
        );

        graphics.fill(
                popupX + 1,
                popupY + 1,
                right - 1,
                bottom - 1,
                theme.header()
        );

        for (int i = 0; i < visible; i++) {
            int itemIndex = completionScroll + i;

            int itemY = popupY + 2
                    + i * AUTOCOMPLETE_ITEM_HEIGHT;

            boolean selected =
                    itemIndex == selectedCompletionIndex;

            if (selected) {
                graphics.fill(
                        popupX + 1,
                        itemY,
                        itemRight,
                        itemY + AUTOCOMPLETE_ITEM_HEIGHT,
                        theme.accent()
                );
            }

            graphics.text(
                    font,
                    Component.literal(items.get(itemIndex)),
                    popupX + 6,
                    itemY + (AUTOCOMPLETE_ITEM_HEIGHT - font.lineHeight) / 2,
                    selected ? theme.background() : theme.text()
            );
        }

        if (scrollable) {
            int barX = right - SCROLLBAR_WIDTH - 1;

            graphics.fill(
                    barX, popupY + 2,
                    barX + SCROLLBAR_WIDTH, bottom - 2,
                    theme.border()
            );

            graphics.fill(
                    barX, thumbY(popup),
                    barX + SCROLLBAR_WIDTH, thumbY(popup) + thumbHeight(),
                    draggingScrollbar ? theme.accent() : theme.mutedText()
            );
        }
    }

    // PANEL

    private void drawPanel(
            GuiGraphicsExtractor graphics,
            EditorTheme.Palette theme
    ) {
        int right = panelX + panelWidth;
        int bottom = panelY + panelHeight;

        graphics.fill(
                panelX,
                panelY,
                right,
                bottom,
                theme.panel()
        );

        graphics.fill(
                panelX,
                panelY,
                right,
                panelY + 1,
                theme.border()
        );

        graphics.fill(
                panelX,
                bottom - 1,
                right,
                bottom,
                theme.border()
        );

        graphics.fill(
                panelX,
                panelY,
                panelX + 1,
                bottom,
                theme.border()
        );

        graphics.fill(
                right - 1,
                panelY,
                right,
                bottom,
                theme.border()
        );

        int footerY = bottom - FOOTER_HEIGHT;

        graphics.fill(
                panelX,
                footerY,
                right,
                footerY + 1,
                theme.border()
        );
    }

    // FOOTER

    private void drawFooter(
            GuiGraphicsExtractor graphics,
            EditorTheme.Palette theme
    ) {
        int bottom = panelY + panelHeight;
        int footerY = bottom - FOOTER_HEIGHT + 8;

        Component lineInfo = Component.translatable("screen.avis-command-screen.lines",
                document.getLineCount(), document.length());
        int lineX = panelX + EDITOR_PADDING;

        graphics.text(font, lineInfo, lineX, footerY, theme.mutedText());

        String status = statusMessage.getString();
        if (!status.isEmpty()) {
            int statusX = lineX + font.width(lineInfo) + 16;
            int available = panelX + panelWidth - EDITOR_PADDING - statusX;
            graphics.text(font, Component.literal(font.plainSubstrByWidth(status, available)),
                    statusX, footerY, theme.accent());
        }
    }

    // DIALOG BACKGROUND

    private void drawExitDialogBackground(
            GuiGraphicsExtractor graphics
    ) {
        EditorTheme.Palette theme = EditorTheme.current();

        int dialogX = (width - DIALOG_WIDTH) / 2;
        int dialogY = (height - DIALOG_HEIGHT) / 2;

        graphics.fill(
                0,
                0,
                width,
                height,
                0x99000000
        );

        graphics.fill(
                dialogX,
                dialogY,
                dialogX + DIALOG_WIDTH,
                dialogY + DIALOG_HEIGHT,
                theme.panel()
        );

        graphics.fill(
                dialogX,
                dialogY,
                dialogX + DIALOG_WIDTH,
                dialogY + 1,
                theme.border()
        );

        graphics.fill(
                dialogX,
                dialogY + DIALOG_HEIGHT - 1,
                dialogX + DIALOG_WIDTH,
                dialogY + DIALOG_HEIGHT,
                theme.border()
        );

        graphics.fill(
                dialogX,
                dialogY,
                dialogX + 1,
                dialogY + DIALOG_HEIGHT,
                theme.border()
        );

        graphics.fill(
                dialogX + DIALOG_WIDTH - 1,
                dialogY,
                dialogX + DIALOG_WIDTH,
                dialogY + DIALOG_HEIGHT,
                theme.border()
        );
    }

    // THEMED BUTTON

    private final class ThemedDialogButton extends Button.Plain {

        private ThemedDialogButton(
                int x,
                int y,
                int buttonWidth,
                int buttonHeight,
                Component label,
                Runnable action
        ) {
            super(
                    x,
                    y,
                    buttonWidth,
                    buttonHeight,
                    label,
                    button -> action.run(),
                    DEFAULT_NARRATION
            );

        }

        @Override
        protected void extractContents(
                GuiGraphicsExtractor graphics,
                int mouseX,
                int mouseY,
                float partialTick
        ) {
            EditorTheme.Palette theme = EditorTheme.current();

            boolean hovered =
                    mouseX >= getX()
                            && mouseX <= getX() + getWidth()
                            && mouseY >= getY()
                            && mouseY <= getY() + getHeight();

            int background = hovered
                    ? theme.accent()
                    : theme.panel();

            int border = hovered
                    ? theme.accent()
                    : theme.border();

            graphics.fill(
                    getX(),
                    getY(),
                    getX() + getWidth(),
                    getY() + getHeight(),
                    background
            );

            graphics.fill(
                    getX(),
                    getY(),
                    getX() + getWidth(),
                    getY() + 1,
                    border
            );

            graphics.fill(
                    getX(),
                    getY() + getHeight() - 1,
                    getX() + getWidth(),
                    getY() + getHeight(),
                    border
            );

            graphics.fill(
                    getX(),
                    getY(),
                    getX() + 1,
                    getY() + getHeight(),
                    border
            );

            graphics.fill(
                    getX() + getWidth() - 1,
                    getY(),
                    getX() + getWidth(),
                    getY() + getHeight(),
                    border
            );

            if (this == gearButton) {
                for (int row = 0; row < GEAR_ICON.length; row++) {
                    for (int column = 0; column < GEAR_ICON[row].length(); column++) {
                        if (GEAR_ICON[row].charAt(column) == '#') {
                            int pixelX = getX() + (getWidth() - 9) / 2 + column;
                            int pixelY = getY() + (getHeight() - 9) / 2 + row;

                            graphics.fill(pixelX, pixelY, pixelX + 1, pixelY + 1, theme.text());
                        }
                    }
                }
                return;
            }

            int textWidth = font.width(getMessage());

            graphics.text(
                    font,
                    getMessage(),
                    getX() + (getWidth() - textWidth) / 2,
                    getY() + (getHeight() - font.lineHeight) / 2,
                    theme.text()
            );
        }
    }

    private record Rect(int x, int y, int width, int height) {

        int right() {
            return x + width;
        }

        int bottom() {
            return y + height;
        }

        boolean contains(double px, double py) {
            return px >= x && px < right() && py >= y && py < bottom();
        }
    }

    // DOCUMENT

    public String getEditorText() {
        return editor == null
                ? document.getText()
                : editor.getValue();
    }

}