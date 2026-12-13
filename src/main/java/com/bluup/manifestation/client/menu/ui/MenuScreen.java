package com.bluup.manifestation.client.menu.ui;

import com.bluup.manifestation.Manifestation;
import com.bluup.manifestation.client.ActiveMenuState;
import com.bluup.manifestation.client.menu.execution.MenuActionSender;
import com.bluup.manifestation.common.menu.MenuEntry;
import com.bluup.manifestation.common.menu.MenuEntryState;
import com.bluup.manifestation.common.menu.MenuPayload;
import com.bluup.manifestation.common.menu.StoredIota;
import com.bluup.manifestation.server.ManifestationConfig;
import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2i;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.bluup.manifestation.client.menu.ui.MenuPalette.a;
import static com.bluup.manifestation.client.menu.ui.MenuPalette.mix;

public final class MenuScreen extends Screen {

    private record Metrics(
        int rowHeight,
        int selectRowHeight,
        int sectionHeight,
        int rowSpacing,
        int sectionExtraGap,
        int gridGap,
        int panelPadding,
        int headerGap,
        int minPanelMargin,
        int pagerHeight,
        int pagerButtonWidth,
        int pagerMargin
    ) {
        static final Metrics MODERN = new Metrics(18, 14, 16, 3, 4, 4, 10, 10, 16, 14, 16, 8);
        static final Metrics CLASSIC = new Metrics(20, 20, 26, 4, 0, 4, 8, 8, 24, 20, 20, 6);
    }

    private static final int MAX_INPUT_STRING_CHARS = 500;
    private static final int SELECT_LIST_MAX_ROWS = 12;
    private static final int TEXT_INSET = 6;
    private static final int LIST_BUTTON_TEXT_X = 16;
    private static final int CHECK_TEXT_X = 21;
    private static final int SELECT_TEXT_X = 17;
    private static final int CHEVRON_SPACE = 14;
    private static final int ACTION_CHEVRON_INSET = 9;
    private static final int ACTION_CHEVRON_SPACE = 18;
    private static final int SCROLLBAR_SPACE = 8;

    private static final int LIST_MIN_WIDTH = 150;
    private static final int LIST_MAX_WIDTH = 240;
    private static final int INPUT_MIN_WIDTH = 140;

    private static final int GRID_MIN_CELL = 64;
    private static final int GRID_MAX_CELL = 150;
    private static final int GRID_INPUT_MIN_CELL = 96;

    private static final int RADIAL_MAX_OUTER = 112;
    private static final int RADIAL_MIN_OUTER = 64;
    private static final float RADIAL_INNER_RATIO = 0.38f;
    private static final int RADIAL_RING_MARGIN = 10;
    private static final int RADIAL_PER_PAGE = 8;

    private static final int CLASSIC_LIST_MIN_WIDTH = 200;
    private static final int CLASSIC_LIST_MAX_WIDTH = 420;
    private static final int CLASSIC_GRID_CELL = 120;
    private static final int CLASSIC_RADIAL_OUTER = 122;
    private static final int CLASSIC_RADIAL_INNER = 44;

    private static final int PAGER_MAX_DOTS = 9;
    private static final int PAGE_DOT = 4;
    private static final int PAGE_DOT_ACTIVE = 10;
    private static final int PAGE_DOT_GAP = 4;

    private static final float SUMMON_BACKDROP_SECONDS = 0.25f;
    private static final float SUMMON_CIRCLE_SECONDS = 0.5f;
    private static final float SUMMON_PANEL_DELAY = 0.05f;
    private static final float SUMMON_PANEL_SECONDS = 0.38f;
    private static final float SUMMON_CONTENT_DELAY = 0.16f;
    private static final float SUMMON_CONTENT_SECONDS = 0.24f;
    private static final float TITLE_REVEAL_SECONDS = 0.35f;
    private static final float DISMISS_SECONDS = 0.2f;

    private static final float SIGIL_CLEARANCE = 12.0f;
    private static final float SIGIL_MAX_OVERHANG = 56.0f;
    private static final float SIGIL_SCREEN_MARGIN = 6.0f;
    private static final float SIGIL_MIN_RADIUS = 60.0f;
    private static final float RADIAL_SIGIL_GAP = 30.0f;
    private static final float CORNER_GEM_INSET = 1.76f;
    private static final float HOVER_RATE = 12.0f;
    private static final float SHEEN_SECONDS = 0.55f;

    private final MenuPayload menu;
    private final InteractionHand hand;
    @Nullable
    private final Host host;
    private final MenuPalette palette;
    private final boolean classic;
    private final Metrics m;
    @Nullable
    private ClassicMenuArt classicArt;
    private int animTick;
    private boolean closeAfterSelection;
    private final Map<Integer, EditBox> inputBoxes = new LinkedHashMap<>();
    private final Map<Integer, EditBox> numericInputBoxes = new LinkedHashMap<>();
    private final Map<Integer, MenuSlider> sliderBoxes = new LinkedHashMap<>();
    private final Map<Integer, MenuCheckbox> checkboxBoxes = new LinkedHashMap<>();
    private final Map<Integer, MenuSelectList> selectListBoxes = new LinkedHashMap<>();
    private final Map<Integer, List<StoredIota>> selectListPayloads = new LinkedHashMap<>();
    private final Map<Integer, MenuDropdown> dropdownBoxes = new LinkedHashMap<>();
    private final Map<Integer, Button> buttonWidgets = new LinkedHashMap<>();
    private final Map<Integer, Component> radialTruncatedTooltips = new LinkedHashMap<>();
    private final MenuEntryState[] entryStates;
    private final List<Integer> layoutIndices;
    private List<Integer> pageIndices = List.of();
    private List<MenuEntry> pageEntries = List.of();
    private List<Integer> pageBounds = List.of(0, 0);
    private int currentPage;
    private int totalPages = 1;
    private int effectiveColumns = 1;

    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;
    private int innerWidth = LIST_MIN_WIDTH;
    private int cellWidth = GRID_MIN_CELL;
    private int contentTop;
    private String fittedTitle = "";
    private List<PositionedEntry> placements = List.of();
    @Nullable
    private RadialGeometry radialGeometry;
    private final float[] radialHover = new float[RADIAL_PER_PAGE];

    private long openedAtMs;
    private long lastFrameMs;
    private float frameDelta;

    private long dismissAtMs = -1L;
    @Nullable
    private Component pendingTooltip;

    public interface Host {
        void dispatch(MenuScreen screen, int entryIndex, List<Integer> inputOrder);
    }

    public record PanelBounds(int x, int y, int w, int h) {
        public boolean contains(double px, double py, double margin) {
            return px >= x - margin && px < x + w + margin && py >= y - margin && py < y + h + margin;
        }
    }

    private record EntryBounds(int x, int y, int w, int h) {
    }

    private record PositionedEntry(int index, MenuEntry entry, EntryBounds bounds) {
    }

    private record RadialGeometry(int centerX, int centerY, int outerRadius, int innerRadius) {
    }

    private abstract class MenuButton extends Button {
        protected float hover;
        protected float press;
        private long hotSinceMs = -1L;

        MenuButton(int x, int y, int width, int height, Component message, OnPress onPress) {
            super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
        }

        @Override
        public void onPress() {
            press = 1.0f;
            super.onPress();
        }

        protected boolean hot() {
            return this.active && (this.isHovered() || keyboardFocused(this));
        }

        protected float sheen() {
            if (hotSinceMs < 0L) {
                return -1.0f;
            }
            float t = (Util.getMillis() - hotSinceMs) / (SHEEN_SECONDS * 1000.0f);
            return t >= 1.0f ? -1.0f : Mth.lerp(t, -0.15f, 1.15f);
        }

        @Override
        public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            if (classic) {
                super.renderWidget(graphics, mouseX, mouseY, partialTick);
                return;
            }
            boolean hot = hot();
            if (hot && hotSinceMs < 0L) {
                hotSinceMs = Util.getMillis();
            } else if (!hot) {
                hotSinceMs = -1L;
            }
            hover = approach(hover, hot ? 1.0f : 0.0f, HOVER_RATE);
            press = Math.max(0.0f, press - frameDelta * 3.0f);
            paint(graphics);
        }

