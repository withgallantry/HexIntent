package com.bluup.manifestation.client.render;

import com.bluup.manifestation.Manifestation;
import com.bluup.manifestation.mixin.BlendModeAccessor;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.shaders.BlendMode;
import com.mojang.blaze3d.shaders.FogShape;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;

import java.util.ArrayList;
import java.util.List;

public final class CorridorPortalShader implements SimpleSynchronousResourceReloadListener {
    public static final float SHAPE_TEAR = 0.0f;
    public static final float SHAPE_THRESHOLD = 1.0f;

    private static final ResourceLocation ID = Manifestation.id("corridor_portal_shader");
    private static final String NAME = "manifestation_corridor_portal";
    private static final int MAX_DEFERRED = 64;

    @Nullable
    private static ShaderInstance shader;
    @Nullable
    private static VertexBuffer quad;

    private record Draw(
        Matrix4f modelView,
        Matrix4f projection,
        float halfWidth,
        float halfHeight,
        float margin,
        float shape,
        float ticks,
        float open,
        float rimReveal,
        float seed,
        int tintRgb,
        int accentRgb,
        float fogStart,
        float fogEnd,
        float[] fogColor,
        FogShape fogShape
    ) {
        float distanceSq() {
            float x = modelView.m30();
            float y = modelView.m31();
            float z = modelView.m32();
            return x * x + y * y + z * z;
        }
    }

    private static final List<Draw> DEFERRED = new ArrayList<>();

    private CorridorPortalShader() {
    }

    public static void register() {
        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(new CorridorPortalShader());
        WorldRenderEvents.START.register(context -> DEFERRED.clear());
    }

    public static boolean available() {
        if (shader == null) {
            return false;
        }
        return !IrisCompat.isShaderPackActive() || IrisCompat.finalPassHookActive();
    }

    public static void draw(
        Matrix4f pose,
        float halfWidth,
        float halfHeight,
        float margin,
        float shape,
        float ticks,
        float open,
        float rimReveal,
        float seed,
        int tintRgb,
        int accentRgb
    ) {
        if (shader == null || open <= 0.001f) {
            return;
        }
        boolean packActive = IrisCompat.isShaderPackActive();
        if (packActive && IrisCompat.isRenderingShadowPass()) {
            return;
        }

        float[] fogColor = RenderSystem.getShaderFogColor();
        Draw draw = new Draw(
            new Matrix4f(RenderSystem.getModelViewMatrix()).mul(pose),
            new Matrix4f(RenderSystem.getProjectionMatrix()),
            halfWidth,
            halfHeight,
            margin,
            shape,
            ticks,
            open,
            rimReveal,
            seed,
            tintRgb,
            accentRgb,
            RenderSystem.getShaderFogStart(),
            RenderSystem.getShaderFogEnd(),
            new float[] {fogColor[0], fogColor[1], fogColor[2], fogColor[3]},
            RenderSystem.getShaderFogShape()
        );

        if (packActive) {
            if (DEFERRED.size() < MAX_DEFERRED) {
                DEFERRED.add(draw);
            }
            return;
        }

        BlendMode blendMode = BlendModeAccessor.manifestation$getLastApplied();
        try {
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
            RenderSystem.disableCull();
            submit(draw);
        } finally {
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
            BlendModeAccessor.manifestation$setLastApplied(blendMode);
        }
    }

