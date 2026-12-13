package com.bluup.manifestation.client.menu.projection;

import com.bluup.manifestation.Manifestation;
import com.bluup.manifestation.client.menu.ui.MenuScreen;
import com.bluup.manifestation.client.render.IrisCompat;
import com.bluup.manifestation.mixin.BlendModeAccessor;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.shaders.BlendMode;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.lwjgl.opengl.EXTTextureFilterAnisotropic;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

public final class ProjectionCanvas {

    static final int SIZE = 320;
    private static final int SUPERSAMPLE = 4;
    private static final float MAX_ANISOTROPY = 8.0f;
    private static final int MAX_DEFERRED = 8;
    private static final float FLICKER = 0.035f;
    private static final float SCANLINES = 0.10f;

    private static final ResourceLocation ID = Manifestation.id("menu_projection_shader");
    private static final String SHADER_NAME = "manifestation_menu_projection";

    private static boolean capturing;
    @Nullable
    private static ShaderInstance shader;
    @Nullable
    private static VertexBuffer quad;
    private static final MultiBufferSource.BufferSource BUFFERS = MultiBufferSource.immediate(new BufferBuilder(2048));
    private static final List<Draw> DEFERRED = new ArrayList<>();
    private static boolean paintFailureLogged;

    private record Draw(int texture, Matrix4f modelView, Matrix4f projection, float seconds) {
    }

    @Nullable
    private TextureTarget target;
    private boolean painted;

    ProjectionCanvas() {
    }

    static void register() {
        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(new ShaderLoader());
    }

    boolean painted() {
        return painted;
    }

    void close() {
        TextureTarget existing = target;
        target = null;
        painted = false;
        if (existing != null) {
            existing.destroyBuffers();
        }
    }

    public static boolean capturing() {
        return capturing;
    }

    public static int alphaSrc(int dstRgb) {
        return dstRgb == GL11.GL_ONE ? GL11.GL_ZERO : GL11.GL_ONE;
    }

    public static int alphaDst(int dstRgb) {
        return dstRgb == GL11.GL_ONE ? GL11.GL_ONE : GL11.GL_ONE_MINUS_SRC_ALPHA;
    }

    boolean paint(MenuScreen screen, int mouseX, int mouseY, float partialTick, @Nullable Consumer<GuiGraphics> overlay) {
        Minecraft mc = Minecraft.getInstance();
        TextureTarget canvas = ensureTarget();
        PoseStack modelView = RenderSystem.getModelViewStack();
        float[] shaderColor = RenderSystem.getShaderColor().clone();
        boolean done = false;

        RenderSystem.backupProjectionMatrix();
        modelView.pushPose();
        try {
            canvas.setClearColor(0.0f, 0.0f, 0.0f, 0.0f);
            RenderSystem.depthMask(true);
            canvas.clear(Minecraft.ON_OSX);
            canvas.bindWrite(true);
            RenderSystem.setProjectionMatrix(
                new Matrix4f().setOrtho(0.0f, SIZE, SIZE, 0.0f, 1000.0f, 21000.0f),
                VertexSorting.ORTHOGRAPHIC_Z
            );
            modelView.setIdentity();
            modelView.translate(0.0f, 0.0f, -11000.0f);
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);

            BlendModeAccessor.manifestation$setLastApplied(null);
            capturing = true;
            GuiGraphics graphics = new GuiGraphics(mc, BUFFERS);
            screen.render(graphics, mouseX, mouseY, partialTick);
            if (overlay != null) {
                overlay.accept(graphics);
            }
            graphics.flush();
            done = true;
        } catch (Throwable t) {
            if (!paintFailureLogged) {
                paintFailureLogged = true;
                Manifestation.LOGGER.error("Manifestation: failed to paint projected menu", t);
            }
            try {
                BUFFERS.endBatch();
            } catch (Throwable ignored) {
            }
        } finally {
            capturing = false;
            BlendModeAccessor.manifestation$setLastApplied(null);
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            RenderSystem.setShaderColor(shaderColor[0], shaderColor[1], shaderColor[2], shaderColor[3]);
            modelView.popPose();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.restoreProjectionMatrix();
            mc.getMainRenderTarget().bindWrite(true);
        }

