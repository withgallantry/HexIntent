package com.bluup.manifestation.client.menu.ui;

import com.bluup.manifestation.common.menu.MenuEntry;
import com.bluup.manifestation.common.menu.MenuPayload;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

import java.util.List;

final class ClassicMenuArt {

    static final int INTRO_TRACE_TICKS = 12;
    private static final int INK_REVEAL_TICKS = 18;
    private static final int RADIAL_FILL_STEPS = 28;
    private static final double RADIAL_GAP_RADIANS = Math.toRadians(4.0);
    private static final int RADIAL_HOVER_SPARK_COUNT = 12;
    private static final int RADIAL_HOVER_SPARK_TRAIL = 2;

    record Slot(MenuEntry entry, Component label, int x, int y, int w, int h) {
        boolean contains(int px, int py) {
            return px >= x && px < x + w && py >= y && py < y + h;
        }
    }

    private final MenuPayload.Theme theme;
    private final Font font;
    private int animTick;
    private int screenWidth;
    private int screenHeight;

    ClassicMenuArt(MenuPayload.Theme theme, Font font) {
        this.theme = theme;
        this.font = font;
    }

    void beginFrame(int animTick, int screenWidth, int screenHeight) {
        this.animTick = animTick;
        this.screenWidth = screenWidth;
        this.screenHeight = screenHeight;
    }

    int themed(int ritual, int scholar) {
        return theme == MenuPayload.Theme.RITUAL ? ritual : scholar;
    }

    String revealText(String full, int delay) {
        if (full.isEmpty() || animTick <= delay) {
            return "";
        }
        float p = Mth.clamp((animTick - delay) / (float) INK_REVEAL_TICKS, 0.0f, 1.0f);
        int chars = (int) Math.ceil(full.length() * p);
        return chars <= 0 ? "" : full.substring(0, Math.min(chars, full.length()));
    }

    void drawArcanePanel(GuiGraphics graphics, int panelX, int panelY, int panelWidth, int panelHeight, float pulse) {
        int glowAlpha = 24 + (int) (40 * pulse);
        int glow = (glowAlpha << 24) | themed(0x8C5DFF, 0x4FC7FF);

        graphics.fill(panelX - 5, panelY - 5, panelX + panelWidth + 5, panelY + panelHeight + 5, glow);
        graphics.fill(panelX - 2, panelY - 2, panelX + panelWidth + 2, panelY + panelHeight + 2, themed(0x3F221436, 0x3F122A37));

        graphics.fill(panelX, panelY, panelX + panelWidth, panelY + panelHeight, themed(0xD0130D1F, 0xD00D1B2B));
        graphics.fill(panelX + 3, panelY + 3, panelX + panelWidth - 3, panelY + panelHeight - 3, themed(0xCC1E1433, 0xCC142A3D));

        int borderA = themed(0xFF9E79FF, 0xFF7DD8FF);
        int borderB = themed(0xFF5D3AA1, 0xFF316F92);
        graphics.fill(panelX, panelY, panelX + panelWidth, panelY + 1, borderA);
        graphics.fill(panelX, panelY + panelHeight - 1, panelX + panelWidth, panelY + panelHeight, borderA);
        graphics.fill(panelX, panelY, panelX + 1, panelY + panelHeight, borderA);
        graphics.fill(panelX + panelWidth - 1, panelY, panelX + panelWidth, panelY + panelHeight, borderA);

        graphics.fill(panelX + 1, panelY + 1, panelX + panelWidth - 1, panelY + 2, borderB);
        graphics.fill(panelX + 1, panelY + panelHeight - 2, panelX + panelWidth - 1, panelY + panelHeight - 1, borderB);
        graphics.fill(panelX + 1, panelY + 1, panelX + 2, panelY + panelHeight - 1, borderB);
        graphics.fill(panelX + panelWidth - 2, panelY + 1, panelX + panelWidth - 1, panelY + panelHeight - 1, borderB);

        int notch = themed(0xFFBCA6FF, 0xFFB6EDFF);
        drawCornerNotch(graphics, panelX, panelY, 6, notch);
        drawCornerNotch(graphics, panelX + panelWidth, panelY, 6, notch);
        drawCornerNotch(graphics, panelX, panelY + panelHeight, 6, notch);
        drawCornerNotch(graphics, panelX + panelWidth, panelY + panelHeight, 6, notch);
    }

