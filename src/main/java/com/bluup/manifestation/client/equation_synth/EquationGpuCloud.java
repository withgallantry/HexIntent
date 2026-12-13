package com.bluup.manifestation.client.equation_synth;

import com.bluup.manifestation.common.equation.EquationParticleConfig;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.ShaderInstance;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;


public final class EquationGpuCloud implements AutoCloseable {

    public static final class Draw {
        public float originX;
        public float originY;
        public float originZ;
        public float fitX;
        public float fitY;
        public float fitZ;
        public float fitScale = 1.0f;
        public float pointHalfSize = 0.07f;
        public float animTicks;
        public float animSpeed = 1.0f;
        public String preset = "rotate";
        public float equationTicks;
        public float alpha = 1.0f;
        public int sampleStep = 1;
        public int samplePhase;
        public float drift;
        public float jitter;
    }

    @Nullable
    private VertexBuffer vbo;
    @Nullable
    private EquationParticleConfig config;
    private long fingerprint;
    private int maxPoints;
    private int pointCount;

    public boolean prepare(EquationParticleConfig config, long fingerprint, int maxPoints) {
        if (!EquationShaderLibrary.worldGpuAvailable() || EquationShaderLibrary.worldShader(config) == null) {
            return false;
        }
        if (vbo == null || this.config == null || this.fingerprint != fingerprint || this.maxPoints != maxPoints) {
            BufferBuilder builder = Tesselator.getInstance().getBuilder();
            builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_TEX);
            int count = EquationShaderLibrary.writeParameterQuads(builder, config, maxPoints);
            BufferBuilder.RenderedBuffer rendered = builder.end();
            if (vbo == null) {
                vbo = new VertexBuffer(VertexBuffer.Usage.STATIC);
            }
            vbo.bind();
            vbo.upload(rendered);
            VertexBuffer.unbind();
            this.pointCount = count;
            this.config = config;
            this.fingerprint = fingerprint;
            this.maxPoints = maxPoints;
        }
        return pointCount > 0;
    }

    public int pointCount() {
        return pointCount;
    }

    public void draw(Matrix4f pose, Draw d) {
        EquationParticleConfig cfg = config;
        if (vbo == null || cfg == null || pointCount <= 0) {
            return;
        }
        ShaderInstance shader = EquationShaderLibrary.worldShader(cfg);
        if (shader == null) {
            return;
        }
        shader.safeGetUniform("EqFit").set(d.fitX, d.fitY, d.fitZ, d.fitScale);
        shader.safeGetUniform("EqOrigin").set(d.originX, d.originY, d.originZ, d.pointHalfSize);
        shader.safeGetUniform("EqAnim").set(d.animTicks, Math.max(0.1f, d.animSpeed),
            (float) EquationPreviewRenderer.presetIndex(d.preset), d.equationTicks);
        shader.safeGetUniform("EqParams").set(d.alpha, 0.0f, (float) Math.max(1, d.sampleStep), (float) Math.max(0, d.samplePhase));
        shader.safeGetUniform("EqMotion").set(d.drift, d.jitter, 0.0f, 0.0f);

        Matrix4f modelView = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(pose);
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        vbo.bind();
        vbo.drawWithShader(modelView, RenderSystem.getProjectionMatrix(), shader);
        VertexBuffer.unbind();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }

    @Override
    public void close() {
        if (vbo != null) {
            vbo.close();
            vbo = null;
        }
        config = null;
        pointCount = 0;
    }
}
