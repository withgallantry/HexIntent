package com.bluup.manifestation.client.menu.projection;

import at.petrak.hexcasting.api.pigment.ColorProvider;
import at.petrak.hexcasting.client.ClientTickCounter;
import at.petrak.hexcasting.common.particles.ConjureParticleOptions;
import at.petrak.hexcasting.xplat.IXplatAbstractions;
import com.bluup.manifestation.client.render.IrisCompat;
import com.bluup.manifestation.mixin.BlendModeAccessor;
import com.bluup.manifestation.mixin.ParticleEngineInvoker;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.shaders.BlendMode;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;

import java.util.ArrayList;
import java.util.List;

final class ProjectionSparks {

    private static final int MAX_LIVE = 160;
    private static final float SPARK_SCALE = 0.5f;
    private static final double LIFT = 0.04;
    private static final int TOUCH_SPARKS = 8;
    private static final int CAST_SPARKS = 14;
    private static final int HEXAGON_SIDE = 7;
    private static final double HEXAGON_RADIUS = 0.20;
    private static final double HEXAGON_SPEED = 0.032;

    private static final List<Particle> live = new ArrayList<>();
    @Nullable
    private static ClientLevel owner;
    @Nullable
    private static Frame deferred;
    @Nullable
    private static DynamicTexture fullBright;

    private record Frame(Matrix4f modelView, Matrix4f projection, Camera camera, float partialTick) {
    }

    private ProjectionSparks() {
    }

    static void touch(ProjectionGeometry geometry, Vec3 point) {
        spray(geometry, point, TOUCH_SPARKS, 0.028);
    }

    static void cast(ProjectionGeometry geometry, Vec3 point) {
        spray(geometry, point, CAST_SPARKS, 0.044);
        Vec3 up = new Vec3(0.0, 1.0, 0.0);
        Vec3 centre = point.add(geometry.normal().scale(LIFT));
        for (int side = 0; side < 6; side++) {
            Vec3 from = corner(geometry.right(), up, side);
            Vec3 to = corner(geometry.right(), up, side + 1);
            for (int i = 0; i < HEXAGON_SIDE; i++) {
                Vec3 spoke = from.lerp(to, i / (double) HEXAGON_SIDE);
                spawn(centre.add(spoke.scale(HEXAGON_RADIUS)), spoke.scale(HEXAGON_SPEED), spoke);
            }
        }
    }

    private static Vec3 corner(Vec3 right, Vec3 up, int index) {
        double angle = Math.PI / 6.0 + index * Math.PI / 3.0;
        return right.scale(Math.cos(angle)).add(up.scale(Math.sin(angle)));
    }

    private static void spray(ProjectionGeometry geometry, Vec3 point, int count, double speed) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        RandomSource random = level.random;
        for (int i = 0; i < count; i++) {
            double angle = random.nextDouble() * Math.PI * 2.0;
            Vec3 across = geometry.right().scale(Math.cos(angle)).add(0.0, Math.sin(angle), 0.0);
            Vec3 direction = across.add(geometry.normal().scale(0.2 + random.nextDouble() * 0.6)).normalize();
            Vec3 start = point.add(geometry.normal().scale(LIFT)).add(across.scale(0.04 + random.nextDouble() * 0.08));
            spawn(start, direction.scale(speed * (0.35 + random.nextDouble() * 0.65)), direction);
        }
    }

    private static void spawn(Vec3 at, Vec3 velocity, Vec3 tintKey) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) {
            return;
        }
        ParticleStatus setting = mc.options.particles().get();
        if (setting == ParticleStatus.MINIMAL
            || (setting == ParticleStatus.DECREASED && level.random.nextInt(3) == 0)) {
            return;
        }
        if (owner != level) {
            live.clear();
            owner = level;
        }
        ColorProvider pigment = IXplatAbstractions.INSTANCE.getPigment(mc.player).getColorProvider();
        int color = pigment.getColor(ClientTickCounter.getTotal(), tintKey);
        Particle particle = ((ParticleEngineInvoker) mc.particleEngine).manifestation$makeParticle(
            new ConjureParticleOptions(color), at.x, at.y, at.z, velocity.x, velocity.y, velocity.z
        );
        if (particle != null) {
            if (live.size() >= MAX_LIVE) {
                live.remove(0);
            }
            live.add(particle.scale(SPARK_SCALE));
        }
    }

    static void tick(Minecraft mc) {
        if (live.isEmpty()) {
            return;
        }
        if (mc.level != owner) {
            clear();
            return;
        }
        if (mc.isPaused()) {
            return;
        }
        live.removeIf(particle -> {
            particle.tick();
            return !particle.isAlive();
        });
    }

    static void clear() {
        live.clear();
        owner = null;
        deferred = null;
    }

    static void draw(PoseStack poseStack, Camera camera, float partialTick) {
        if (live.isEmpty()) {
            return;
        }
        boolean packActive = IrisCompat.isShaderPackActive();
        if (packActive && IrisCompat.isRenderingShadowPass()) {
            return;
        }
        Frame frame = new Frame(
            new Matrix4f(RenderSystem.getModelViewMatrix()).mul(poseStack.last().pose()),
            new Matrix4f(RenderSystem.getProjectionMatrix()),
            camera,
            partialTick
        );
        if (packActive) {
            deferred = frame;
        } else {
            submit(frame);
        }
    }

    static void clearDeferred() {
        deferred = null;
    }

    static boolean hasDeferred() {
        return deferred != null;
    }

    static void flushDeferred() {
        Frame frame = deferred;
        deferred = null;
        if (frame != null) {
            submit(frame);
        }
    }

    private static void submit(Frame frame) {
        Minecraft mc = Minecraft.getInstance();
        Matrix4f projection = new Matrix4f(RenderSystem.getProjectionMatrix());
        VertexSorting sorting = RenderSystem.getVertexSorting();
        PoseStack modelView = RenderSystem.getModelViewStack();
        modelView.pushPose();
        try {
            RenderSystem.setProjectionMatrix(frame.projection(), sorting);
            modelView.setIdentity();
            modelView.mulPoseMatrix(frame.modelView());
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setShader(GameRenderer::getParticleShader);
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);

            Tesselator tesselator = Tesselator.getInstance();
            BufferBuilder buffer = tesselator.getBuilder();
            ParticleRenderType type = live.get(0).getRenderType();
            type.begin(buffer, mc.getTextureManager());
            RenderSystem.setShaderTexture(2, fullBright().getId());
            for (Particle particle : live) {
                particle.render(buffer, frame.camera(), frame.partialTick());
            }
            BlendModeAccessor.manifestation$setLastApplied(
                new BlendMode(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL14.GL_FUNC_ADD)
            );
            type.end(tesselator);
        } finally {
            BlendModeAccessor.manifestation$setLastApplied(null);
            RenderSystem.depthMask(true);
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            mc.gameRenderer.lightTexture().turnOffLightLayer();
            modelView.popPose();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(projection, sorting);
        }
    }

    private static DynamicTexture fullBright() {
        DynamicTexture existing = fullBright;
        if (existing != null) {
            return existing;
        }
        DynamicTexture created = new DynamicTexture(16, 16, false);
        NativeImage pixels = created.getPixels();
        if (pixels != null) {
            pixels.fillRect(0, 0, 16, 16, 0xFFFFFFFF);
            created.upload();
        }
        fullBright = created;
        return created;
    }
}