    void drawOpeningTrace(GuiGraphics graphics, int panelX, int panelY, int panelWidth, int panelHeight, float progress, float pulse) {
        if (progress <= 0.0f) {
            return;
        }

        int cx = panelX + panelWidth / 2;
        int cy = panelY + panelHeight / 2;
        int radius = Math.min(panelWidth, panelHeight) / 2 + 10;

        int[] xs = new int[6];
        int[] ys = new int[6];
        for (int i = 0; i < 6; i++) {
            double angle = Math.toRadians((60.0 * i) - 30.0);
            xs[i] = cx + (int) Math.round(Math.cos(angle) * radius);
            ys[i] = cy + (int) Math.round(Math.sin(angle) * radius);
        }

        float tracedSegments = progress * 6.0f;
        int glowAlpha = 35 + (int) (80 * pulse);
        int lineAlpha = 95 + (int) (120 * progress);
        int glowColor = (glowAlpha << 24) | themed(0xC99CFF, 0x94E7FF);
        int lineColor = (lineAlpha << 24) | themed(0xF0DEFF, 0xD8F6FF);

        for (int seg = 0; seg < 6; seg++) {
            float segAmount = Mth.clamp(tracedSegments - seg, 0.0f, 1.0f);
            if (segAmount <= 0.0f) {
                continue;
            }
            int next = (seg + 1) % 6;
            int x2 = Math.round(Mth.lerp(segAmount, xs[seg], xs[next]));
            int y2 = Math.round(Mth.lerp(segAmount, ys[seg], ys[next]));
            drawPixelLine(graphics, xs[seg], ys[seg], x2, y2, glowColor, 1);
            drawPixelLine(graphics, xs[seg], ys[seg], x2, y2, lineColor, 0);
        }

        int coreAlpha = 45 + (int) (120 * progress);
        int coreColor = (coreAlpha << 24) | themed(0xD4BAFF, 0xB8ECFF);
        graphics.fill(cx - 1, cy - 1, cx + 2, cy + 2, coreColor);
    }

    void drawLivingGlyphPerimeter(GuiGraphics graphics, int panelX, int panelY, int panelWidth, int panelHeight, float pulse) {
        int alpha = 55 + (int) (50 * pulse);
        int color = (alpha << 24) | themed(0xD3B6FF, 0xA8EBFF);
        drawPerimeterRunes(graphics, panelX - 3, panelY - 3, panelWidth + 6, panelHeight + 6, color, true);
        drawPerimeterRunes(graphics, panelX - 5, panelY - 5, panelWidth + 10, panelHeight + 10, color & 0x88FFFFFF, false);
    }

    private void drawPerimeterRunes(GuiGraphics graphics, int x, int y, int w, int h, int color, boolean clockwise) {
        int stride = 6;
        int perimeter = (w * 2) + (h * 2);
        int offset = clockwise ? animTick * 2 : -animTick * 2;

        for (int d = 0; d < perimeter; d += stride) {
            int moved = Math.floorMod(d + offset, perimeter);
            int px;
            int py;
            if (moved < w) {
                px = x + moved;
                py = y;
            } else if (moved < w + h) {
                px = x + w;
                py = y + (moved - w);
            } else if (moved < (w * 2) + h) {
                px = x + w - (moved - (w + h));
                py = y + h;
            } else {
                px = x;
                py = y + h - (moved - ((w * 2) + h));
            }

            int gate = (px * 17 + py * 13 + animTick * 9) & 7;
            if (gate <= 2) {
                continue;
            }
            graphics.fill(px, py, px + 1, py + 1, color);
            if ((gate & 1) == 0) {
                graphics.fill(px - 1, py, px, py + 1, color & 0x66FFFFFF);
            }
        }
    }

    void drawSigils(GuiGraphics graphics, int panelX, int panelY, int panelWidth, int panelHeight, float pulse) {
        int sigilColor = ((70 + (int) (40 * pulse)) << 24) | themed(0xC7A2FF, 0x98E4FF);
        int crossColor = ((120 + (int) (60 * pulse)) << 24) | themed(0xE8D6FF, 0xCDF5FF);
        drawSigil(graphics, panelX - 10, panelY - 10, sigilColor, crossColor);
        drawSigil(graphics, panelX + panelWidth + 10, panelY - 10, sigilColor, crossColor);
        drawSigil(graphics, panelX - 10, panelY + panelHeight + 10, sigilColor, crossColor);
        drawSigil(graphics, panelX + panelWidth + 10, panelY + panelHeight + 10, sigilColor, crossColor);
    }