        if (done) {
            GlStateManager._bindTexture(canvas.getColorTextureId());
            GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
            GlStateManager._bindTexture(0);
            painted = true;
        }
        return done;
    }

    void draw(PoseStack poseStack, Camera camera, ProjectionGeometry geometry) {
        TextureTarget canvas = target;
        if (shader == null || canvas == null || !painted) {
            return;
        }
        boolean packActive = IrisCompat.isShaderPackActive();
        if (packActive && IrisCompat.isRenderingShadowPass()) {
            return;
        }

        Vec3 cam = camera.getPosition();
        Vec3 offset = geometry.center().subtract(cam);
        Vec3 right = geometry.right();
        Vec3 normal = geometry.normal();
        float half = (float) ProjectionGeometry.HALF;
        Matrix4f basis = new Matrix4f(
            (float) right.x, (float) right.y, (float) right.z, 0.0f,
            0.0f, 1.0f, 0.0f, 0.0f,
            (float) normal.x, (float) normal.y, (float) normal.z, 0.0f,
            0.0f, 0.0f, 0.0f, 1.0f
        );
        Matrix4f modelView = new Matrix4f(RenderSystem.getModelViewMatrix())
            .mul(poseStack.last().pose())
            .translate((float) offset.x, (float) offset.y, (float) offset.z)
            .mul(basis)
            .scale(half, half, 1.0f);
        Draw draw = new Draw(canvas.getColorTextureId(), modelView, new Matrix4f(RenderSystem.getProjectionMatrix()), seconds());

        if (packActive) {
            if (DEFERRED.size() < MAX_DEFERRED) {
                DEFERRED.add(draw);
            }
            return;
        }

        float[] shaderColor = RenderSystem.getShaderColor().clone();
        try {
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            submit(draw);
        } finally {
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            RenderSystem.setShaderColor(shaderColor[0], shaderColor[1], shaderColor[2], shaderColor[3]);
            BlendModeAccessor.manifestation$setLastApplied(null);
        }
    }

    static void clearDeferred() {
        DEFERRED.clear();
    }

    public static void flushDeferred() {
        if (DEFERRED.isEmpty() && !ProjectionSparks.hasDeferred()) {
            return;
        }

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
        float[] shaderColor = RenderSystem.getShaderColor().clone();
        try {
            Minecraft.getInstance().getMainRenderTarget().bindWrite(true);
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            for (Draw draw : DEFERRED) {
                submit(draw);
            }
            ProjectionSparks.flushDeferred();
        } catch (Throwable t) {
            Manifestation.LOGGER.error("Manifestation: deferred menu projection draw failed", t);
        } finally {
            DEFERRED.clear();
            RenderSystem.setShaderColor(shaderColor[0], shaderColor[1], shaderColor[2], shaderColor[3]);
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
        program.safeGetUniform("Projection").set(draw.seconds(), FLICKER, SCANLINES, (float) SIZE);
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        RenderSystem.setShaderTexture(0, draw.texture());
        BlendModeAccessor.manifestation$setLastApplied(null);

        VertexBuffer vbo = quad();
        vbo.bind();
        vbo.drawWithShader(draw.modelView(), draw.projection(), program);
        VertexBuffer.unbind();
    }

    private static float seconds() {
        return (Util.getMillis() % 3_600_000L) / 1000.0f;
    }

    private TextureTarget ensureTarget() {
        TextureTarget existing = target;
        if (existing != null) {
            return existing;
        }
        int texels = SIZE * SUPERSAMPLE;
        TextureTarget created = new TextureTarget(texels, texels, true, Minecraft.ON_OSX);
        created.setClearColor(0.0f, 0.0f, 0.0f, 0.0f);
        created.setFilterMode(GL11.GL_LINEAR);
        GlStateManager._bindTexture(created.getColorTextureId());
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
        try {
            if (GL.getCapabilities().GL_EXT_texture_filter_anisotropic) {
                float max = GL11.glGetFloat(EXTTextureFilterAnisotropic.GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT);
                GL11.glTexParameterf(
                    GL11.GL_TEXTURE_2D,
                    EXTTextureFilterAnisotropic.GL_TEXTURE_MAX_ANISOTROPY_EXT,
                    Math.min(MAX_ANISOTROPY, max)
                );
            }
        } catch (Throwable ignored) {
        }
        GlStateManager._bindTexture(0);
        Minecraft.getInstance().getMainRenderTarget().bindWrite(true);
        target = created;
        return created;
    }

    private static VertexBuffer quad() {
        VertexBuffer existing = quad;
        if (existing != null) {
            return existing;
        }
        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        builder.vertex(-1.0, -1.0, 0.0).uv(0.0f, 0.0f).endVertex();
        builder.vertex(1.0, -1.0, 0.0).uv(1.0f, 0.0f).endVertex();
        builder.vertex(1.0, 1.0, 0.0).uv(1.0f, 1.0f).endVertex();
        builder.vertex(-1.0, 1.0, 0.0).uv(0.0f, 1.0f).endVertex();
        VertexBuffer created = new VertexBuffer(VertexBuffer.Usage.STATIC);
        created.bind();
        created.upload(builder.end());
        VertexBuffer.unbind();
        quad = created;
        return created;
    }

    private static final class ShaderLoader implements SimpleSynchronousResourceReloadListener {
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
                shader = new ShaderInstance(resourceManager, SHADER_NAME, DefaultVertexFormat.POSITION_TEX);
            } catch (Exception e) {
                Manifestation.LOGGER.error("Manifestation: failed to load menu projection shader; projected menus will not be drawn", e);
            }
        }
    }
}
