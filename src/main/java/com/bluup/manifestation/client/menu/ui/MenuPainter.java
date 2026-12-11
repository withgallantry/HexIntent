package com.bluup.manifestation.client.menu.ui;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

public final class MenuPainter {

    private static final Box BOX = new Box();
    private static float time;

    private MenuPainter() {
    }

    public static void setTime(float seconds) {
        time = seconds;
    }

    public static Box box(float x, float y, float w, float h) {
        return BOX.reset(x, y, w, h);
    }

    public static void diamond(GuiGraphics graphics, float cx, float cy, float size, int color, int glow, float glowSize) {
        if (MenuShaders.rect() == null) {
            int r = Math.max(1, Math.round(size * 0.7f));
            int x = Math.round(cx);
            int y = Math.round(cy);
            for (int i = -r; i <= r; i++) {
                int span = r - Math.abs(i);
                graphics.fill(x - span, y + i, x + span + 1, y + i + 1, color);
            }
            return;
        }
        graphics.pose().pushPose();
        graphics.pose().translate(cx, cy, 0.0f);
        graphics.pose().mulPose(Axis.ZP.rotationDegrees(45.0f));
        float half = size * 0.5f;
        box(-half, -half, size, size).radius(0.6f).fill(color).glow(glow, glowSize).draw(graphics);
        graphics.pose().popPose();
    }

    public static final class Box {
        private float x;
        private float y;
        private float w;
        private float h;
        private float radius;
        private int fillTop;
        private int fillBottom;
        private int border;
        private float borderWidth;
        private int glow;
        private float glowSize;
        private float aether;
        private float innerLight;
        private float sheen;
        private float trace;
        private float glint;
        private float clipX;
        private float fadeLeft;
        private float fadeRight;
        private float topHighlight;
        private float dissolve;

        private Box reset(float x, float y, float w, float h) {
            this.x = x;
            this.y = y;
            this.w = Math.max(0.0f, w);
            this.h = Math.max(0.0f, h);
            radius = 0.0f;
            fillTop = 0;
            fillBottom = 0;
            border = 0;
            borderWidth = 0.0f;
            glow = 0;
            glowSize = 0.0f;
            aether = 0.0f;
            innerLight = 0.0f;
            sheen = -1.0f;
            trace = 1.0f;
            glint = 0.0f;
            clipX = -1.0f;
            fadeLeft = 0.0f;
            fadeRight = 0.0f;
            topHighlight = 0.0f;
            dissolve = 0.0f;
            return this;
        }

        public Box radius(float r) {
            radius = r;
            return this;
        }

        public Box fill(int color) {
            return fill(color, color);
        }

        public Box fill(int top, int bottom) {
            fillTop = top;
            fillBottom = bottom;
            return this;
        }

        public Box border(int color) {
            border = color;
            borderWidth = 1.0f;
            return this;
        }

        public Box glow(int color, float size) {
            glow = color;
            glowSize = size;
            return this;
        }

        public Box aether(float strength) {
            aether = strength;
            return this;
        }

        public Box innerLight(float strength) {
            innerLight = strength;
            return this;
        }

        public Box sheen(float position) {
            sheen = position;
            return this;
        }

        public Box trace(float progress) {
            trace = progress;
            return this;
        }

        public Box glint(float strength) {
            glint = strength;
            return this;
        }

        public Box clipX(float localX) {
            clipX = Math.max(0.0f, localX);
            return this;
        }

        public Box fade(float left, float right) {
            fadeLeft = left;
            fadeRight = right;
            return this;
        }

        public Box topHighlight(float strength) {
            topHighlight = strength;
            return this;
        }

        public Box dissolve(float amount) {
            dissolve = Mth.clamp(amount, 0.0f, 1.0f);
            return this;
        }

        public void draw(GuiGraphics graphics) {
            if (w <= 0.0f || h <= 0.0f || dissolve >= 1.0f) {
                return;
            }
            ShaderInstance shader = MenuShaders.rect();
            if (shader == null) {
                drawFlat(graphics);
                return;
            }

            graphics.flush();
            shader.safeGetUniform("Box").set(w, h, radius, borderWidth);
            setColor(shader, "FillTop", fillTop);
            setColor(shader, "FillBottom", fillBottom);
            setColor(shader, "BorderColor", border);
            setColor(shader, "GlowColor", glow);
            shader.safeGetUniform("Effects").set(time, glowSize, aether, innerLight);
            shader.safeGetUniform("Effects2").set(sheen, trace, glint, clipX);
            shader.safeGetUniform("Effects3").set(fadeLeft, topHighlight, fadeRight, dissolve);

            float m = glowSize > 0.0f ? glowSize + 1.0f : 1.0f;
            drawQuad(graphics, shader, x - m, y - m, x + w + m, y + h + m, -m, -m, w + m, h + m);
        }

        private void drawFlat(GuiGraphics graphics) {
            int x0 = Math.round(x);
            int y0 = Math.round(y);
            int x1 = Math.round(x + (clipX >= 0.0f ? Math.min(clipX, w) : w));
            int y1 = Math.round(y + h);
            if (dissolve > 0.5f) {
                return;
            }
            if ((fillTop >>> 24) != 0 || (fillBottom >>> 24) != 0) {
                graphics.fillGradient(x0, y0, x1, y1, fillTop, fillBottom);
            }
            if ((border >>> 24) != 0 && borderWidth > 0.0f && trace >= 1.0f) {
                graphics.fill(x0, y0, x1, y0 + 1, border);
                graphics.fill(x0, y1 - 1, x1, y1, border);
                graphics.fill(x0, y0 + 1, x0 + 1, y1 - 1, border);
                graphics.fill(x1 - 1, y0 + 1, x1, y1 - 1, border);
            }
        }
    }

