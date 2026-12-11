package com.bluup.manifestation.client.equation_synth;

import com.bluup.manifestation.Manifestation;
import com.bluup.manifestation.client.ManifestationClientLimits;
import com.bluup.manifestation.client.menu.ui.MenuPalette;
import com.bluup.manifestation.common.equation.EquationParticleConfig;
import com.bluup.manifestation.common.equation.EquationParticleGenerator;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.util.List;


final class EquationPreviewRenderer implements AutoCloseable {

    static final String[] PRESETS = {"rotate", "spin_bob", "bob", "pulse", "orbit", "static"};
    static final float DEFAULT_YAW = (float) Math.toRadians(38.0);
    static final float DEFAULT_PITCH = (float) Math.toRadians(26.0);

    private static final String BACKDROP = "manifestation_equation_backdrop";

    float yaw = DEFAULT_YAW;
    float pitch = DEFAULT_PITCH;
    float zoom = 1.0f;

    @Nullable
    private ShaderInstance pointShader;
    @Nullable
    private String pointShaderKey;
    private boolean pointShaderEvaluates;
    @Nullable
    private ShaderInstance backdrop;
    private boolean backdropFailed;

    @Nullable
    private VertexBuffer vbo;
    private int pointCount;
    private boolean cpuFallback;
    @Nullable
    private String lastShaderError;

    private Fit fit = Fit.UNIT;

    record Fit(float cx, float cy, float cz, float radius, double sizeX, double sizeY, double sizeZ) {
        static final Fit UNIT = new Fit(0, 0, 0, 1, 0, 0, 0);
    }

    boolean hasGeometry() {
        return vbo != null && pointCount > 0 && pointShader != null;
    }

    boolean usingCpuFallback() {
        return cpuFallback;
    }

    @Nullable
    String lastShaderError() {
        return lastShaderError;
    }

    Fit fit() {
        return fit;
    }

    void resetCamera() {
        yaw = DEFAULT_YAW;
        pitch = DEFAULT_PITCH;
        zoom = 1.0f;
    }

    void setShape(EquationParticleConfig config, List<EquationParticleGenerator.GeneratedPoint> sampled, Fit fit) {
        this.fit = fit;
        String key = EquationShaderLibrary.formulaKey(config);

        if (!key.equals(pointShaderKey)) {
            ShaderInstance next = null;
            try {
                next = EquationShaderLibrary.compile(EquationShaderLibrary.Variant.PREVIEW,
                    EquationShaderLibrary.formula(config));
                lastShaderError = null;
            } catch (Exception e) {
                lastShaderError = e.getMessage();
                Manifestation.LOGGER.warn("Manifestation: equation preview shader failed, using CPU fallback", e);
            }
            if (next != null) {
                replaceShader(next, key, true);
            } else if (pointShader == null || pointShaderEvaluates) {
                ShaderInstance passthrough = null;
                try {
                    passthrough = EquationShaderLibrary.compile(EquationShaderLibrary.Variant.PREVIEW, null);
                } catch (Exception e) {
                    Manifestation.LOGGER.error("Manifestation: equation preview fallback shader failed", e);
                }
                replaceShader(passthrough, key, false);
            } else {
                pointShaderKey = key;
            }
        }

        cpuFallback = !pointShaderEvaluates;
        if (pointShaderEvaluates) {
            uploadParameters(config);
        } else {
            uploadPositions(sampled);
        }
    }

    void uploadPositions(List<EquationParticleGenerator.GeneratedPoint> points) {
        BufferBuilder builder = begin();
        int i = 0;
        for (EquationParticleGenerator.GeneratedPoint p : points) {
            Vec3 o = p.offset();
            Vec3 c = p.color();
            EquationShaderLibrary.quad(builder, (float) o.x, (float) o.y, (float) o.z, (float) c.x, (float) c.y, (float) c.z, i++);
        }
        upload(builder, i);
    }

    private void uploadParameters(EquationParticleConfig config) {
        BufferBuilder builder = begin();
        int count = EquationShaderLibrary.writeParameterQuads(builder, config, ManifestationClientLimits.MAX_EQUATION_POINTS_RENDER);
        upload(builder, count);
    }