    private void drawSigil(GuiGraphics graphics, int cx, int cy, int ringColor, int coreColor) {
        int[] sprite = {
            0b0011100,
            0b0100010,
            0b1001001,
            0b1010101,
            0b1001001,
            0b0100010,
            0b0011100
        };
        for (int row = 0; row < sprite.length; row++) {
            for (int col = 0; col < 7; col++) {
                if ((sprite[row] & (1 << (6 - col))) != 0) {
                    graphics.fill(cx - 3 + col, cy - 3 + row, cx - 2 + col, cy - 2 + row, ringColor);
                }
            }
        }
        graphics.fill(cx - 1, cy - 1, cx + 1, cy + 1, coreColor);
    }

    private void drawCornerNotch(GuiGraphics graphics, int x, int y, int size, int color) {
        int sx = x < screenWidth / 2 ? 1 : -1;
        int sy = y < screenHeight / 2 ? 1 : -1;
        for (int i = 0; i < size; i++) {
            int x1 = x + (sx > 0 ? i : -i - 1);
            int y1 = y + (sy > 0 ? i : -i - 1);
            graphics.fill(x1, y, x1 + 1, y + sy, color);
            graphics.fill(x, y1, x + sx, y1 + 1, color);
        }
    }

    void drawTitle(GuiGraphics graphics, String title, int panelX, int panelY, int panelWidth, int padding, float pulse) {
        String titleText = revealText(title, 2);
        int titleWidth = font.width(titleText);
        int titleY = panelY + padding;
        int titleX = panelX + (panelWidth - titleWidth) / 2;

        int dividerY = titleY + font.lineHeight + 3;
        int glowAlpha = 38 + (int) (30 * pulse);
        int dividerGlow = (glowAlpha << 24) | themed(0xA06BFF, 0x6FC8FF);
        graphics.fill(panelX + padding + 8, dividerY, panelX + panelWidth - padding - 8, dividerY + 1, dividerGlow);
        graphics.fill(panelX + panelWidth / 2 - 1, dividerY - 2, panelX + panelWidth / 2 + 2, dividerY + 3, themed(0xCCBDA1FF, 0xCCAEF2FF));

        graphics.drawString(font, titleText, titleX, titleY, themed(0xFFEBDFFF, 0xFFDFF5FF), true);
    }

    void drawPageLabel(GuiGraphics graphics, int currentPage, int totalPages, int panelX, int panelWidth, int navY) {
        String label = revealText("Page " + (currentPage + 1) + "/" + totalPages, 14);
        int labelX = panelX + (panelWidth - font.width(label)) / 2;
        graphics.drawString(font, label, labelX, navY + 6, themed(0xE7D7FF, 0xD9F4FF), false);
    }

    void drawIntroVeil(GuiGraphics graphics, int panelX, int panelY, int panelWidth, int panelHeight, float progress) {
        if (progress >= 1.0f) {
            return;
        }
        int veilAlpha = (int) (88 * (1.0f - progress));
        int veil = (veilAlpha << 24) | themed(0x1E1034, 0x0E2A3B);
        graphics.fill(panelX + 2, panelY + 2, panelX + panelWidth - 2, panelY + panelHeight - 2, veil);
    }

    void drawEmptyEntriesHint(GuiGraphics graphics, int panelX, int panelY, int panelWidth, int panelHeight) {
        String hint = "No entries";
        int x = panelX + (panelWidth - font.width(hint)) / 2;
        int y = panelY + (panelHeight / 2) - (font.lineHeight / 2);
        graphics.drawString(font, hint, x, y, themed(0xCBBBE2, 0xB2D8E8), false);
    }