    static void ring(
        GuiGraphics graphics,
        float cx,
        float cy,
        float inner,
        float outer,
        int count,
        float[] hover,
        MenuPalette palette,
        float intro
    ) {
        int fill = MenuPalette.a(palette.surface(), 0.62f);
        int hoverFill = MenuPalette.a(palette.surfaceHi(), 0.92f);
        int border = MenuPalette.a(palette.accent(), 0.85f);
        int glow = MenuPalette.a(palette.glow(), 0.45f);

        ShaderInstance shader = MenuShaders.ring();
        if (shader == null) {
            drawFlatRing(graphics, cx, cy, inner, outer, count, hover, fill, hoverFill);
            return;
        }

        graphics.flush();
        shader.safeGetUniform("Ring").set(inner, outer, (float) Math.max(1, count), 2.0f);
        shader.safeGetUniform("HoverA").set(at(hover, 0), at(hover, 1), at(hover, 2), at(hover, 3));
        shader.safeGetUniform("HoverB").set(at(hover, 4), at(hover, 5), at(hover, 6), at(hover, 7));
        setColor(shader, "FillColor", fill);
        setColor(shader, "HoverColor", hoverFill);
        setColor(shader, "BorderColor", border);
        setColor(shader, "GlowColor", glow);
        setColor(shader, "Backdrop", MenuPalette.a(palette.inkDeep(), 0.78f));
        shader.safeGetUniform("Effects").set(time, intro, 3.0f, 0.0f);

        float m = outer + 26.0f;
        drawQuad(graphics, shader, cx - m, cy - m, cx + m, cy + m, -m, -m, m, m);
    }

    public static void sigil(GuiGraphics graphics, float cx, float cy, float radius, float appear, float hexagram, MenuPalette palette) {
        ShaderInstance shader = MenuShaders.sigil();
        if (shader == null || appear <= 0.0f) {
            return;
        }
        graphics.flush();
        shader.safeGetUniform("Sigil").set(radius, time, appear, hexagram);
        setColor(shader, "SigilColor", MenuPalette.a(palette.accent(), 0.42f));
        setColor(shader, "GlowColor", MenuPalette.a(palette.glow(), 0.5f));

        float m = radius + 26.0f;
        Matrix4f matrix = graphics.pose().last().pose();
        RenderSystem.setShader(() -> shader);
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        builder.vertex(matrix, cx - m, cy - m, 0.0f).uv(-m, -m).endVertex();
        builder.vertex(matrix, cx - m, cy + m, 0.0f).uv(-m, m).endVertex();
        builder.vertex(matrix, cx + m, cy + m, 0.0f).uv(m, m).endVertex();
        builder.vertex(matrix, cx + m, cy - m, 0.0f).uv(m, -m).endVertex();
        BufferUploader.drawWithShader(builder.end());
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }

    private static float at(float[] values, int index) {
        return index < values.length ? values[index] : 0.0f;
    }

    private static void setColor(ShaderInstance shader, String name, int argb) {
        shader.safeGetUniform(name).set(
            ((argb >>> 16) & 0xFF) / 255.0f,
            ((argb >>> 8) & 0xFF) / 255.0f,
            (argb & 0xFF) / 255.0f,
            ((argb >>> 24) & 0xFF) / 255.0f
        );
    }

    private static void drawQuad(
        GuiGraphics graphics,
        ShaderInstance shader,
        float x0, float y0, float x1, float y1,
        float u0, float v0, float u1, float v1
    ) {
        Matrix4f matrix = graphics.pose().last().pose();
        RenderSystem.setShader(() -> shader);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();

        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        builder.vertex(matrix, x0, y0, 0.0f).uv(u0, v0).endVertex();
        builder.vertex(matrix, x0, y1, 0.0f).uv(u0, v1).endVertex();
        builder.vertex(matrix, x1, y1, 0.0f).uv(u1, v1).endVertex();
        builder.vertex(matrix, x1, y0, 0.0f).uv(u1, v0).endVertex();
        BufferUploader.drawWithShader(builder.end());
        RenderSystem.disableBlend();
    }

    private static void drawFlatRing(
        GuiGraphics graphics,
        float cx,
        float cy,
        float inner,
        float outer,
        int count,
        float[] hover,
        int fill,
        int hoverFill
    ) {
        if (count <= 0) {
            return;
        }
        Matrix4f matrix = graphics.pose().last().pose();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        double gap = count > 1 ? Math.toRadians(1.5) : 0.0;
        for (int i = 0; i < count; i++) {
            int color = MenuPalette.mix(fill, hoverFill, at(hover, i));
            float a = ((color >>> 24) & 0xFF) / 255.0f;
            float r = ((color >>> 16) & 0xFF) / 255.0f;
            float g = ((color >>> 8) & 0xFF) / 255.0f;
            float b = (color & 0xFF) / 255.0f;
            double start = -Math.PI / 2.0 + Math.PI * 2.0 * i / count + gap;
            double end = -Math.PI / 2.0 + Math.PI * 2.0 * (i + 1) / count - gap;
            int steps = Math.max(8, (int) Math.ceil((end - start) * outer * 0.25));
            for (int s = 0; s < steps; s++) {
                double a0 = Mth.lerp(s / (double) steps, start, end);
                double a1 = Mth.lerp((s + 1) / (double) steps, start, end);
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
        }
        BufferUploader.drawWithShader(builder.end());
        RenderSystem.disableBlend();
    }
}