        protected abstract void paint(GuiGraphics graphics);
    }

    private final class ActionButton extends MenuButton {
        private final boolean leftAligned;

        ActionButton(int x, int y, int width, int height, Component label, OnPress onPress, boolean leftAligned) {
            super(x, y, width, height, label, onPress);
            this.leftAligned = leftAligned;
        }

        @Override
        protected void paint(GuiGraphics graphics) {
            MenuPalette p = palette;
            int x = getX();
            int y = getY();
            int w = width;
            int h = height;
            float lit = Math.max(hover, press);
            drawRaised(graphics, x, y, w, h, hover, press, sheen(), 1.0f);

            int textColor = opaque(p.textBright());
            int textY = y + (h - 8) / 2;
            if (leftAligned) {
                MenuPainter.diamond(
                    graphics,
                    x + 8.0f,
                    textY + 3.5f,
                    3.0f + hover,
                    mix(a(p.accent(), 0.85f), opaque(p.textBright()), lit),
                    a(p.glow(), 0.35f + 0.4f * lit),
                    3.0f
                );
                int chevronX = x + w - ACTION_CHEVRON_INSET + Math.round(hover);
                drawChevron(graphics, chevronX, y + h / 2, 1, mix(a(p.accent(), 0.8f), opaque(p.textBright()), lit));
                int textX = x + LIST_BUTTON_TEXT_X;
                drawLabel(graphics, getMessage(), textX, textY, x + w - ACTION_CHEVRON_SPACE - textX, textColor, isHovered(), true);
            } else {
                drawLabelCentered(graphics, getMessage(), x + w / 2, textY, w - TEXT_INSET * 2, textColor, isHovered(), true);
            }
        }
    }

    private final class PagerButton extends MenuButton {
        private final int direction;

        PagerButton(int x, int y, int width, int height, Component label, OnPress onPress, int direction) {
            super(x, y, width, height, label, onPress);
            this.direction = direction;
        }

        @Override
        protected void paint(GuiGraphics graphics) {
            MenuPalette p = palette;
            float dim = this.active ? 1.0f : 0.3f;
            drawRaised(graphics, getX(), getY(), width, height, hover, press, -1.0f, dim);
            int color = this.active ? opaque(p.textBright()) : a(p.textMuted(), 0.6f);
            drawChevron(graphics, getX() + width / 2, getY() + height / 2, direction, color);
        }
    }

    private final class MenuCheckbox extends MenuButton {
        private final Component label;
        private boolean checked;
        private float checkAnim;

        MenuCheckbox(int x, int y, int width, int height, Component label, boolean checked) {
            super(x, y, width, height, label, btn -> {
            });
            this.label = label;
            this.checked = checked;
            this.checkAnim = checked ? 1.0f : 0.0f;
            updateMessage();
        }

        @Override
        public void onPress() {
            checked = !checked;
            press = 1.0f;
            updateMessage();
        }

        private void updateMessage() {
            this.setMessage(Component.empty().append(label).append(Component.literal(checked ? ": [x]" : ": [ ]")));
        }

        boolean checked() {
            return checked;
        }

        void setChecked(boolean value) {
            this.checked = value;
            updateMessage();
        }

        @Override
        protected void paint(GuiGraphics graphics) {
            MenuPalette p = palette;
            int x = getX();
            int y = getY();
            checkAnim = approach(checkAnim, checked ? 1.0f : 0.0f, HOVER_RATE * 1.4f);
            drawField(graphics, x, y, width, height, hover, 0.0f);

            int boxX = x + 5;
            int boxY = y + (height - 10) / 2;
            MenuPainter.box(boxX, boxY, 10, 10)
                .radius(2.5f)
                .fill(a(p.inkDeep(), 0.9f))
                .border(mix(a(p.accentSoft(), 0.75f), a(p.accent(), 1.0f), Math.max(hover, checkAnim * 0.7f)))
                .glow(a(p.glow(), 0.3f * checkAnim), 4.0f)
                .draw(graphics);
            if (checkAnim > 0.02f) {
                MenuPainter.diamond(
                    graphics,
                    boxX + 5.0f,
                    boxY + 5.0f,
                    4.5f * checkAnim,
                    a(p.accent(), checkAnim),
                    a(p.glow(), 0.75f * checkAnim),
                    3.0f
                );
            }

            int textColor = mix(opaque(p.text()), opaque(p.textBright()), hover);
            int textX = x + CHECK_TEXT_X;
            drawLabel(graphics, label, textX, y + (height - 8) / 2, x + width - TEXT_INSET - textX, textColor, isHovered());
        }
    }

    private final class MenuDropdown extends MenuButton {
        private final Component label;
        private final List<Component> options;
        private int selected;

        MenuDropdown(int x, int y, int width, int height, Component label, List<Component> options, int selected) {
            super(x, y, width, height, label, btn -> {
            });
            this.label = label;
            this.options = List.copyOf(options);
            this.selected = this.options.isEmpty() ? 0 : Math.max(0, Math.min(selected, this.options.size() - 1));
            updateMessage();
        }

        @Override
        public void onPress() {
            if (!options.isEmpty()) {
                selected = (selected + 1) % options.size();
            }
            press = 1.0f;
            updateMessage();
        }

        private void updateMessage() {
            this.setMessage(Component.empty().append(label).append(Component.literal(": ")).append(selectedComponent()));
        }

        private Component selectedComponent() {
            return options.isEmpty() ? Component.literal("-") : options.get(selected);
        }

        String selectedValue() {
            return options.isEmpty() ? "" : options.get(selected).getString();
        }

        int selectedIndex() {
            return selected;
        }

        void setSelected(int index) {
            this.selected = options.isEmpty() ? 0 : Math.max(0, Math.min(index, options.size() - 1));
            updateMessage();
        }

        @Override
        protected void paint(GuiGraphics graphics) {
            MenuPalette p = palette;
            int x = getX();
            int y = getY();
            int w = width;
            int textY = y + (height - 8) / 2;
            drawField(graphics, x, y, w, height, Math.max(hover, press), 0.0f);

            int chevronColor = mix(opaque(p.textMuted()), opaque(p.accent()), hover);
            int cx = x + w - 8;
            int cy = y + height / 2;
            drawChevron(graphics, cx, cy - 2, 2, chevronColor);
            drawChevron(graphics, cx, cy + 2, -2, chevronColor);

            int available = w - TEXT_INSET - CHEVRON_SPACE;
            Component value = selectedComponent();
            int labelWidth = font.width(label);
            int valueWidth = font.width(value);
            int valueMax = valueWidth;
            if (labelWidth + 8 + valueWidth > available) {
                valueMax = Math.max(Math.round(available * 0.6f), available - labelWidth - 8);
            }
            int valueRight = x + w - CHEVRON_SPACE;
            int drawnValue = valueWidth <= valueMax
                ? valueWidth
                : font.width(fitTextWithEllipsis(value.getString(), valueMax));
            boolean hovered = isHovered();
            drawLabel(graphics, value, valueRight - drawnValue, textY, valueMax,
                mix(opaque(p.text()), opaque(p.textBright()), hover), false);
            int labelMax = available - 8 - drawnValue;
            drawLabel(graphics, label, x + TEXT_INSET, textY, labelMax, opaque(p.textMuted()), false);
            if (hovered && (valueWidth > valueMax || labelWidth > labelMax)) {
                pendingTooltip = getMessage();
            }
        }
    }

    private final class MenuSlider extends AbstractSliderButton {
        private final Component label;
        private final double min;
        private final double max;
        private float hover;

        MenuSlider(int x, int y, int width, int height, Component label, double min, double max, double current) {
            super(x, y, width, height, Component.empty(), normalize(min, max, current));
            this.label = label;
            this.min = min;
            this.max = max;
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            this.setMessage(Component.literal(label.getString() + ": " + formatValue(getActualValue())));
        }

        @Override
        protected void applyValue() {
        }

        double getActualValue() {
            return Mth.lerp(this.value, min, max);
        }

        void setActualValue(double actual) {
            this.value = normalize(min, max, actual);
            updateMessage();
        }

        @Override
        public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            if (classic) {
                super.renderWidget(graphics, mouseX, mouseY, partialTick);
                return;
            }
            MenuPalette p = palette;
            boolean hot = this.active && (this.isHovered() || keyboardFocused(this));
            hover = approach(hover, hot ? 1.0f : 0.0f, HOVER_RATE);
            int x = getX();
            int y = getY();
            int w = width;
            int h = height;
            drawField(graphics, x, y, w, h, hover, 0.0f);

            float knobX = x + 4.0f + (float) this.value * (w - 8);
            MenuPainter.box(x, y, w, h)
                .radius(3.0f)
                .fill(a(p.accentSoft(), 0.42f + 0.12f * hover), a(p.accentSoft(), 0.22f + 0.1f * hover))
                .clipX(knobX - x)
                .draw(graphics);
            MenuPainter.box(knobX - 1.0f, y + 3, 2.0f, h - 6)
                .radius(1.0f)
                .fill(opaque(p.accent()))
                .glow(a(p.glow(), 0.35f + 0.35f * hover), 4.0f)
                .draw(graphics);

            int textY = y + (h - 8) / 2;
            String valueText = formatValue(getActualValue());
            int valueWidth = font.width(valueText);
            int textColor = mix(opaque(p.text()), opaque(p.textBright()), hover);
            graphics.drawString(font, valueText, x + w - TEXT_INSET - valueWidth, textY, textColor, false);
            drawLabel(graphics, label, x + TEXT_INSET, textY, w - TEXT_INSET * 2 - valueWidth - 6, textColor, isHovered());
        }
    }

    private final class MenuTextField extends EditBox {
        private float hover;
        private float focus;

        MenuTextField(Font font, int x, int y, int width, int height, Component label) {
            super(font, x, y, width, height, label);
            if (!classic) {
                setTextColor(opaque(palette.text()));
            }
        }

        @Override
        public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            if (classic) {
                super.renderWidget(graphics, mouseX, mouseY, partialTick);
                return;
            }
            if (!isVisible()) {
                return;
            }
            hover = approach(hover, this.isHovered() ? 1.0f : 0.0f, HOVER_RATE);
            focus = approach(focus, this.isFocused() ? 1.0f : 0.0f, HOVER_RATE);
            int fullWidth = this.width;
            drawField(graphics, getX(), getY(), fullWidth, this.height, hover, focus);

            setBordered(false);
            this.width = fullWidth - 8;
            graphics.pose().pushPose();
            graphics.pose().translate(4.0f, (this.height - 8) / 2, 0.0f);
            try {
                super.renderWidget(graphics, mouseX, mouseY, partialTick);
            } finally {
                graphics.pose().popPose();
                this.width = fullWidth;
                setBordered(true);
            }
        }
    }

    private final class MenuSelectList extends AbstractWidget {
        private final List<Component> options;
        private final int visibleRows;
        private final boolean multiSelect;
        private final java.util.LinkedHashSet<Integer> selectedIndices = new java.util.LinkedHashSet<>();
        private int scrollOffset;
        private boolean draggingScrollbar;
        private int scrollbarDragOffset;

        MenuSelectList(int x, int y, int width, Component label, List<Component> options, int maxRows, boolean multiSelect) {
            super(x, y, width, Math.max(1, Math.min(maxRows, SELECT_LIST_MAX_ROWS)) * m.selectRowHeight(), label);
            this.options = List.copyOf(options);
            this.visibleRows = Math.max(1, Math.min(maxRows, SELECT_LIST_MAX_ROWS));
            this.multiSelect = multiSelect;
            this.scrollOffset = 0;
        }

        private int maxScroll() {
            return Math.max(0, options.size() - visibleRows);
        }

        private int railX() {
            return getX() + width - (classic ? 4 : 5);
        }

        private int railInset() {
            return classic ? 2 : 3;
        }

        private int scrollbarThumbHeight() {
            float ratio = visibleRows / (float) options.size();
            return Math.max(8, (int) ((height - 2 * railInset()) * ratio));
        }

        private int scrollbarThumbY(int thumbHeight) {
            int range = (height - 2 * railInset()) - thumbHeight;
            return getY() + railInset() + (maxScroll() == 0 ? 0 : Math.round(range * (scrollOffset / (float) maxScroll())));
        }

        private void setScrollFromThumbTop(int thumbTop, int thumbHeight) {
            int range = (height - 2 * railInset()) - thumbHeight;
            if (range <= 0 || maxScroll() == 0) {
                scrollOffset = 0;
                return;
            }
            int top = getY() + railInset();
            int clampedTop = Mth.clamp(thumbTop, top, top + range);
            float ratio = (clampedTop - top) / (float) range;
            scrollOffset = Mth.clamp(Math.round(ratio * maxScroll()), 0, maxScroll());
        }

        List<Integer> selectedSorted() {
            List<Integer> out = new ArrayList<>(selectedIndices);
            out.sort(Integer::compareTo);
            return out;
        }

        void setSelection(List<Integer> indices) {
            selectedIndices.clear();
            for (int i : indices) {
                if (i >= 0 && i < options.size()) {
                    selectedIndices.add(i);
                    if (!multiSelect) {
                        break;
                    }
                }
            }
        }

        @Override
        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            if (!this.isHoveredOrFocused()) {
                return false;
            }
            if (delta > 0.0) {
                scrollOffset = Math.max(0, scrollOffset - 1);
            } else if (delta < 0.0) {
                scrollOffset = Math.min(maxScroll(), scrollOffset + 1);
            }
            return true;
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (button != 0 || !this.isMouseOver(mouseX, mouseY)) {
                return false;
            }

            if (maxScroll() > 0 && mouseX >= railX() - 3 && mouseY >= getY() + 2 && mouseY <= getY() + height - 2) {
                int thumbH = scrollbarThumbHeight();
                int thumbY = scrollbarThumbY(thumbH);
                draggingScrollbar = true;
                if (mouseY >= thumbY && mouseY <= thumbY + thumbH) {
                    scrollbarDragOffset = (int) mouseY - thumbY;
                } else {
                    scrollbarDragOffset = thumbH / 2;
                    setScrollFromThumbTop((int) mouseY - scrollbarDragOffset, thumbH);
                }
                return true;
            }

            int localY = (int) mouseY - getY();
            int row = localY / m.selectRowHeight();
            int optionIndex = scrollOffset + row;
            if (row < 0 || row >= visibleRows || optionIndex < 0 || optionIndex >= options.size()) {
                return false;
            }

            if (!multiSelect) {
                selectedIndices.clear();
                selectedIndices.add(optionIndex);
            } else {
                if (selectedIndices.contains(optionIndex)) {
                    selectedIndices.remove(optionIndex);
                } else {
                    selectedIndices.add(optionIndex);
                }
            }
            return true;
        }

        @Override
        public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
            if (!draggingScrollbar || button != 0) {
                return false;
            }

            int thumbH = scrollbarThumbHeight();
            setScrollFromThumbTop((int) mouseY - scrollbarDragOffset, thumbH);
            return true;
        }

        @Override
        public boolean mouseReleased(double mouseX, double mouseY, int button) {
            if (button == 0 && draggingScrollbar) {
                draggingScrollbar = false;
                return true;
            }
            return super.mouseReleased(mouseX, mouseY, button);
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            if (classic && classicArt != null) {
                renderClassic(graphics, classicArt);
                return;
            }
            MenuPalette p = palette;
            int x = getX();
            int y = getY();
            int w = width;
            int h = height;
            boolean scrollable = maxScroll() > 0;

            drawField(graphics, x, y, w, h, this.isHovered() ? 0.6f : 0.0f, 0.0f);

            int rowRight = x + w - (scrollable ? SCROLLBAR_SPACE : 2);
            int textWidth = Math.max(10, rowRight - (x + SELECT_TEXT_X) - 3);
            for (int row = 0; row < visibleRows; row++) {
                int optionIndex = scrollOffset + row;
                if (optionIndex < 0 || optionIndex >= options.size()) {
                    continue;
                }
                int rowY = y + row * m.selectRowHeight();
                boolean selected = selectedIndices.contains(optionIndex);
                boolean rowHovered = this.isHovered()
                    && mouseY >= rowY && mouseY < rowY + m.selectRowHeight()
                    && mouseX < rowRight;

                if (selected) {
                    MenuPainter.box(x + 2, rowY + 1, rowRight - x - 2, m.selectRowHeight() - 2)
                        .radius(2.0f)
                        .fill(a(p.surfaceHi(), 0.8f), a(p.surface(), 0.8f))
                        .border(a(p.accent(), 0.4f))
                        .draw(graphics);
                } else if (rowHovered) {
                    MenuPainter.box(x + 2, rowY + 1, rowRight - x - 2, m.selectRowHeight() - 2)
                        .radius(2.0f)
                        .fill(a(p.surface(), 0.55f))
                        .draw(graphics);
                }

                float markY = rowY + m.selectRowHeight() / 2.0f;
                if (multiSelect) {
                    MenuPainter.box(x + 5, rowY + 3, 8, 8)
                        .radius(2.0f)
                        .fill(a(p.inkDeep(), 0.9f))
                        .border(selected ? a(p.accent(), 1.0f) : a(p.accentSoft(), 0.75f))
                        .draw(graphics);
                    if (selected) {
                        MenuPainter.diamond(graphics, x + 9.0f, rowY + 7.0f, 3.5f, opaque(p.accent()), a(p.glow(), 0.7f), 3.0f);
                    }
                } else if (selected) {
                    MenuPainter.diamond(graphics, x + 9.0f, markY, 3.5f, opaque(p.accent()), a(p.glow(), 0.7f), 3.0f);
                }

                String fitted = fitTextWithEllipsis(options.get(optionIndex).getString(), textWidth);
                int textColor = selected || rowHovered ? opaque(p.textBright()) : opaque(p.text());
                graphics.drawString(font, fitted, x + SELECT_TEXT_X, rowY + (m.selectRowHeight() - 8) / 2, textColor, false);
            }

            if (options.isEmpty()) {
                String emptyLabel = "(empty)";
                int emptyX = x + (w - font.width(emptyLabel)) / 2;
                int emptyY = y + (m.selectRowHeight() - 8) / 2;
                graphics.drawString(font, emptyLabel, emptyX, emptyY, opaque(p.textMuted()), false);
            }

            if (scrollable) {
                int railX = railX();
                MenuPainter.box(railX, y + 3, 2, h - 6).radius(1.0f).fill(a(p.accentSoft(), 0.3f)).draw(graphics);
                int thumbH = scrollbarThumbHeight();
                int thumbY = scrollbarThumbY(thumbH);
                MenuPainter.box(railX, thumbY, 2, thumbH)
                    .radius(1.0f)
                    .fill(a(p.accent(), draggingScrollbar ? 1.0f : 0.8f))
                    .glow(a(p.glow(), draggingScrollbar ? 0.4f : 0.0f), 3.0f)
                    .draw(graphics);
            }
        }

        private void renderClassic(GuiGraphics graphics, ClassicMenuArt art) {
            int x = getX();
            int y = getY();
            int w = width;
            int rowHeight = m.selectRowHeight();
            art.drawSelectListFrame(graphics, x, y, w, height);

            int textWidth = Math.max(10, w - (maxScroll() > 0 ? 14 : 8));
            for (int row = 0; row < visibleRows; row++) {
                int optionIndex = scrollOffset + row;
                boolean inRange = optionIndex >= 0 && optionIndex < options.size();
                boolean selected = inRange && selectedIndices.contains(optionIndex);
                String text = inRange
                    ? fitTextWithEllipsis(ClassicMenuArt.selectPrefix(selected, multiSelect) + options.get(optionIndex).getString(), textWidth)
                    : "";
                art.drawSelectListRow(graphics, x, y + row * rowHeight, w, rowHeight, text, selected, inRange);
            }
            if (options.isEmpty()) {
                art.drawSelectListEmpty(graphics, x, y, w, rowHeight);
            }
            if (maxScroll() > 0) {
                int thumbH = scrollbarThumbHeight();
                art.drawSelectListScrollbar(graphics, railX(), y, height, scrollbarThumbY(thumbH), thumbH);
            }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput narrationElementOutput) {
        }
    }

    public MenuScreen(MenuPayload menu, InteractionHand hand) {
        this(menu, hand, null);
    }

    public MenuScreen(MenuPayload menu, InteractionHand hand, @Nullable Host host) {
        super(menu.title());
        this.menu = menu;
        this.hand = hand;
        this.host = host;
        this.palette = MenuPalette.of(menu.theme());
        this.classic = host == null && ManifestationConfig.INSTANCE.classicMenus();
        this.m = classic ? Metrics.CLASSIC : Metrics.MODERN;

        List<MenuEntry> entries = menu.entries();
        this.entryStates = new MenuEntryState[entries.size()];
        List<Integer> shown = new ArrayList<>();
        for (int i = 0; i < entries.size(); i++) {
            entryStates[i] = MenuEntryState.initial(entries.get(i));
            if (menu.layout() != MenuPayload.Layout.RADIAL || entries.get(i).isButton()) {
                shown.add(i);
            }
        }
        this.layoutIndices = List.copyOf(shown);
    }

    public UUID sessionToken() {
        return menu.sessionToken();
    }

    public PanelBounds panelBounds() {
        return new PanelBounds(panelX, panelY, panelW, panelH);
    }

    public boolean isTextInputFocused() {
        return !dismissing() && getFocused() instanceof EditBox box && box.canConsumeInput();
    }

    public void releaseInputFocus() {
        this.setFocused(null);
    }

    private void closeNow() {
        if (this.minecraft != null) {
            this.minecraft.setScreen(null);
        }
    }

    @Override
    protected void init() {
     
        captureWidgetState();
        this.clearWidgets();
        inputBoxes.clear();
        numericInputBoxes.clear();
        sliderBoxes.clear();
        checkboxBoxes.clear();
        selectListBoxes.clear();
        selectListPayloads.clear();
        dropdownBoxes.clear();
        buttonWidgets.clear();
        radialTruncatedTooltips.clear();
        if (openedAtMs == 0L) {
            openedAtMs = Util.getMillis();
            lastFrameMs = openedAtMs;
        }
        if (classic && classicArt == null) {
            classicArt = new ClassicMenuArt(menu.theme(), this.font);
        }

        int maxInner = Math.max(GRID_MIN_CELL, this.width - 2 * (m.minPanelMargin() + m.panelPadding()));
        switch (menu.layout()) {
            case LIST -> {
                effectiveColumns = 1;
                innerWidth = measureListWidth(maxInner);
                cellWidth = innerWidth;
            }
            case GRID -> measureGrid(maxInner);
            case RADIAL -> effectiveColumns = 1;
        }

        List<MenuEntry> allEntries = entriesForLayout(menu.entries());
        pageBounds = paginate(allEntries);
        totalPages = Math.max(1, pageBounds.size() - 1);
        currentPage = Mth.clamp(currentPage, 0, totalPages - 1);

        pageEntries = getPageEntries(allEntries);
        pageIndices = getPageEntries(layoutIndices);
        if (menu.layout() == MenuPayload.Layout.RADIAL) {
            layoutRadialPanel();
        } else {
            layoutBoxPanel(allEntries);
        }
        fittedTitle = fitTextWithEllipsis(menu.title().getString(), Math.max(24, panelW - 2 * m.panelPadding()));

        for (PositionedEntry placement : placements) {
            addEntryWidget(pageIndices.get(placement.index()), placement.entry(), placement.bounds());
        }

        if (totalPages > 1) {
            addPageControls();
        }

        int expectedWidgets = expectedWidgetCountForPage(pageEntries);
        int actualWidgets = this.children().size();
        if (actualWidgets != expectedWidgets) {
            Manifestation.LOGGER.warn(
                "Manifestation: menu widget count mismatch after init (page={}/{}, expected={}, actual={}, layout={}, entriesOnPage={})",
                currentPage + 1,
                totalPages,
                expectedWidgets,
                actualWidgets,
                menu.layout(),
                pageEntries.size()
            );
        }
    }

    private int expectedWidgetCountForPage(List<MenuEntry> entriesOnPage) {
        int controls = totalPages > 1 ? 2 : 0;
        if (menu.layout() == MenuPayload.Layout.RADIAL) {
            return controls;
        }

        int entryWidgets = 0;
        for (MenuEntry entry : entriesOnPage) {
            if (!entry.isSection()) {
                entryWidgets++;
            }
        }
        return entryWidgets + controls;
    }

    private boolean hasTitle() {
        return !menu.title().getString().isEmpty();
    }

    private int headerHeight() {

        return hasTitle() || classic ? this.font.lineHeight + m.headerGap() : 0;
    }

    private int titleNeed() {
        return hasTitle() ? this.font.width(menu.title()) + 16 : 0;
    }

    private int pagerSpace(boolean paged) {
        return paged ? m.pagerMargin() + m.pagerHeight() : 0;
    }

    private int measureListWidth(int maxInner) {
        if (classic) {
            return Math.max(CLASSIC_LIST_MIN_WIDTH, Math.min(CLASSIC_LIST_MAX_WIDTH, maxInner));
        }
        int widest = titleNeed();
        for (int index : layoutIndices) {
            widest = Math.max(widest, naturalWidth(index, false));
        }
        return Mth.clamp(widest, Math.min(LIST_MIN_WIDTH, maxInner), Math.min(LIST_MAX_WIDTH, maxInner));
    }

    private void measureGrid(int maxInner) {
        if (classic) {
            int fit = Math.max(1, (maxInner + m.gridGap()) / (CLASSIC_GRID_CELL + m.gridGap()));
            effectiveColumns = Mth.clamp(menu.columns(), 1, fit);
            cellWidth = CLASSIC_GRID_CELL;
            innerWidth = effectiveColumns * CLASSIC_GRID_CELL + (effectiveColumns - 1) * m.gridGap();
            return;
        }
        int cellNeed = GRID_MIN_CELL;
        int rowNeed = titleNeed();
        int cellEntries = 0;
        for (int index : layoutIndices) {
            MenuEntry entry = menu.entries().get(index);
            if (spansRow(entry)) {
                rowNeed = Math.max(rowNeed, naturalWidth(index, false));
            } else {
                cellNeed = Math.max(cellNeed, naturalWidth(index, true));
                cellEntries++;
            }
        }

        int cell = Mth.clamp(cellNeed, Math.min(GRID_MIN_CELL, maxInner), Math.min(GRID_MAX_CELL, maxInner));
        int fit = Math.max(1, (maxInner + m.gridGap()) / (cell + m.gridGap()));
        int columns = Mth.clamp(menu.columns(), 1, Math.max(1, Math.min(fit, Math.max(1, cellEntries))));
        int gridWidth = columns * cell + (columns - 1) * m.gridGap();

        int wanted = Math.min(rowNeed, Math.min(Math.max(gridWidth, LIST_MAX_WIDTH), maxInner));
        if (wanted > gridWidth) {
            cell = (wanted - (columns - 1) * m.gridGap() + columns - 1) / columns;
            gridWidth = columns * cell + (columns - 1) * m.gridGap();
        }

        effectiveColumns = columns;
        cellWidth = cell;
        innerWidth = gridWidth;
    }

    private int naturalWidth(int globalIndex, boolean gridCell) {
        MenuEntry entry = menu.entries().get(globalIndex);
        int labelWidth = this.font.width(labelFor(globalIndex));
        return switch (entry.kind()) {
            case BUTTON -> labelWidth + (gridCell ? TEXT_INSET * 2 + 4 : LIST_BUTTON_TEXT_X + ACTION_CHEVRON_SPACE + 2);
            case SECTION -> labelWidth + 40;
            case INPUT, NUMERIC_INPUT -> Math.max(gridCell ? GRID_INPUT_MIN_CELL : INPUT_MIN_WIDTH, labelWidth + TEXT_INSET * 2 + 8);
            case SLIDER -> labelWidth + sliderValueWidth(entry) + TEXT_INSET * 2 + 10;
            case CHECKBOX -> CHECK_TEXT_X + labelWidth + TEXT_INSET;
            case DROPDOWN -> labelWidth + widest(entry.dropdownOptions()) + TEXT_INSET + 8 + CHEVRON_SPACE;
            case SELECT_LIST -> widest(entry.selectOptionLabels()) + SELECT_TEXT_X + 3 + SCROLLBAR_SPACE;
        };
    }

    private int widest(List<Component> components) {
        int widest = 0;
        for (Component component : components) {
            widest = Math.max(widest, this.font.width(component));
        }
        return widest;
    }

    private int sliderValueWidth(MenuEntry entry) {
        return Math.max(
            this.font.width(String.format(java.util.Locale.ROOT, "%.2f", entry.sliderMin())),
            this.font.width(String.format(java.util.Locale.ROOT, "%.2f", entry.sliderMax()))
        );
    }

    private static boolean spansRow(MenuEntry entry) {
        return entry.isSection() || entry.isSelectList();
    }

    private int availableContentHeight(boolean paged) {
        int reserved = 2 * (m.minPanelMargin() + m.panelPadding()) + headerHeight() + pagerSpace(paged);
        return Math.max(m.rowHeight(), this.height - reserved);
    }

    private List<Integer> paginate(List<MenuEntry> all) {
        List<Integer> bounds = new ArrayList<>();
        bounds.add(0);
        if (all.isEmpty()) {
            bounds.add(0);
            return bounds;
        }

        if (menu.layout() == MenuPayload.Layout.RADIAL) {
            for (int end = RADIAL_PER_PAGE; ; end += RADIAL_PER_PAGE) {
                bounds.add(Math.min(end, all.size()));
                if (end >= all.size()) {
                    break;
                }
            }
            return bounds;
        }

        if (contentHeight(all) <= availableContentHeight(false)) {
            bounds.add(all.size());
            return bounds;
        }

        int available = availableContentHeight(true);
        int start = 0;
        while (start < all.size()) {
            int end = start + 1;
            while (end < all.size() && contentHeight(all.subList(start, end + 1)) <= available) {
                end++;
            }
            bounds.add(end);
            start = end;
        }
        return bounds;
    }

    private void layoutBoxPanel(List<MenuEntry> allEntries) {
        int content = 0;
        for (int page = 0; page < totalPages; page++) {
            content = Math.max(content, contentHeight(allEntries.subList(pageBounds.get(page), pageBounds.get(page + 1))));
        }

        panelW = innerWidth + 2 * m.panelPadding();
        panelH = 2 * m.panelPadding() + headerHeight() + content + pagerSpace(totalPages > 1);
        panelX = (this.width - panelW) / 2;
        panelY = (this.height - panelH) / 2;
        contentTop = panelY + m.panelPadding() + headerHeight();
        placements = computePlacements(pageEntries, panelX + m.panelPadding(), contentTop);
        radialGeometry = null;
    }

    private void layoutRadialPanel() {
        boolean paged = totalPages > 1;
        if (classic) {
            int ringBox = 2 * CLASSIC_RADIAL_OUTER + 12;
            panelW = Math.max(ringBox + 2 * m.panelPadding(), 188);
            innerWidth = panelW - 2 * m.panelPadding();
            panelH = 2 * m.panelPadding() + headerHeight() + ringBox + pagerSpace(paged);
            panelX = (this.width - panelW) / 2;
            panelY = (this.height - panelH) / 2;
            contentTop = panelY + m.panelPadding() + headerHeight();
            radialGeometry = new RadialGeometry(panelX + panelW / 2, contentTop + ringBox / 2,
                CLASSIC_RADIAL_OUTER, CLASSIC_RADIAL_INNER);
            placements = List.of();
            return;
        }
        int availableHeight = availableContentHeight(paged);
        int availableWidth = this.width - 2 * (m.minPanelMargin() + m.panelPadding());
        int outer = Mth.clamp(
            Math.min(availableHeight, availableWidth) / 2 - RADIAL_RING_MARGIN,
            RADIAL_MIN_OUTER,
            RADIAL_MAX_OUTER
        );
        int inner = Math.round(outer * RADIAL_INNER_RATIO);
        int ringBox = 2 * (outer + RADIAL_RING_MARGIN);

        innerWidth = Math.max(ringBox, titleNeed());
        panelW = innerWidth + 2 * m.panelPadding();
        panelH = 2 * m.panelPadding() + headerHeight() + ringBox + pagerSpace(paged);
        panelX = (this.width - panelW) / 2;
        panelY = (this.height - panelH) / 2;
        contentTop = panelY + m.panelPadding() + headerHeight();
        radialGeometry = new RadialGeometry(panelX + panelW / 2, contentTop + ringBox / 2, outer, inner);
        placements = List.of();
    }

    private List<MenuEntry> entriesForLayout(List<MenuEntry> source) {
        if (menu.layout() != MenuPayload.Layout.RADIAL) {
            return source;
        }

        List<MenuEntry> out = new ArrayList<>();
        for (MenuEntry entry : source) {
            if (entry.isButton()) {
                out.add(entry);
            }
        }
        return out;
    }

    private <T> List<T> getPageEntries(List<T> allEntries) {
        if (allEntries.isEmpty() || currentPage + 1 >= pageBounds.size()) {
            return List.of();
        }
        int start = Math.min(pageBounds.get(currentPage), allEntries.size());
        int end = Math.min(pageBounds.get(currentPage + 1), allEntries.size());
        return allEntries.subList(start, end);
    }

    private int gapBefore(MenuEntry entry) {
        return m.rowSpacing() + (entry.isSection() ? m.sectionExtraGap() : 0);
    }

    private List<PositionedEntry> computePlacements(List<MenuEntry> entries, int left, int top) {
        List<PositionedEntry> out = new ArrayList<>(entries.size());
        int y = top;
        boolean first = true;

        if (menu.layout() == MenuPayload.Layout.GRID) {
            int col = 0;
            for (int i = 0; i < entries.size(); i++) {
                MenuEntry entry = entries.get(i);
                if (spansRow(entry)) {
                    if (col > 0) {
                        y += m.rowHeight();
                        col = 0;
                    }
                    if (!first) {
                        y += gapBefore(entry);
                    }
                    out.add(new PositionedEntry(i, entry, new EntryBounds(left, y, innerWidth, entryHeight(entry))));
                    y += entryHeight(entry);
                    first = false;
                    continue;
                }

                if (col == 0 && !first) {
                    y += m.rowSpacing();
                }
                int x = left + col * (cellWidth + m.gridGap());
                out.add(new PositionedEntry(i, entry, new EntryBounds(x, y, cellWidth, m.rowHeight())));
                first = false;
                col++;
                if (col >= effectiveColumns) {
                    col = 0;
                    y += m.rowHeight();
                }
            }
            return out;
        }

        for (int i = 0; i < entries.size(); i++) {
            MenuEntry entry = entries.get(i);
            if (!first) {
                y += gapBefore(entry);
            }
            out.add(new PositionedEntry(i, entry, new EntryBounds(left, y, innerWidth, entryHeight(entry))));
            y += entryHeight(entry);
            first = false;
        }
        return out;
    }

    private int contentHeight(List<MenuEntry> entries) {
        int bottom = 0;
        for (PositionedEntry placement : computePlacements(entries, 0, 0)) {
            bottom = Math.max(bottom, placement.bounds().y() + placement.bounds().h());
        }
        return Math.max(m.rowHeight(), bottom);
    }

    private int entryHeight(MenuEntry entry) {
        if (entry.isSection()) {
            return m.sectionHeight();
        }
        if (entry.isSelectList()) {
            return Math.max(1, Math.min(entry.selectMaxRows(), SELECT_LIST_MAX_ROWS)) * m.selectRowHeight();
        }
        return m.rowHeight();
    }

    private void addPageControls() {
        int navY = panelY + panelH - m.panelPadding() - m.pagerHeight();
        int leftX = panelX + m.panelPadding();
        int rightX = panelX + panelW - m.panelPadding() - m.pagerButtonWidth();
        if (menu.layout() == MenuPayload.Layout.RADIAL && !classic) {
            int centerX = panelX + panelW / 2;
            int half = pageIndicatorWidth() / 2 + 10;
            leftX = centerX - half - m.pagerButtonWidth();
            rightX = centerX + half;
        }

        PagerButton prev = new PagerButton(leftX, navY, m.pagerButtonWidth(), m.pagerHeight(),
            classic ? Component.literal("<") : Component.translatable("spectatorMenu.previous_page"), btn -> {
                currentPage = Math.max(0, currentPage - 1);
                this.init();
            }, -1);
        prev.active = currentPage > 0;
        this.addRenderableWidget(prev);

        PagerButton next = new PagerButton(rightX, navY, m.pagerButtonWidth(), m.pagerHeight(),
            classic ? Component.literal(">") : Component.translatable("spectatorMenu.next_page"), btn -> {
                currentPage = Math.min(totalPages - 1, currentPage + 1);
                this.init();
            }, 1);
        next.active = currentPage < totalPages - 1;
        this.addRenderableWidget(next);
    }

    private void addEntryWidget(int index, MenuEntry entry, EntryBounds bounds) {
        if (entry.isSection()) {
            return;
        }

        int x = bounds.x();
        int y = bounds.y();
        int width = bounds.w();
        MenuEntryState state = entryStates[index];

        if (entry.isInput()) {
            EditBox box = new MenuTextField(this.font, x, y, width, m.rowHeight(), entry.label());
            box.setHint(hint(entry.label()));
            box.setMaxLength(MAX_INPUT_STRING_CHARS);
            box.setValue(state.text());
            inputBoxes.put(index, box);
            this.addRenderableWidget(box);
            return;
        }

        if (entry.isNumericInput()) {
            EditBox box = new MenuTextField(this.font, x, y, width, m.rowHeight(), entry.label());
            box.setHint(hint(entry.label()));
            box.setFilter(MenuScreen::isPotentialNumericText);
            box.setValue(state.text());
            numericInputBoxes.put(index, box);
            this.addRenderableWidget(box);
            return;
        }

        if (entry.isSlider()) {
            MenuSlider slider = new MenuSlider(
                x,
                y,
                width,
                m.rowHeight(),
                entry.label(),
                entry.sliderMin(),
                entry.sliderMax(),
                state.number()
            );
            sliderBoxes.put(index, slider);
            this.addRenderableWidget(slider);
            return;
        }

        if (entry.isCheckbox()) {
            MenuCheckbox checkbox = new MenuCheckbox(x, y, width, m.rowHeight(), entry.label(), state.checked());
            checkboxBoxes.put(index, checkbox);
            this.addRenderableWidget(checkbox);
            return;
        }

        if (entry.isSelectList()) {
            MenuSelectList selectList = new MenuSelectList(
                x,
                y,
                width,
                entry.label(),
                entry.selectOptionLabels(),
                entry.selectMaxRows(),
                entry.selectMulti()
            );
            selectList.setSelection(state.selection());
            selectListBoxes.put(index, selectList);
            selectListPayloads.put(index, entry.selectOptions());
            this.addRenderableWidget(selectList);
            return;
        }

        if (entry.isDropdown()) {
            MenuDropdown dropdown = new MenuDropdown(
                x,
                y,
                width,
                m.rowHeight(),
                entry.label(),
                entry.dropdownOptions(),
                state.index()
            );
            dropdownBoxes.put(index, dropdown);
            this.addRenderableWidget(dropdown);
            return;
        }

        if (menu.layout() == MenuPayload.Layout.RADIAL) {
            return;
        }
        final MenuEntry captured = entry;
        Button button = new ActionButton(
            x,
            y,
            width,
            m.rowHeight(),
            labelFor(index),
            btn -> selectEntry(captured),
            menu.layout() == MenuPayload.Layout.LIST
        );
        buttonWidgets.put(index, button);
        this.addRenderableWidget(button);
    }

    private Component hint(Component label) {
        if (classic) {
            return label;
        }
        return label.copy().withStyle(style -> style.withColor(TextColor.fromRgb(palette.textMuted())));
    }

    private Component labelFor(int globalIndex) {
        MenuEntry entry = menu.entries().get(globalIndex);
        if (entry.isButton() || entry.isSection()) {
            return entryStates[globalIndex].label();
        }
        return entry.label();
    }

    private void captureWidgetState() {
        inputBoxes.forEach((index, box) ->
            entryStates[index] = MenuEntryState.text(MenuEntry.Kind.INPUT, box.getValue()));
        numericInputBoxes.forEach((index, box) ->
            entryStates[index] = MenuEntryState.text(MenuEntry.Kind.NUMERIC_INPUT, box.getValue()));
        sliderBoxes.forEach((index, slider) ->
            entryStates[index] = MenuEntryState.slider(slider.getActualValue()));
        checkboxBoxes.forEach((index, checkbox) ->
            entryStates[index] = MenuEntryState.checkbox(checkbox.checked()));
        selectListBoxes.forEach((index, list) ->
            entryStates[index] = MenuEntryState.selectList(list.selectedSorted()));
        dropdownBoxes.forEach((index, dropdown) ->
            entryStates[index] = MenuEntryState.dropdown(dropdown.selectedIndex()));
    }

    public Map<Integer, MenuEntryState> inputStates() {
        captureWidgetState();
        return inputStateSnapshot();
    }

    private Map<Integer, MenuEntryState> inputStateSnapshot() {
        Map<Integer, MenuEntryState> out = new LinkedHashMap<>();
        for (int i = 0; i < entryStates.length; i++) {
            MenuEntry entry = menu.entries().get(i);
            if (!entry.isButton() && !entry.isSection()) {
                out.put(i, entryStates[i]);
            }
        }
        return out;
    }

    public void applyStateUpdates(Map<Integer, MenuEntryState> updates) {
        captureWidgetState();
        for (Map.Entry<Integer, MenuEntryState> update : updates.entrySet()) {
            int index = update.getKey();
            if (index < 0 || index >= entryStates.length) {
                continue;
            }
            MenuEntry entry = menu.entries().get(index);
            if (update.getValue().kind() != entry.kind()) {
                continue;
            }
            MenuEntryState state = update.getValue().sanitizedFor(entry);
            entryStates[index] = state;

            switch (entry.kind()) {
                case INPUT -> {
                    EditBox box = inputBoxes.get(index);
                    if (box != null) {
                        box.setValue(state.text());
                    }
                }
                case NUMERIC_INPUT -> {
                    EditBox box = numericInputBoxes.get(index);
                    if (box != null) {
                        box.setValue(state.text());
                    }
                }
                case SLIDER -> {
                    MenuSlider slider = sliderBoxes.get(index);
                    if (slider != null) {
                        slider.setActualValue(state.number());
                    }
                }
                case CHECKBOX -> {
                    MenuCheckbox checkbox = checkboxBoxes.get(index);
                    if (checkbox != null) {
                        checkbox.setChecked(state.checked());
                    }
                }
                case SELECT_LIST -> {
                    MenuSelectList list = selectListBoxes.get(index);
                    if (list != null) {
                        list.setSelection(state.selection());
                    }
                }
                case DROPDOWN -> {
                    MenuDropdown dropdown = dropdownBoxes.get(index);
                    if (dropdown != null) {
                        dropdown.setSelected(state.index());
                    }
                }
                case BUTTON -> {
                    Button button = buttonWidgets.get(index);
                    if (button != null) {
                        button.setMessage(state.label());
                    }
                }
                case SECTION -> {
        
                }
            }
        }
    }

    private void selectEntry(MenuEntry entry) {
        if (!entry.isButton()) {
            return;
        }

        if (host == null) {
            spawnClickFlare();
        }
        captureWidgetState();
        List<MenuActionSender.InputDatum> inputs = collectInputValues();

        if (host != null) {
            int index = menu.entries().indexOf(entry);
            if (index >= 0) {
                List<Integer> inputOrder = new ArrayList<>(inputs.size());
                for (MenuActionSender.InputDatum input : inputs) {
                    inputOrder.add(input.order());
                }
                host.dispatch(this, index, inputOrder);
            }
            return;
        }

        Map<Integer, MenuEntryState> states = inputStateSnapshot();
        if (entry.keepOpen()) {
         
            MenuActionSender.send(entry, menu.sessionToken(), inputs, states);
            return;
        }

        ActiveMenuState.get().clear();
        MenuActionSender.send(entry, menu.sessionToken(), inputs, states);
        if (this.minecraft != null) {
            closeAfterSelection = true;
            if (classic) {
                closeNow();
            } else {
                startDismiss();
            }
        }
    }

    private List<MenuActionSender.InputDatum> collectInputValues() {
        List<MenuActionSender.InputDatum> values = new ArrayList<>();

        inputBoxes.entrySet().stream()
            .sorted(Comparator.comparingInt(Map.Entry::getKey))
            .forEach(entry -> {
                String value = entry.getValue().getValue();
                if (value != null && !value.isEmpty()) {
                    values.add(MenuActionSender.InputDatum.string(entry.getKey(), value));
                } else {
                    values.add(MenuActionSender.InputDatum.nullValue(entry.getKey()));
                }
            });

        sliderBoxes.entrySet().stream()
            .sorted(Comparator.comparingInt(Map.Entry::getKey))
            .forEach(entry -> values.add(
                MenuActionSender.InputDatum.number(entry.getKey(), entry.getValue().getActualValue())
            ));

        numericInputBoxes.entrySet().stream()
            .sorted(Comparator.comparingInt(Map.Entry::getKey))
            .forEach(entry -> {
                Double parsed = parseStrictDouble(entry.getValue().getValue());
                if (parsed != null) {
                    values.add(MenuActionSender.InputDatum.number(entry.getKey(), parsed));
                } else {
                    values.add(MenuActionSender.InputDatum.nullValue(entry.getKey()));
                }
            });

        checkboxBoxes.entrySet().stream()
            .sorted(Comparator.comparingInt(Map.Entry::getKey))
            .forEach(entry -> values.add(
                MenuActionSender.InputDatum.number(entry.getKey(), entry.getValue().checked() ? 1.0 : 0.0)
            ));

        selectListBoxes.entrySet().stream()
            .sorted(Comparator.comparingInt(Map.Entry::getKey))
            .forEach(entry -> {
                List<StoredIota> options = selectListPayloads.getOrDefault(entry.getKey(), List.of());
                List<StoredIota> selected = new ArrayList<>();
                for (int selectedIndex : entry.getValue().selectedSorted()) {
                    if (selectedIndex >= 0 && selectedIndex < options.size()) {
                        selected.add(options.get(selectedIndex));
                    }
                }
                values.add(MenuActionSender.InputDatum.iotaList(entry.getKey(), selected));
            });

        dropdownBoxes.entrySet().stream()
            .sorted(Comparator.comparingInt(Map.Entry::getKey))
            .forEach(entry -> {
                String value = entry.getValue().selectedValue();
                if (!value.isEmpty()) {
                    values.add(MenuActionSender.InputDatum.string(entry.getKey(), value));
                } else {
                    values.add(MenuActionSender.InputDatum.nullValue(entry.getKey()));
                }
            });

        values.sort(Comparator.comparingInt(MenuActionSender.InputDatum::order));
        return values;
    }

    private static String formatValue(double value) {
        if (Math.abs(value - Math.rint(value)) < 1.0e-6) {
            return Integer.toString((int) Math.rint(value));
        }
        return String.format(java.util.Locale.ROOT, "%.2f", value);
    }

    private static boolean isPotentialNumericText(String text) {
        if (text == null || text.isEmpty()) {
            return true;
        }
        return text.matches("[-+]?(((\\d+\\.?\\d*)|(\\.\\d*))([eE][-+]?\\d*)?)?");
    }

    private static Double parseStrictDouble(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            double parsed = Double.parseDouble(text);
            if (!Double.isFinite(parsed)) {
                return null;
            }
            return parsed;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static double normalize(double min, double max, double current) {
        if (max <= min) {
            return 0.0;
        }
        return Mth.clamp((current - min) / (max - min), 0.0, 1.0);
    }

    private void spawnClickFlare() {
        if (this.minecraft == null || this.minecraft.level == null || this.minecraft.player == null) {
            return;
        }

        Vec3 origin = this.minecraft.player.position().add(0.0, 1.2, 0.0);
        double px = origin.x;
        double py = origin.y;
        double pz = origin.z;

        for (int i = 0; i < 6; i++) {
            double vx = (this.minecraft.level.random.nextDouble() - 0.5) * 0.06;
            double vy = 0.01 + this.minecraft.level.random.nextDouble() * 0.04;
            double vz = (this.minecraft.level.random.nextDouble() - 0.5) * 0.06;
            this.minecraft.level.addParticle(ParticleTypes.END_ROD, px, py, pz, vx, vy, vz);
        }
    }

    @Override
    public void onClose() {
        if (dismissing() || host != null) {
            return;
        }

        if (closeAfterSelection) {
            ActiveMenuState.get().clear();
        } else {
            ActiveMenuState.get().clearAndSuppressReopen(menu);
        }
        if (classic) {
            closeNow();
            return;
        }
        startDismiss();
    }

    private void startDismiss() {
        if (dismissAtMs < 0L) {
            dismissAtMs = Util.getMillis();
            this.setFocused(null);
        }
    }

    private boolean dismissing() {
        return dismissAtMs >= 0L;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return dismissing() || super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        return dismissing() || super.charTyped(codePoint, modifiers);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return dismissing() || super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return dismissing() || super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        return dismissing() || super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public void removed() {
        if (host == null) {
            ActiveMenuState.get().clear();
        }
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void tick() {
        super.tick();
        animTick++;
        inputBoxes.values().forEach(EditBox::tick);
        numericInputBoxes.values().forEach(EditBox::tick);

        if (dismissing() && Util.getMillis() - dismissAtMs >= (long) (DISMISS_SECONDS * 1000.0f)
            && this.minecraft != null && this.minecraft.screen == this) {
            closeNow();
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (classic && classicArt != null) {
            renderClassic(graphics, classicArt, mouseX, mouseY, partialTick);
            return;
        }
        long now = Util.getMillis();
        frameDelta = Mth.clamp((now - lastFrameMs) / 1000.0f, 0.0f, 0.1f);
        lastFrameMs = now;
        float elapsed = (now - openedAtMs) / 1000.0f;
        float backdrop = phase(elapsed, 0.0f, SUMMON_BACKDROP_SECONDS);
        float circle = phase(elapsed, 0.0f, SUMMON_CIRCLE_SECONDS);
        float panel = phase(elapsed, SUMMON_PANEL_DELAY, SUMMON_PANEL_SECONDS);
        float content = phase(elapsed, SUMMON_CONTENT_DELAY, SUMMON_CONTENT_SECONDS);
        if (dismissing()) {
            float remaining = 1.0f - Mth.clamp((now - dismissAtMs) / (DISMISS_SECONDS * 1000.0f), 0.0f, 1.0f);
            backdrop = Math.min(backdrop, remaining);
            circle = Math.min(circle, remaining);
            panel = Math.min(panel, remaining);
            content = Math.min(content, Mth.clamp(remaining * 2.0f - 1.0f, 0.0f, 1.0f));
        }
        MenuPainter.setTime(elapsed);
        pendingTooltip = null;

        if (host == null) {
            graphics.setColor(1.0f, 1.0f, 1.0f, backdrop);
            this.renderBackground(graphics);
            graphics.setColor(1.0f, 1.0f, 1.0f, 1.0f);
        }

        RadialGeometry geometry = radialGeometry;
        if (geometry != null) {
            MenuPainter.sigil(graphics, geometry.centerX(), geometry.centerY(),
                geometry.outerRadius() + RADIAL_SIGIL_GAP, circle, 0.0f, palette);
            drawRadial(graphics, mouseX, mouseY, panel);
        } else {
            float halfW = panelW / 2.0f;
            float halfH = panelH / 2.0f;
   
            float radius = Math.min(
                Math.min(
                    (float) Math.sqrt(halfW * halfW + halfH * halfH) + SIGIL_CLEARANCE,
                    Math.max(halfW, halfH) + SIGIL_MAX_OVERHANG
                ),
                Math.max(SIGIL_MIN_RADIUS, Math.min(this.width, this.height) / 2.0f - SIGIL_SCREEN_MARGIN)
            );
            MenuPainter.sigil(graphics, panelX + halfW, panelY + halfH, radius, circle, 1.0f, palette);
            drawPanel(graphics, elapsed, panel);
        }

        graphics.setColor(1.0f, 1.0f, 1.0f, content);
        if (geometry == null) {
            drawSections(graphics);
            if (pageEntries.isEmpty()) {
                drawEmptyEntriesHint(graphics, panelX + panelW / 2, contentTop + m.rowHeight() / 2);
            }
        }
        drawTitle(graphics, elapsed, panel);
        if (totalPages > 1) {
            drawPageIndicator(graphics);
        }
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.setColor(1.0f, 1.0f, 1.0f, 1.0f);

        if (dismissing()) {
            return;
        }
        if (pendingTooltip != null) {
            drawTooltip(graphics, pendingTooltip, mouseX, mouseY);
        } else {
            renderRadialLabelTooltip(graphics, mouseX, mouseY);
        }
    }

    private void drawTooltip(GuiGraphics graphics, Component text, int mouseX, int mouseY) {
        if (host == null) {
            graphics.renderTooltip(this.font, text, mouseX, mouseY);
            return;
        }
        int canvasW = this.width;
        int canvasH = this.height;
        graphics.renderTooltip(
            this.font,
            this.font.split(text, Math.max(64, canvasW - 24)),
            (screenW, screenH, x, y, tooltipW, tooltipH) -> {
                int left = x + 12;
                if (left + tooltipW + 4 > canvasW) {
                    left = Math.max(4, x - 16 - tooltipW);
                }
                int top = Mth.clamp(y - 12, 4, Math.max(4, canvasH - tooltipH - 4));
                return new Vector2i(left, top);
            },
            mouseX,
            mouseY
        );
    }

    private static float phase(float elapsed, float delay, float duration) {
        return easeOut(Mth.clamp((elapsed - delay) / duration, 0.0f, 1.0f));
    }

    private void renderClassic(GuiGraphics graphics, ClassicMenuArt art, int mouseX, int mouseY, float partialTick) {
        art.beginFrame(animTick, this.width, this.height);
        this.renderBackground(graphics);

        float pulse = (Mth.sin((animTick + partialTick) / 10.0f) + 1.0f) * 0.5f;
        float intro = Mth.clamp((animTick + partialTick) / ClassicMenuArt.INTRO_TRACE_TICKS, 0.0f, 1.0f);

        art.drawArcanePanel(graphics, panelX, panelY, panelW, panelH, pulse);
        art.drawOpeningTrace(graphics, panelX, panelY, panelW, panelH, intro, pulse);
        art.drawLivingGlyphPerimeter(graphics, panelX, panelY, panelW, panelH, pulse);

        RadialGeometry geometry = radialGeometry;
        if (geometry != null) {
            radialTruncatedTooltips.clear();
            int count = pageEntries.size();
            int maxTextWidth = count == 0 ? 0 : Math.max(36, sectorLabelWidth(geometry, count));
            List<Component> labels = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                Component full = i < pageIndices.size() ? labelFor(pageIndices.get(i)) : pageEntries.get(i).label();
                Component fitted = fittedRadialLabel(full, maxTextWidth);
                if (!fitted.getString().equals(full.getString())) {
                    radialTruncatedTooltips.put(i, full);
                }
                labels.add(fitted);
            }
            art.drawRadialSectors(graphics, geometry.centerX(), geometry.centerY(), geometry.outerRadius(),
                geometry.innerRadius(), labels, radialIndexAt(mouseX, mouseY), pulse, currentPage, totalPages);
        } else {
            List<ClassicMenuArt.Slot> slots = new ArrayList<>(placements.size());
            for (PositionedEntry placement : placements) {
                EntryBounds b = placement.bounds();
                slots.add(new ClassicMenuArt.Slot(placement.entry(), labelFor(pageIndices.get(placement.index())),
                    b.x(), b.y(), b.w(), b.h()));
            }
            art.drawEntryBackplates(graphics, slots);
            art.drawSectionLabels(graphics, slots);
            art.drawRuneLinks(graphics, slots, pulse);
            art.drawHoverShimmer(graphics, slots, mouseX, mouseY, pulse);
            if (pageEntries.isEmpty()) {
                art.drawEmptyEntriesHint(graphics, panelX, panelY, panelW, panelH);
            }
        }
        art.drawSigils(graphics, panelX, panelY, panelW, panelH, pulse);
        art.drawTitle(graphics, menu.title().getString(), panelX, panelY, panelW, m.panelPadding(), pulse);
        if (totalPages > 1) {
            art.drawPageLabel(graphics, currentPage, totalPages, panelX, panelW,
                panelY + panelH - m.panelPadding() - m.pagerHeight());
        }
        art.drawIntroVeil(graphics, panelX, panelY, panelW, panelH, intro);

        super.render(graphics, mouseX, mouseY, partialTick);
        renderRadialLabelTooltip(graphics, mouseX, mouseY);
    }

    private static float easeOut(float t) {
        float inv = 1.0f - t;
        return 1.0f - inv * inv * inv;
    }

    private void drawPanel(GuiGraphics graphics, float elapsed, float appear) {
        MenuPalette p = palette;
        float breath = 0.5f + 0.5f * Mth.sin(elapsed * 1.6f);
        float dissolve = 1.0f - appear;

        MenuPainter.box(panelX, panelY + 2, panelW, panelH)
            .radius(7.0f)
            .fill(a(0x000000, 0.35f))
            .glow(a(0x000000, 0.38f), 14.0f)
            .dissolve(dissolve)
            .draw(graphics);
        MenuPainter.box(panelX, panelY, panelW, panelH)
            .radius(6.0f)
            .fill(a(p.ink(), 0.93f), a(p.inkDeep(), 0.95f))
            .border(a(p.accentSoft(), 0.95f))
            .glow(a(p.glow(), 0.12f + 0.05f * breath), 8.0f)
            .aether(0.09f)
            .innerLight(0.06f)
            .topHighlight(0.9f)
            .glint(0.45f)
            .dissolve(dissolve)
            .draw(graphics);

        float gem = Mth.clamp((appear - 0.6f) / 0.4f, 0.0f, 1.0f);
        if (gem > 0.0f) {
            float left = panelX + CORNER_GEM_INSET;
            float right = panelX + panelW - CORNER_GEM_INSET;
            float top = panelY + CORNER_GEM_INSET;
            float bottom = panelY + panelH - CORNER_GEM_INSET;
            int color = a(p.accent(), gem);
            int glow = a(p.glow(), 0.6f * gem);
            MenuPainter.diamond(graphics, left, top, 4.0f, color, glow, 4.0f);
            MenuPainter.diamond(graphics, right, top, 4.0f, color, glow, 4.0f);
            MenuPainter.diamond(graphics, left, bottom, 4.0f, color, glow, 4.0f);
            MenuPainter.diamond(graphics, right, bottom, 4.0f, color, glow, 4.0f);
        }
    }

    private void drawTitle(GuiGraphics graphics, float elapsed, float appear) {
        if (!hasTitle()) {
            return;
        }
        MenuPalette p = palette;
        float reveal = Mth.clamp((elapsed - SUMMON_CONTENT_DELAY) / TITLE_REVEAL_SECONDS, 0.0f, 1.0f);
        String shown = fittedTitle.substring(0, (int) Math.ceil(fittedTitle.length() * reveal));
        int titleWidth = this.font.width(fittedTitle);
        int titleX = panelX + (panelW - titleWidth) / 2;
        int titleY = panelY + m.panelPadding();

        if (menu.layout() == MenuPayload.Layout.RADIAL) {
            
            MenuPainter.box(titleX - 9, titleY - 4, titleWidth + 18, 16)
                .radius(8.0f)
                .fill(a(p.ink(), 0.9f), a(p.inkDeep(), 0.92f))
                .border(a(p.accentSoft(), 0.9f))
                .glow(a(p.glow(), 0.14f), 6.0f)
                .topHighlight(0.9f)
                .dissolve(1.0f - appear)
                .draw(graphics);
        } else {
            int dividerY = titleY + this.font.lineHeight + 3;
            MenuPainter.box(panelX + m.panelPadding(), dividerY, panelW - 2 * m.panelPadding(), 1)
                .fill(a(p.accentSoft(), 0.9f))
                .fade(0.45f, 0.45f)
                .draw(graphics);
            MenuPainter.diamond(graphics, panelX + panelW / 2.0f, dividerY + 0.5f, 3.5f,
                opaque(p.accent()), a(p.glow(), 0.7f), 4.0f);
        }

        graphics.drawString(this.font, shown, titleX, titleY, opaque(p.text()), false);
    }

    private void drawSections(GuiGraphics graphics) {
        MenuPalette p = palette;
        for (PositionedEntry placement : placements) {
            if (!placement.entry().isSection()) {
                continue;
            }
            EntryBounds b = placement.bounds();
            Component label = labelFor(pageIndices.get(placement.index()));
            int textY = b.y() + (b.h() - 8) / 2;
            MenuPainter.diamond(graphics, b.x() + 3.5f, textY + 3.5f, 3.0f, opaque(p.accentSoft()), 0, 0.0f);

            int textX = b.x() + 10;
            int drawn = drawLabel(graphics, label, textX, textY, b.w() - 10 - 12, opaque(p.accent()), false);
            int lineStart = textX + drawn + 6;
            int lineEnd = b.x() + b.w();
            if (lineEnd - lineStart > 4) {
                MenuPainter.box(lineStart, textY + 3, lineEnd - lineStart, 1)
                    .fill(a(p.accentSoft(), 0.8f))
                    .fade(0.0f, 0.9f)
                    .draw(graphics);
            }
        }
    }

    private String pageLabel() {
        return (currentPage + 1) + " / " + totalPages;
    }

    private int pageIndicatorWidth() {
        if (totalPages > PAGER_MAX_DOTS) {
            return this.font.width(pageLabel());
        }
        return (totalPages - 1) * (PAGE_DOT + PAGE_DOT_GAP) + PAGE_DOT_ACTIVE;
    }

    private void drawPageIndicator(GuiGraphics graphics) {
        MenuPalette p = palette;
        int navY = panelY + panelH - m.panelPadding() - m.pagerHeight();
        int centerX = panelX + panelW / 2;
        if (totalPages > PAGER_MAX_DOTS) {
            String label = pageLabel();
            graphics.drawString(this.font, label, centerX - this.font.width(label) / 2,
                navY + (m.pagerHeight() - 8) / 2, opaque(p.textMuted()), false);
            return;
        }

        int dot = PAGE_DOT;
        int gap = PAGE_DOT_GAP;
        float x = centerX - pageIndicatorWidth() / 2.0f;
        float y = navY + (m.pagerHeight() - dot) / 2.0f;
        for (int page = 0; page < totalPages; page++) {
            boolean current = page == currentPage;
            int w = current ? PAGE_DOT_ACTIVE : dot;
            MenuPainter.Box box = MenuPainter.box(x, y, w, dot)
                .radius(2.0f)
                .fill(current ? opaque(p.accent()) : a(p.accentSoft(), 0.7f));
            if (current) {
                box.glow(a(p.glow(), 0.5f), 3.0f);
            }
            box.draw(graphics);
            x += w + gap;
        }
    }

    private void drawRadial(GuiGraphics graphics, int mouseX, int mouseY, float intro) {
        RadialGeometry geometry = radialGeometry;
        radialTruncatedTooltips.clear();
        if (geometry == null) {
            return;
        }
        int count = pageEntries.size();
        int hovered = radialIndexAt(mouseX, mouseY);
        for (int i = 0; i < radialHover.length; i++) {
            radialHover[i] = approach(radialHover[i], i == hovered ? 1.0f : 0.0f, HOVER_RATE);
        }
        if (count == 0) {
            drawEmptyEntriesHint(graphics, geometry.centerX(), geometry.centerY());
            return;
        }

        MenuPalette p = palette;
        MenuPainter.ring(graphics, geometry.centerX(), geometry.centerY(), geometry.innerRadius(),
            geometry.outerRadius(), count, radialHover, p, intro);

        int labelRadius = radialLabelRadius(geometry);
        int maxTextWidth = Math.max(36, sectorLabelWidth(geometry, count));
        for (int i = 0; i < count; i++) {
            double mid = (radialStartAngle(i, count) + radialEndAngle(i, count)) * 0.5;
            float push = i < radialHover.length ? radialHover[i] * 1.5f : 0.0f;
            int labelX = geometry.centerX() + (int) Math.round(Math.cos(mid) * (labelRadius + push));
            int labelY = geometry.centerY() + (int) Math.round(Math.sin(mid) * (labelRadius + push));

            Component fullLabel = i < pageIndices.size() ? labelFor(pageIndices.get(i)) : pageEntries.get(i).label();
            Component fitted = fittedRadialLabel(fullLabel, maxTextWidth);
            if (!fitted.getString().equals(fullLabel.getString())) {
                radialTruncatedTooltips.put(i, fullLabel);
            }
            float appear = Mth.clamp(intro * 1.7f - (i / (float) count) * 0.7f, 0.0f, 1.0f);
            if (appear < 0.05f) {
                continue;
            }
            float lit = i < radialHover.length ? radialHover[i] : 0.0f;
            int textColor = (Math.round(appear * 255.0f) << 24) | (mix(opaque(p.text()), opaque(p.textBright()), lit) & 0xFFFFFF);
            int textWidth = this.font.width(fitted);
            graphics.drawString(this.font, fitted, labelX - textWidth / 2, labelY - 4, textColor, false);
        }

        float focus = hovered >= 0 ? 1.0f : 0.0f;
        int core = mix(opaque(p.accentSoft()), opaque(p.accent()), focus);
        MenuPainter.diamond(graphics, geometry.centerX(), geometry.centerY(), 5.0f + focus,
            a(core, intro), a(p.glow(), (0.4f + 0.3f * focus) * intro), 6.0f);
    }

    private void renderRadialLabelTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        if (menu.layout() != MenuPayload.Layout.RADIAL || radialTruncatedTooltips.isEmpty()) {
            return;
        }
        int hovered = radialIndexAt(mouseX, mouseY);
        if (hovered >= 0) {
            Component tooltip = radialTruncatedTooltips.get(hovered);
            if (tooltip != null) {
                drawTooltip(graphics, tooltip, mouseX, mouseY);
            }
        }
    }

    private void drawEmptyEntriesHint(GuiGraphics graphics, int centerX, int centerY) {
        String hint = "No entries";
        graphics.drawString(this.font, hint, centerX - this.font.width(hint) / 2, centerY - 4,
            opaque(palette.textMuted()), false);
    }

    private void drawField(GuiGraphics graphics, int x, int y, int w, int h, float hover, float focus) {
        MenuPalette p = palette;
        int idle = mix(a(p.accentSoft(), 0.32f), a(p.accentSoft(), 0.8f), hover);
        MenuPainter.box(x, y, w, h)
            .radius(3.0f)
            .fill(a(p.inkDeep(), 0.88f), a(p.field(), 0.7f))
            .border(mix(idle, opaque(p.accent()), focus))
            .glow(a(p.glow(), 0.22f * focus), 4.0f)
            .draw(graphics);
    }

    private void drawRaised(GuiGraphics graphics, int x, int y, int w, int h, float hover, float press, float sheen, float dim) {
        MenuPalette p = palette;
        float lit = Math.max(hover, press);
        int top = mix(opaque(p.actionHi()), opaque(p.accent()), 0.18f * hover);
        int bottom = mix(opaque(p.action()), opaque(p.actionHi()), 0.45f * hover);

        MenuPainter.box(x, y + 1, w, h)
            .radius(3.0f)
            .fill(a(0x000000, 0.6f * dim))
            .draw(graphics);
        MenuPainter.box(x, y, w, h)
            .radius(3.0f)
            .fill(withAlpha(top, 0.95f * dim), withAlpha(bottom, 0.95f * dim))
            .border(mix(a(p.accent(), 0.7f * dim), opaque(p.accent()), lit))
            .topHighlight(0.9f)
            .glow(a(p.glow(), (0.3f * hover + 0.5f * press) * dim), 6.0f)
            .innerLight((0.08f + 0.12f * hover + 0.3f * press) * dim)
            .sheen(sheen)
            .draw(graphics);
    }

    private static int withAlpha(int argb, float alpha) {
        return a(argb & 0xFFFFFF, alpha);
    }

    private static void drawChevron(GuiGraphics graphics, int cx, int cy, int direction, int color) {
        if (Math.abs(direction) == 1) {
            int s = direction;
            for (int i = -2; i <= 2; i++) {
                int x = cx + s * (1 - Math.abs(i)) - (s > 0 ? 0 : 1);
                graphics.fill(x, cy + i, x + 1, cy + i + 1, color);
                graphics.fill(x - s, cy + i, x - s + 1, cy + i + 1, color);
            }
            return;
        }
        int s = direction > 0 ? -1 : 1;
        graphics.fill(cx - 1, cy, cx + 2, cy + 1, color);
        graphics.fill(cx, cy + s, cx + 1, cy + s + 1, color);
    }

    private int drawLabel(GuiGraphics graphics, Component label, int x, int y, int maxWidth, int color, boolean hovered) {
        return drawLabel(graphics, label, x, y, maxWidth, color, hovered, false);
    }

    private int drawLabel(GuiGraphics graphics, Component label, int x, int y, int maxWidth, int color, boolean hovered, boolean shadow) {
        if (maxWidth <= 0) {
            return 0;
        }
        int width = this.font.width(label);
        if (width <= maxWidth) {
            graphics.drawString(this.font, label, x, y, color, shadow);
            return width;
        }
        String cut = fitTextWithEllipsis(label.getString(), maxWidth);
        graphics.drawString(this.font, cut, x, y, color, shadow);
        if (hovered) {
            pendingTooltip = label;
        }
        return this.font.width(cut);
    }

    private void drawLabelCentered(GuiGraphics graphics, Component label, int centerX, int y, int maxWidth, int color, boolean hovered, boolean shadow) {
        int width = Math.min(this.font.width(label), maxWidth);
        if (this.font.width(label) > maxWidth) {
            width = this.font.width(fitTextWithEllipsis(label.getString(), maxWidth));
        }
        drawLabel(graphics, label, centerX - width / 2, y, maxWidth, color, hovered, shadow);
    }

    private Component fittedRadialLabel(Component label, int width) {
        int maxTextWidth = Math.max(24, width - 14);
        String raw = label.getString();
        if (this.font.width(raw) <= maxTextWidth) {
            return label;
        }
        return Component.literal(fitTextWithEllipsis(raw, maxTextWidth));
    }

    private String fitTextWithEllipsis(String raw, int maxTextWidth) {
        if (this.font.width(raw) <= maxTextWidth) {
            return raw;
        }

        String ellipsis = "...";
        int allowed = Math.max(6, maxTextWidth - this.font.width(ellipsis));
        return this.font.plainSubstrByWidth(raw, allowed) + ellipsis;
    }

    private float approach(float current, float target, float rate) {
        return current + (target - current) * Math.min(1.0f, frameDelta * rate);
    }

    private boolean keyboardFocused(AbstractWidget widget) {
        return widget.isFocused() && this.minecraft != null && this.minecraft.getLastInputType().isKeyboard();
    }

    private static int opaque(int rgb) {
        return 0xFF000000 | rgb;
    }

    private double radialStartAngle(int index, int count) {
        return (-Math.PI / 2.0) + (Math.PI * 2.0 * index / count);
    }

    private double radialEndAngle(int index, int count) {
        return (-Math.PI / 2.0) + (Math.PI * 2.0 * (index + 1) / count);
    }

    private int radialLabelRadius(RadialGeometry geometry) {
        return geometry.innerRadius() + ((geometry.outerRadius() - geometry.innerRadius()) / 2);
    }

    private int sectorLabelWidth(RadialGeometry geometry, int count) {
        double halfSweep = Math.PI / count;
        double arcHalfWidth = Math.sin(halfSweep) * radialLabelRadius(geometry);
        int radialInset = geometry.outerRadius() - geometry.innerRadius() - 8;
        return Math.max(42, Math.min((int) Math.floor(arcHalfWidth * 2.0), radialInset * 2));
    }

    private int radialIndexAt(double mouseX, double mouseY) {
        RadialGeometry geometry = radialGeometry;
        int count = pageEntries.size();
        if (geometry == null || count == 0) {
            return -1;
        }

        double dx = mouseX - geometry.centerX();
        double dy = mouseY - geometry.centerY();
        double distanceSq = (dx * dx) + (dy * dy);
  
        double outer = geometry.outerRadius() + (classic ? 0.0 : 2.0);
        if (distanceSq < (geometry.innerRadius() * geometry.innerRadius()) || distanceSq > outer * outer) {
            return -1;
        }

        double angle = Math.atan2(dy, dx) + (Math.PI / 2.0);
        if (angle < 0.0) {
            angle += Math.PI * 2.0;
        }
        int index = (int) Math.floor(angle / ((Math.PI * 2.0) / count));
        return Mth.clamp(index, 0, count - 1);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (dismissing()) {
            return true;
        }
        if (menu.layout() == MenuPayload.Layout.RADIAL && button == 0) {
            int hovered = radialIndexAt(mouseX, mouseY);
            if (hovered >= 0 && hovered < pageEntries.size()) {
                selectEntry(pageEntries.get(hovered));
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }
}