    void drawEntryBackplates(GuiGraphics graphics, List<Slot> slots) {
        for (Slot slot : slots) {
            MenuEntry entry = slot.entry();
            int x = slot.x();
            int y = slot.y();
            int w = slot.w();
            int h = slot.h();

            int base = entry.isSection()
                ? themed(0x442A1A49, 0x44162F45)
                : entry.isSelectList()
                    ? themed(0x66302A5A, 0x661E3D61)
                : entry.isCheckbox()
                    ? themed(0x66334F34, 0x66224A2F)
                : entry.isNumericInput()
                    ? themed(0x66303251, 0x66253A52)
                : entry.isDropdown()
                    ? themed(0x6630405F, 0x66223F63)
                : entry.isInput()
                    ? themed(0x663A2A57, 0x66233C57)
                    : themed(0x55331752, 0x55274E66);
            int frame = entry.isSection()
                ? themed(0xFFD8B2FF, 0xFFB7EAFF)
                : entry.isSelectList()
                    ? themed(0xFF98B6FF, 0xFF8ED8FF)
                : entry.isCheckbox()
                    ? themed(0xFFA4E3A0, 0xFF89DDA3)
                : entry.isNumericInput()
                    ? themed(0xFF9BB6FF, 0xFF9ACFFB)
                : entry.isDropdown()
                    ? themed(0xFF92BFFF, 0xFF89DAFF)
                : entry.isInput()
                    ? themed(0xFF7FB8FF, 0xFF94E4FF)
                    : themed(0xFFC59BFF, 0xFF8FCFFF);
            int rune = entry.isSection()
                ? themed(0xAAA97BFF, 0xAA8EDCFF)
                : entry.isSelectList()
                    ? themed(0xAA9DBBFF, 0xAA8ED9FF)
                : entry.isCheckbox()
                    ? themed(0xAA9FE39A, 0xAA87DEA1)
                : entry.isNumericInput()
                    ? themed(0xAA9FB7FF, 0xAA9AD0FA)
                : entry.isDropdown()
                    ? themed(0xAA9CC5FF, 0xAA9BE7FF)
                : entry.isInput()
                    ? themed(0xAA9BD3FF, 0xAACAF1FF)
                    : themed(0xAADDCCFF, 0xAA9AE8FF);

            graphics.fill(x - 1, y - 1, x + w + 1, y + h + 1, base);
            graphics.fill(x - 1, y - 1, x + w + 1, y, frame);
            graphics.fill(x - 1, y + h, x + w + 1, y + h + 1, frame);
            graphics.fill(x - 1, y - 1, x, y + h + 1, frame);
            graphics.fill(x + w, y - 1, x + w + 1, y + h + 1, frame);

            int midY = y + h / 2;
            if (entry.isSection()) {
                graphics.fill(x + 4, midY, x + w - 4, midY + 1, rune);
            } else {
                graphics.fill(x + 4, midY, x + 8, midY + 1, rune);
                graphics.fill(x + w - 8, midY, x + w - 4, midY + 1, rune);
            }
        }
    }

    void drawSectionLabels(GuiGraphics graphics, List<Slot> slots) {
        for (Slot slot : slots) {
            if (!slot.entry().isSection()) {
                continue;
            }
            int tx = slot.x() + 8;
            int ty = slot.y() + (slot.h() - font.lineHeight) / 2;
            graphics.drawString(font, slot.label(), tx, ty, themed(0xFFE8D0FF, 0xFFD9F4FF), true);

            int lineY = slot.y() + slot.h() / 2;
            int lineStart = tx + Math.min(font.width(slot.label()) + 8, slot.w() - 16);
            int lineEnd = slot.x() + slot.w() - 8;
            if (lineEnd > lineStart) {
                graphics.fill(lineStart, lineY, lineEnd, lineY + 1, themed(0x88D8B8FF, 0x88A8E8FF));
            }
        }
    }

    void drawRuneLinks(GuiGraphics graphics, List<Slot> slots, float pulse) {
        Slot activeSection = null;
        int lineAlpha = 40 + (int) (50 * pulse);
        int linkColor = (lineAlpha << 24) | themed(0xCFAAFF, 0xA6E8FF);

        for (Slot slot : slots) {
            if (slot.entry().isSection()) {
                activeSection = slot;
                continue;
            }
            if (activeSection == null) {
                continue;
            }
            int sx = activeSection.x() + 8;
            int sy = activeSection.y() + activeSection.h() - 2;
            int ex = slot.x() + 8;
            int ey = slot.y() + (slot.h() / 2);
            drawPixelLine(graphics, sx, sy, ex, ey, linkColor, 0);
            graphics.fill(ex - 1, ey - 1, ex + 1, ey + 1, themed(0x99E0C4FF, 0x99AFE9FF));
        }
    }