    static void flushDeferred() {
        if (DEFERRED.isEmpty()) {
            return;
        }
        if (shader == null) {
            DEFERRED.clear();
            return;
        }
        DEFERRED.sort((a, b) -> Float.compare(b.distanceSq(), a.distanceSq()));

        ShaderInstance previousShader = RenderSystem.getShader();
        BlendMode blendMode = BlendModeAccessor.manifestation$getLastApplied();
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean depthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        int srcRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB);
        int dstRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        int srcAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA);
        int dstAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        int program = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        float fogStart = RenderSystem.getShaderFogStart();
        float fogEnd = RenderSystem.getShaderFogEnd();
        float[] fogColor = RenderSystem.getShaderFogColor().clone();
        FogShape fogShape = RenderSystem.getShaderFogShape();
        try {
            Minecraft.getInstance().getMainRenderTarget().bindWrite(true);
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            for (Draw draw : DEFERRED) {
                submit(draw);
            }
        } catch (Throwable t) {
            Manifestation.LOGGER.error("Manifestation: deferred corridor portal draw failed", t);
        } finally {
            DEFERRED.clear();
            RenderSystem.setShaderFogStart(fogStart);
            RenderSystem.setShaderFogEnd(fogEnd);
            RenderSystem.setShaderFogColor(fogColor[0], fogColor[1], fogColor[2], fogColor[3]);
            RenderSystem.setShaderFogShape(fogShape);
            RenderSystem.setShader(() -> previousShader);
            if (blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
            if (depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
            if (cull) RenderSystem.enableCull(); else RenderSystem.disableCull();
            RenderSystem.depthMask(depthMask);
            RenderSystem.blendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
            BlendModeAccessor.manifestation$setLastApplied(blendMode);
            GlStateManager._glUseProgram(program);
        }
    }

    private static void submit(Draw draw) {
        ShaderInstance program = shader;
        if (program == null) {
            return;
        }
        VertexBuffer vbo = quad();

        program.safeGetUniform("PortalSize").set(draw.halfWidth(), draw.halfHeight(), draw.margin(), draw.shape());
        program.safeGetUniform("PortalAnim").set(draw.ticks(), draw.open(), draw.rimReveal(), draw.seed());
        program.safeGetUniform("PortalTint").set(r(draw.tintRgb()), g(draw.tintRgb()), b(draw.tintRgb()), 1.0f);
        program.safeGetUniform("PortalAccent").set(r(draw.accentRgb()), g(draw.accentRgb()), b(draw.accentRgb()), 1.0f);

        RenderSystem.setShaderFogStart(draw.fogStart());
        RenderSystem.setShaderFogEnd(draw.fogEnd());
        float[] fog = draw.fogColor();
        RenderSystem.setShaderFogColor(fog[0], fog[1], fog[2], fog[3]);
        RenderSystem.setShaderFogShape(draw.fogShape());

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        vbo.bind();
        vbo.drawWithShader(draw.modelView(), draw.projection(), program);
        VertexBuffer.unbind();
    }

    private static VertexBuffer quad() {
        VertexBuffer existing = quad;
        if (existing != null) {
            return existing;
        }
        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
        builder.vertex(-1.0, -1.0, 0.0).endVertex();
        builder.vertex(1.0, -1.0, 0.0).endVertex();
        builder.vertex(1.0, 1.0, 0.0).endVertex();
        builder.vertex(-1.0, 1.0, 0.0).endVertex();
        VertexBuffer created = new VertexBuffer(VertexBuffer.Usage.STATIC);
        created.bind();
        created.upload(builder.end());
        VertexBuffer.unbind();
        quad = created;
        return created;
    }

    private static float r(int rgb) {
        return ((rgb >> 16) & 0xFF) / 255.0f;
    }

    private static float g(int rgb) {
        return ((rgb >> 8) & 0xFF) / 255.0f;
    }

    private static float b(int rgb) {
        return (rgb & 0xFF) / 255.0f;
    }

    @Override
    public ResourceLocation getFabricId() {
        return ID;
    }

    @Override
    public void onResourceManagerReload(ResourceManager resourceManager) {
        DEFERRED.clear();
        if (shader != null) {
            shader.close();
            shader = null;
        }
        try {
            shader = new ShaderInstance(resourceManager, NAME, DefaultVertexFormat.POSITION);
        } catch (Exception e) {
            Manifestation.LOGGER.error("Manifestation: failed to load corridor portal shader; portals will use the classic look", e);
        }
    }
}
