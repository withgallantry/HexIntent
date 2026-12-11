package com.bluup.manifestation.client.equation_synth;

import com.bluup.manifestation.client.menu.ui.MenuPainter;
import com.bluup.manifestation.client.menu.ui.MenuPalette;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.function.BooleanSupplier;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;


final class SynthWidgets {

    static final MenuPalette P = MenuPalette.RITUAL;
    static final int ERROR = 0xFF6B7A;
    static final int OK = 0x8FE3B0;
    private static final float HOVER_RATE = 12.0f;


    static float frameDelta = 1.0f / 60.0f;

    private SynthWidgets() {
    }

    static int opaque(int rgb) {
        return 0xFF000000 | (rgb & 0xFFFFFF);
    }

    static int a(int rgb, float alpha) {
        return MenuPalette.a(rgb, alpha);
    }

    static int mix(int from, int to, float t) {
        return MenuPalette.mix(from, to, t);
    }

    static float approach(float current, float target, float rate) {
        float step = Math.min(1.0f, frameDelta * rate);
        return current + (target - current) * step;
    }

    static Font font() {
        return Minecraft.getInstance().font;
    }

    static void drawField(GuiGraphics g, int x, int y, int w, int h, float hover, float focus, boolean error) {
        int idle = mix(a(P.accentSoft(), 0.32f), a(P.accentSoft(), 0.8f), hover);
        int border = error ? opaque(ERROR) : mix(idle, opaque(P.accent()), focus);
        int glow = error ? a(ERROR, 0.25f) : a(P.glow(), 0.22f * focus);
        MenuPainter.box(x, y, w, h)
            .radius(3.0f)
            .fill(a(P.inkDeep(), 0.88f), a(P.field(), 0.7f))
            .border(border)
            .glow(glow, 4.0f)
            .draw(g);
    }

    static void drawRaised(GuiGraphics g, int x, int y, int w, int h, float hover, float press, float dim, boolean primary) {
        float lit = Math.max(hover, press);
        int baseTop = primary ? mix(opaque(P.actionHi()), opaque(P.accent()), 0.25f) : opaque(P.actionHi());
        int baseBottom = primary ? opaque(P.actionHi()) : opaque(P.action());
        int top = mix(baseTop, opaque(P.accent()), 0.18f * hover);
        int bottom = mix(baseBottom, opaque(P.actionHi()), 0.45f * hover);
        MenuPainter.box(x, y + 1, w, h).radius(3.0f).fill(a(0x000000, 0.6f * dim)).draw(g);
        MenuPainter.box(x, y, w, h)
            .radius(3.0f)
            .fill(a(top, 0.95f * dim), a(bottom, 0.95f * dim))
            .border(mix(a(P.accent(), 0.7f * dim), opaque(P.accent()), lit))
            .topHighlight(0.9f)
            .glow(a(P.glow(), ((primary ? 0.25f : 0.0f) + 0.3f * hover + 0.5f * press) * dim), 6.0f)
            .innerLight((0.08f + 0.12f * hover + 0.3f * press) * dim)
            .draw(g);
    }

    static void drawCentered(GuiGraphics g, Component text, int cx, int y, int maxWidth, int color) {
        Font font = font();
        String s = fit(text.getString(), maxWidth);
        g.drawString(font, s, cx - font.width(s) / 2, y, color, false);
    }

    static String fit(String text, int maxWidth) {
        Font font = font();
        if (font.width(text) <= maxWidth) {
            return text;
        }
        String ellipsis = "...";
        return font.plainSubstrByWidth(text, Math.max(0, maxWidth - font.width(ellipsis))) + ellipsis;
    }

    static class SynthButton extends Button {
        private final boolean primary;
        float hover;
        float press;

        SynthButton(int x, int y, int w, int h, Component label, boolean primary, OnPress onPress) {
            super(x, y, w, h, label, onPress, DEFAULT_NARRATION);
            this.primary = primary;
        }

        @Override
        public void onPress() {
            press = 1.0f;
            super.onPress();
        }