    void drawHoverShimmer(GuiGraphics graphics, List<Slot> slots, int mouseX, int mouseY, float pulse) {
        for (Slot slot : slots) {
            if (slot.entry().isSection() || !slot.contains(mouseX, mouseY)) {
                continue;
            }
            int shimmerAlpha = 35 + (int) (45 * pulse);
            int shimmer = (shimmerAlpha << 24) | themed(0xE4C3FF, 0xA6EAFF);

            int cycle = slot.w() + 12;
            int sweepX = slot.x() - 6 + animTick % cycle;
            int x0 = Math.max(slot.x(), sweepX);
            int x1 = Math.min(slot.x() + slot.w(), sweepX + 8);
            if (x1 > x0) {
                graphics.fill(x0, slot.y() - 1, x1, slot.y() + slot.h() + 1, shimmer);
            }

            int frameAlpha = 85 + (int) (80 * pulse);
            int frame = (frameAlpha << 24) | themed(0xB285FF, 0x84DFFF);
            int x = slot.x();
            int y = slot.y();
            int w = slot.w();
            int h = slot.h();
            graphics.fill(x - 2, y - 2, x + w + 2, y - 1, frame);
            graphics.fill(x - 2, y + h + 1, x + w + 2, y + h + 2, frame);
            graphics.fill(x - 2, y - 2, x - 1, y + h + 2, frame);
            graphics.fill(x + w + 1, y - 2, x + w + 2, y + h + 2, frame);
        }
    }

    void drawSelectListFrame(GuiGraphics graphics, int x, int y, int w, int h) {
        int edge = themed(0xFF9DC8FF, 0xFF8EE8FF);
        graphics.fill(x, y, x + w, y + h, themed(0xAA1B122D, 0xAA11303E));
        graphics.fill(x, y, x + w, y + 1, edge);
        graphics.fill(x, y + h - 1, x + w, y + h, edge);
        graphics.fill(x, y, x + 1, y + h, edge);
        graphics.fill(x + w - 1, y, x + w, y + h, edge);
    }

    void drawSelectListRow(GuiGraphics graphics, int x, int rowY, int w, int rowHeight, String fittedText, boolean selected, boolean inRange) {
        int rowColor = selected ? themed(0xAA3A2B67, 0xAA245F7E) : themed(0x5530254A, 0x55304B59);
        graphics.fill(x + 1, rowY + 1, x + w - 1, rowY + rowHeight - 1, rowColor);
        if (inRange) {
            graphics.drawString(font, fittedText, x + 4, rowY + 6, themed(0xFFE2D6FF, 0xFFD2F3FF), false);
        }
    }

    static String selectPrefix(boolean selected, boolean multi) {
        return selected ? (multi ? "[x] " : "> ") : (multi ? "[ ] " : "  ");
    }

    void drawSelectListEmpty(GuiGraphics graphics, int x, int y, int w, int rowHeight) {
        String emptyLabel = "(empty)";
        int emptyX = x + (w - font.width(emptyLabel)) / 2;
        int emptyY = y + (rowHeight - font.lineHeight) / 2 + 1;
        graphics.drawString(font, emptyLabel, emptyX, emptyY, themed(0xBFB5D8, 0xA7CFE0), false);
    }

    void drawSelectListScrollbar(GuiGraphics graphics, int railX, int y, int h, int thumbY, int thumbH) {
        graphics.fill(railX, y + 2, railX + 2, y + h - 2, themed(0x77443062, 0x77407086));
        graphics.fill(railX, thumbY, railX + 2, thumbY + thumbH, themed(0xFFC1A2FF, 0xFF9DEBFF));
    }