    private static BufferBuilder begin() {
        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_TEX);
        return builder;
    }

    private void upload(BufferBuilder builder, int count) {
        BufferBuilder.RenderedBuffer rendered = builder.end();
        if (count == 0) {
            rendered.release();
            pointCount = 0;
            return;
        }
        if (vbo == null) {
            vbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
        }
        vbo.bind();
        vbo.upload(rendered);
        VertexBuffer.unbind();
        pointCount = count;
    }

    void renderBackdrop(GuiGraphics g, int x, int y, int w, int h, float seconds, MenuPalette p) {
        ShaderInstance shader = backdrop();
        if (shader == null) {
            g.fill(x, y, x + w, y + h, MenuPalette.a(p.inkDeep(), 0.92f));
            return;
        }
        float cx = w * 0.5f;
        float cy = h * 0.5f;
        float gizmoX = 22.0f;
        float gizmoY = h - 22.0f;
        float[] axes = gizmoAxes(13.0f);

        g.flush();
        shader.safeGetUniform("Box").set((float) w, (float) h, 4.0f, seconds);
        shader.safeGetUniform("View").set(yaw, pitch, pixelsPerUnit(w, h), -1.0f);
        shader.safeGetUniform("Center").set(cx, cy, 1.0f, 0.0f);
        setColor(shader, "BgInner", MenuPalette.a(MenuPalette.mix(p.ink() | 0xFF000000, p.surface() | 0xFF000000, 0.35f), 0.96f));
        setColor(shader, "BgOuter", MenuPalette.a(p.inkDeep(), 0.96f));
        setColor(shader, "GridColor", MenuPalette.a(p.accentSoft(), 0.75f));
        shader.safeGetUniform("GizmoA").set(gizmoX, gizmoY, gizmoX + axes[0], gizmoY + axes[1]);
        shader.safeGetUniform("GizmoB").set(gizmoX + axes[2], gizmoY + axes[3], gizmoX + axes[4], gizmoY + axes[5]);

        Matrix4f matrix = g.pose().last().pose();
        RenderSystem.setShader(() -> shader);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        builder.vertex(matrix, x, y, 0.0f).uv(0.0f, 0.0f).endVertex();
        builder.vertex(matrix, x, y + h, 0.0f).uv(0.0f, h).endVertex();
        builder.vertex(matrix, x + w, y + h, 0.0f).uv(w, h).endVertex();
        builder.vertex(matrix, x + w, y, 0.0f).uv(w, 0.0f).endVertex();
        BufferUploader.drawWithShader(builder.end());
        RenderSystem.disableBlend();
    }

    float[] gizmoAxes(float length) {
        float cy = (float) Math.cos(yaw);
        float sy = (float) Math.sin(yaw);
        float cp = (float) Math.cos(pitch);
        float sp = (float) Math.sin(pitch);
        return new float[] {
            cy * length, -sy * sp * length,
            0.0f, -cp * length,
            sy * length, cy * sp * length
        };
    }

    float pixelsPerUnit(int w, int h) {
        return Math.min(w, h) * 0.40f * zoom;
    }

    void renderPoints(GuiGraphics g, int x, int y, int w, int h, float animTicks, float equationTicks, float speed, String preset, float alpha) {
        ShaderInstance shader = pointShader;
        if (vbo == null || pointCount <= 0 || shader == null) {
            return;
        }
        float pointSize = 3.1f * (float) Math.max(0.75, Math.min(1.6, Math.sqrt(zoom)))
            * (float) Math.max(0.8, Math.min(1.35, Math.min(w, h) / 280.0));
        float brightness = (float) Math.max(0.24, Math.min(0.75, 0.75 * Math.sqrt(900.0 / pointCount))) * alpha;
        float invRadius = 1.0f / Math.max(1.0e-4f, fit.radius());

        g.flush();
        g.enableScissor(x, y, x + w, y + h);
        shader.safeGetUniform("EqView").set(yaw, pitch, pixelsPerUnit(w, h), pointSize);
        shader.safeGetUniform("EqFit").set(fit.cx(), fit.cy(), fit.cz(), invRadius);
        shader.safeGetUniform("EqScreen").set(x + w * 0.5f, y + h * 0.5f, animTicks, Math.max(0.1f, speed));
        shader.safeGetUniform("EqParams").set((float) presetIndex(preset), equationTicks, brightness, 0.0f);

        Matrix4f modelView = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(g.pose().last().pose());
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        vbo.bind();
        vbo.drawWithShader(modelView, RenderSystem.getProjectionMatrix(), shader);
        VertexBuffer.unbind();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        g.disableScissor();
    }

    static int presetIndex(String preset) {
        for (int i = 0; i < PRESETS.length; i++) {
            if (PRESETS[i].equals(preset)) {
                return i;
            }
        }
        return 0;
    }

    private static void setColor(ShaderInstance shader, String name, int argb) {
        shader.safeGetUniform(name).set(
            ((argb >>> 16) & 0xFF) / 255.0f,
            ((argb >>> 8) & 0xFF) / 255.0f,
            (argb & 0xFF) / 255.0f,
            ((argb >>> 24) & 0xFF) / 255.0f
        );
    }

    @Nullable
    private ShaderInstance backdrop() {
        if (backdrop == null && !backdropFailed) {
            try {
                backdrop = new ShaderInstance(Minecraft.getInstance().getResourceManager(), BACKDROP, DefaultVertexFormat.POSITION_TEX);
            } catch (Exception e) {
                backdropFailed = true;
                Manifestation.LOGGER.error("Manifestation: failed to load equation preview backdrop", e);
            }
        }
        return backdrop;
    }

    private void replaceShader(@Nullable ShaderInstance next, String key, boolean evaluates) {
        if (pointShader != null) {
            pointShader.close();
        }
        pointShader = next;
        pointShaderKey = key;
        pointShaderEvaluates = next != null && evaluates;
    }

    @Override
    public void close() {
        if (pointShader != null) {
            pointShader.close();
            pointShader = null;
        }
        pointShaderKey = null;
        if (backdrop != null) {
            backdrop.close();
            backdrop = null;
        }
        if (vbo != null) {
            vbo.close();
            vbo = null;
        }
        pointCount = 0;
    }
}