        @Override
        public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            hover = approach(hover, this.active && isHoveredOrFocused() ? 1.0f : 0.0f, HOVER_RATE);
            press = Math.max(0.0f, press - frameDelta * 3.0f);
            float dim = this.active ? 1.0f : 0.4f;
            drawRaised(g, getX(), getY(), width, height, hover, press, dim, primary);
            int color = this.active ? opaque(P.textBright()) : a(P.textMuted(), 0.7f);
            drawCentered(g, getMessage(), getX() + width / 2, getY() + (height - 8) / 2, width - 8, color);
        }
    }

    static class ToggleChip extends Button {
        private final BooleanSupplier selected;
        float hover;
        float lit;

        ToggleChip(int x, int y, int w, int h, Component label, BooleanSupplier selected, OnPress onPress) {
            super(x, y, w, h, label, onPress, DEFAULT_NARRATION);
            this.selected = selected;
            this.lit = selected.getAsBoolean() ? 1.0f : 0.0f;
        }

        @Override
        public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            boolean on = selected.getAsBoolean();
            hover = approach(hover, this.active && isHoveredOrFocused() ? 1.0f : 0.0f, HOVER_RATE);
            lit = approach(lit, on ? 1.0f : 0.0f, HOVER_RATE);
            int x = getX();
            int y = getY();
            MenuPainter.box(x, y, width, height)
                .radius(3.0f)
                .fill(
                    mix(a(P.inkDeep(), 0.7f), a(P.actionHi(), 0.95f), lit),
                    mix(a(P.field(), 0.6f), a(P.action(), 0.95f), lit)
                )
                .border(mix(mix(a(P.accentSoft(), 0.35f), a(P.accentSoft(), 0.85f), hover), opaque(P.accent()), lit))
                .glow(a(P.glow(), 0.35f * lit), 5.0f)
                .topHighlight(0.6f * lit)
                .innerLight(0.1f * lit)
                .draw(g);
            int color = mix(mix(opaque(P.textMuted()), opaque(P.text()), hover), opaque(P.textBright()), lit);
            drawCentered(g, getMessage(), x + width / 2, y + (height - 8) / 2, width - 6, color);
        }
    }

    static int pageFill() {
        return opaque(mix(opaque(P.ink()), opaque(P.surface()), 0.32f));
    }

    static int pageBorder() {
        return a(P.accentSoft(), 0.95f);
    }

    static void drawPage(GuiGraphics g, int x, int y, int w, int h) {
        MenuPainter.box(x, y + 1, w, h).radius(5.0f).fill(a(0x000000, 0.4f)).draw(g);
        MenuPainter.box(x, y, w, h)
            .radius(5.0f)
            .fill(pageFill(), opaque(mix(opaque(P.ink()), opaque(P.inkDeep()), 0.4f)))
            .border(pageBorder())
            .innerLight(0.05f)
            .draw(g);
    }


    static class TabButton extends Button {
        private final BooleanSupplier selected;
        private final int pageTop;
        float hover;
        float lit;

        TabButton(int x, int y, int w, int h, int pageTop, Component label, BooleanSupplier selected, OnPress onPress) {
            super(x, y, w, h, label, onPress, DEFAULT_NARRATION);
            this.selected = selected;
            this.pageTop = pageTop;
            this.lit = selected.getAsBoolean() ? 1.0f : 0.0f;
        }

        @Override
        public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            boolean on = selected.getAsBoolean();
            hover = approach(hover, isHoveredOrFocused() ? 1.0f : 0.0f, HOVER_RATE);
            lit = approach(lit, on ? 1.0f : 0.0f, HOVER_RATE);
            int x = getX();
            int w = width;
            int top = on ? getY() : getY() + 3 - Math.round(hover);
            int overlap = 6;

            if (on) {
                MenuPainter.box(x, top, w, pageTop - top + overlap)
                    .radius(4.0f)
                    .fill(mix(pageFill(), opaque(P.surfaceHi()), 0.25f), pageFill())
                    .border(pageBorder())
                    .topHighlight(0.9f)
                    .draw(g);
                
                MenuPainter.box(x + 1, pageTop - 1, w - 2, overlap + 1).fill(pageFill()).draw(g);
                MenuPainter.box(x + 4, top + 1, w - 8, 2)
                    .radius(1.0f)
                    .fill(opaque(P.accent()))
                    .glow(a(P.glow(), 0.45f * lit), 4.0f)
                    .draw(g);
            } else {
                MenuPainter.box(x, top, w, pageTop - top + overlap)
                    .radius(4.0f)
                    .fill(
                        mix(a(P.inkDeep(), 0.92f), a(P.surface(), 0.92f), 0.35f * hover),
                        a(P.inkDeep(), 0.95f)
                    )
                    .border(mix(a(P.accentSoft(), 0.45f), a(P.accentSoft(), 0.85f), hover))
                    .draw(g);
            
                MenuPainter.box(x - 1, pageTop, w + 2, overlap + 1).fill(pageFill()).draw(g);
                MenuPainter.box(x - 1, pageTop, w + 2, 1).fill(pageBorder()).draw(g);
            }

            int color = on ? opaque(P.textBright()) : mix(opaque(P.textMuted()), opaque(P.text()), hover);
            int textY = top + (pageTop - top - 8) / 2 + (on ? 1 : 0);
            drawCentered(g, getMessage(), x + w / 2, textY, w - 6, color);
        }
    }


    static class Swatch extends Button {
        private final java.util.function.IntSupplier rgb;
        private final BooleanSupplier selected;
        float hover;

        Swatch(int x, int y, int w, int h, java.util.function.IntSupplier rgb, BooleanSupplier selected, Component narration, OnPress onPress) {
            super(x, y, w, h, narration, onPress, DEFAULT_NARRATION);
            this.rgb = rgb;
            this.selected = selected;
        }

        @Override
        public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            hover = approach(hover, isHoveredOrFocused() ? 1.0f : 0.0f, HOVER_RATE);
            boolean on = selected.getAsBoolean();
            int color = opaque(rgb.getAsInt());
            MenuPainter.box(getX(), getY(), width, height)
                .radius(3.0f)
                .fill(color, mix(color, 0xFF000000, 0.25f))
                .border(on ? opaque(P.textBright()) : mix(a(P.accentSoft(), 0.7f), opaque(P.accent()), hover))
                .glow(a(rgb.getAsInt(), 0.25f + 0.35f * Math.max(hover, on ? 1.0f : 0.0f)), 5.0f)
                .topHighlight(0.8f)
                .draw(g);
        }
    }

    static class Field extends EditBox {
        private final String prefix;
        private final int prefixWidth;
        boolean error;
        float hover;
        float focus;

        Field(int x, int y, int w, int h, String prefix, Component narration) {
            super(font(), x + prefixWidthFor(prefix), y, w - prefixWidthFor(prefix), h, narration);
            this.prefix = prefix;
            this.prefixWidth = prefixWidthFor(prefix);
            setTextColor(opaque(P.text()));
            setTextColorUneditable(opaque(P.textMuted()));
        }

        private static int prefixWidthFor(String prefix) {
            return prefix.isEmpty() ? 0 : font().width(prefix) + 7;
        }

        int frameX() {
            return getX() - prefixWidth;
        }

        int frameWidth() {
            return width + prefixWidth;
        }

        @Override
        public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            if (!isVisible()) {
                return;
            }
            boolean overFrame = mouseX >= frameX() && mouseX < frameX() + frameWidth() && mouseY >= getY() && mouseY < getY() + height;
            hover = approach(hover, overFrame ? 1.0f : 0.0f, HOVER_RATE);
            focus = approach(focus, isFocused() ? 1.0f : 0.0f, HOVER_RATE);
            drawField(g, frameX(), getY(), frameWidth(), height, hover, focus, error);
            if (prefixWidth > 0) {
                int prefixColor = error ? opaque(ERROR) : mix(opaque(P.accentSoft()), opaque(P.accent()), Math.max(focus, hover * 0.5f));
                g.drawString(font(), prefix, frameX() + 5, getY() + (height - 8) / 2, prefixColor, false);
            }

            int fullWidth = this.width;
            setBordered(false);
            this.width = fullWidth - 8;
            g.pose().pushPose();
            g.pose().translate(4.0f, (this.height - 8) / 2, 0.0f);
            try {
                super.renderWidget(g, mouseX, mouseY, partialTick);
            } finally {
                g.pose().popPose();
                this.width = fullWidth;
                setBordered(true);
            }
        }
    }

  
    static class Slider extends AbstractSliderButton {
        private final String label;
        private final double min;
        private final double max;
        private final DoubleFunction<String> format;
        private final DoubleConsumer onChange;
        private float hover;

        Slider(int x, int y, int w, int h, String label, double min, double max, double value,
               DoubleFunction<String> format, DoubleConsumer onChange) {
            super(x, y, w, h, Component.empty(), normalize(min, max, value));
            this.label = label;
            this.min = min;
            this.max = max;
            this.format = format;
            this.onChange = onChange;
            updateMessage();
        }

        private static double normalize(double min, double max, double value) {
            return Mth.clamp((value - min) / (max - min), 0.0, 1.0);
        }

        double actual() {
            return Mth.lerp(this.value, min, max);
        }

        @Override
        protected void updateMessage() {
            setMessage(Component.literal(label + ": " + format.apply(actual())));
        }

        @Override
        protected void applyValue() {
            onChange.accept(actual());
        }

        @Override
        public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            hover = approach(hover, this.active && isHoveredOrFocused() ? 1.0f : 0.0f, HOVER_RATE);
            int x = getX();
            int y = getY();
            int w = width;
            int h = height;
            drawField(g, x, y, w, h, hover, 0.0f, false);
            float knobX = x + 4.0f + (float) this.value * (w - 8);
            MenuPainter.box(x, y, w, h)
                .radius(3.0f)
                .fill(a(P.accentSoft(), 0.42f + 0.12f * hover), a(P.accentSoft(), 0.22f + 0.1f * hover))
                .clipX(knobX - x)
                .draw(g);
            MenuPainter.box(knobX - 1.0f, y + 3, 2.0f, h - 6)
                .radius(1.0f)
                .fill(opaque(P.accent()))
                .glow(a(P.glow(), 0.35f + 0.35f * hover), 4.0f)
                .draw(g);
            Font font = font();
            int textY = y + (h - 8) / 2;
            String valueText = format.apply(actual());
            int textColor = mix(opaque(P.text()), opaque(P.textBright()), hover);
            g.drawString(font, valueText, x + w - 6 - font.width(valueText), textY, textColor, false);
            g.drawString(font, fit(label, w - 18 - font.width(valueText)), x + 6, textY, textColor, false);
        }
    }
}