    void drawRadialSectors(
        GuiGraphics graphics,
        int centerX,
        int centerY,
        int outerRadius,
        int innerRadius,
        List<Component> labels,
        int hovered,
        float pulse,
        int currentPage,
        int totalPages
    ) {
        int count = labels.size();
        if (count == 0) {
            return;
        }

        int labelRadius = innerRadius + ((outerRadius - innerRadius) / 2);
        for (int i = 0; i < count; i++) {
            double start = (-Math.PI / 2.0) + (Math.PI * 2.0 * i / count) + RADIAL_GAP_RADIANS;
            double end = (-Math.PI / 2.0) + (Math.PI * 2.0 * (i + 1) / count) - RADIAL_GAP_RADIANS;
            boolean isHovered = i == hovered;
            int arcSegments = Math.max(RADIAL_FILL_STEPS, (int) Math.ceil(Math.abs(end - start) * outerRadius * 0.30));

            int fillAlpha = isHovered ? 132 + (int) (48 * pulse) : 62 + (int) (18 * pulse);
            int frameAlpha = isHovered ? 218 + (int) (30 * pulse) : 118 + (int) (20 * pulse);
            int fill = (fillAlpha << 24) | themed(0x43235D, 0x15394D);
            int frame = (frameAlpha << 24) | themed(0xE1B7FF, 0x9DE8FF);
            int glow = (((isHovered ? 120 : 46) + (int) (32 * pulse)) << 24) | themed(0xA872FF, 0x5FD3FF);
            int hoverFill = ((Math.min(235, fillAlpha + 52)) << 24) | themed(0x6A338E, 0x1B5D7A);

            drawRadialBand(graphics, centerX, centerY, innerRadius, outerRadius, start, end, fill, arcSegments);
            if (isHovered) {
                drawRadialBand(graphics, centerX, centerY, innerRadius, outerRadius, start, end, hoverFill, arcSegments);
            }

            drawArcStroke(graphics, centerX, centerY, outerRadius, start, end, frame, isHovered ? 1 : 0);
            drawArcStroke(graphics, centerX, centerY, innerRadius, start, end, isHovered ? frame : (frame & 0x88FFFFFF), 0);
            if (isHovered) {
                drawArcStroke(graphics, centerX, centerY, outerRadius + 1, start, end, glow, 1);
                drawHoveredSegmentSparks(graphics, centerX, centerY, innerRadius, outerRadius, start, end, pulse);
            }

            for (double edge : new double[] {start, end}) {
                drawPixelLine(
                    graphics,
                    centerX + (int) Math.round(Math.cos(edge) * innerRadius),
                    centerY + (int) Math.round(Math.sin(edge) * innerRadius),
                    centerX + (int) Math.round(Math.cos(edge) * outerRadius),
                    centerY + (int) Math.round(Math.sin(edge) * outerRadius),
                    frame,
                    isHovered ? 1 : 0
                );
            }

            double mid = (start + end) * 0.5;
            int labelX = centerX + (int) Math.round(Math.cos(mid) * labelRadius);
            int labelY = centerY + (int) Math.round(Math.sin(mid) * labelRadius);
            Component label = labels.get(i);
            int textWidth = font.width(label);
            int textColor = isHovered ? themed(0xFFF6EBFF, 0xFFF1FFFF) : themed(0xFFE3D0FF, 0xFFD7F4FF);
            if (isHovered) {
                int padX = 4;
                int padY = 2;
                int backing = ((86 + (int) (42 * pulse)) << 24) | themed(0x2A1836, 0x103447);
                int backingEdge = ((160 + (int) (40 * pulse)) << 24) | themed(0xE0B9FF, 0x8CE7FF);
                int left = labelX - (textWidth / 2) - padX;
                int right = labelX + (textWidth / 2) + padX;
                int top = labelY - (font.lineHeight / 2) - padY;
                int bottom = labelY + (font.lineHeight / 2) + padY;
                graphics.fill(left, top, right, bottom, backing);
                graphics.fill(left, top, right, top + 1, backingEdge);
                graphics.fill(left, bottom - 1, right, bottom, backingEdge);
            }
            graphics.drawString(font, label, labelX - (textWidth / 2), labelY - (font.lineHeight / 2), textColor, true);
        }

        int coreAlpha = 78 + (int) (28 * pulse);
        int core = (coreAlpha << 24) | themed(0x25142E, 0x0F2B34);
        graphics.fill(centerX - innerRadius + 3, centerY - innerRadius + 3, centerX + innerRadius - 3, centerY + innerRadius - 3, core);
        if (totalPages > 1) {
            graphics.drawCenteredString(font, Component.literal((currentPage + 1) + "/" + totalPages),
                centerX, centerY + 8, themed(0xDAB8FF, 0xB7ECFF));
        }
    }

    private void drawHoveredSegmentSparks(GuiGraphics graphics, int cx, int cy, int inner, int outer, double start, double end, float pulse) {
        double sweep = end - start;
        if (sweep <= 0.0) {
            return;
        }

        int baseAlpha = 128 + (int) (72 * pulse);
        int bright = (Math.min(255, baseAlpha + 50) << 24) | themed(0xF4D6FF, 0xD9F7FF);
        int tail = ((baseAlpha / 2) << 24) | themed(0xB987FF, 0x88DCFF);
        float phase = (animTick & 1023) * 0.067f;

        for (int i = 0; i < RADIAL_HOVER_SPARK_COUNT; i++) {
            float seed = i * 0.731f;
            float drift = (phase + seed) - (float) Math.floor(phase + seed);
            double angle = start + (drift * sweep);
            double radialBias = 0.70 + 0.24 * Math.sin((phase * 2.2f) + seed * 4.1f);
            int radius = inner + (int) Math.round((outer - inner) * radialBias);

            int px = cx + (int) Math.round(Math.cos(angle) * radius);
            int py = cy + (int) Math.round(Math.sin(angle) * radius);
            graphics.fill(px, py, px + 1, py + 1, bright);

            for (int t = 1; t <= RADIAL_HOVER_SPARK_TRAIL; t++) {
                int tx = cx + (int) Math.round(Math.cos(angle - (0.018 * t)) * radius);
                int ty = cy + (int) Math.round(Math.sin(angle - (0.018 * t)) * radius);
                graphics.fill(tx, ty, tx + 1, ty + 1, tail);
            }
        }
    }

    private void drawRadialBand(GuiGraphics graphics, int cx, int cy, int inner, int outer, double start, double end, int color, int segments) {
        int steps = Math.max(4, segments);
        Matrix4f matrix = graphics.pose().last().pose();
        float a = ((color >>> 24) & 0xFF) / 255.0f;
        float r = ((color >>> 16) & 0xFF) / 255.0f;
        float g = ((color >>> 8) & 0xFF) / 255.0f;
        float b = (color & 0xFF) / 255.0f;

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i < steps; i++) {
            double a0 = Mth.lerp(i / (double) steps, start, end);
            double a1 = Mth.lerp((i + 1) / (double) steps, start, end);
            float ix0 = cx + (float) (Math.cos(a0) * inner);
            float iy0 = cy + (float) (Math.sin(a0) * inner);
            float ox0 = cx + (float) (Math.cos(a0) * outer);
            float oy0 = cy + (float) (Math.sin(a0) * outer);
            float ix1 = cx + (float) (Math.cos(a1) * inner);
            float iy1 = cy + (float) (Math.sin(a1) * inner);
            float ox1 = cx + (float) (Math.cos(a1) * outer);
            float oy1 = cy + (float) (Math.sin(a1) * outer);

            builder.vertex(matrix, ix0, iy0, 0.0f).color(r, g, b, a).endVertex();
            builder.vertex(matrix, ox0, oy0, 0.0f).color(r, g, b, a).endVertex();
            builder.vertex(matrix, ix1, iy1, 0.0f).color(r, g, b, a).endVertex();
            builder.vertex(matrix, ix1, iy1, 0.0f).color(r, g, b, a).endVertex();
            builder.vertex(matrix, ox0, oy0, 0.0f).color(r, g, b, a).endVertex();
            builder.vertex(matrix, ox1, oy1, 0.0f).color(r, g, b, a).endVertex();
        }
        BufferUploader.drawWithShader(builder.end());
        RenderSystem.disableBlend();
    }

    private void drawArcStroke(GuiGraphics graphics, int cx, int cy, int radius, double start, double end, int color, int thickness) {
        int steps = Math.max(14, (int) Math.ceil(Math.abs(end - start) * radius * 0.85));
        for (int i = 0; i <= steps; i++) {
            double angle = Mth.lerp(i / (double) steps, start, end);
            int px = cx + (int) Math.round(Math.cos(angle) * radius);
            int py = cy + (int) Math.round(Math.sin(angle) * radius);
            graphics.fill(px - thickness, py - thickness, px + thickness + 1, py + thickness + 1, color);
        }
    }

    private void drawPixelLine(GuiGraphics graphics, int x1, int y1, int x2, int y2, int color, int thickness) {
        int steps = Math.max(Math.abs(x2 - x1), Math.abs(y2 - y1));
        if (steps == 0) {
            graphics.fill(x1 - thickness, y1 - thickness, x1 + thickness + 1, y1 + thickness + 1, color);
            return;
        }
        for (int i = 0; i <= steps; i++) {
            float t = i / (float) steps;
            int px = Math.round(Mth.lerp(t, x1, x2));
            int py = Math.round(Mth.lerp(t, y1, y2));
            graphics.fill(px - thickness, py - thickness, px + thickness + 1, py + thickness + 1, color);
        }
    }
}
