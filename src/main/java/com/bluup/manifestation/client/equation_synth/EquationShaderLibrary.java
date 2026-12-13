package com.bluup.manifestation.client.equation_synth;

import com.bluup.manifestation.Manifestation;
import com.bluup.manifestation.common.equation.EquationEvaluator;
import com.bluup.manifestation.common.equation.EquationParticleConfig;
import com.mojang.blaze3d.shaders.Program;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceProvider;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;


public final class EquationShaderLibrary {

    public enum Variant {
        PREVIEW(new String[] {"manifestation_equation_common.glsl", "manifestation_equation_preview.glsl"},
            new String[] {"EqView", "EqFit", "EqScreen", "EqParams"}, false),
        WORLD(new String[] {"fog.glsl", "manifestation_equation_common.glsl", "manifestation_equation_world.glsl"},
            new String[] {"EqFit", "EqOrigin", "EqAnim", "EqParams", "EqMotion"}, true);

        private final String[] imports;
        private final String[] vec4Uniforms;
        private final boolean fog;

        Variant(String[] imports, String[] vec4Uniforms, boolean fog) {
            this.imports = imports;
            this.vec4Uniforms = vec4Uniforms;
            this.fog = fog;
        }
    }

    private static final String POINTS_FRAGMENT = "manifestation_equation_points";
    private static final String GENERATED_PREFIX = "manifestation_eqgen_";
    private static final AtomicInteger NEXT_ID = new AtomicInteger();
    private static final int WORLD_CACHE_SIZE = 32;

    private static final LinkedHashMap<String, Optional<ShaderInstance>> WORLD_CACHE = new LinkedHashMap<>(16, 0.75f, true);

    private static boolean irisLookupDone;
    @Nullable
    private static Object irisApi;
    @Nullable
    private static Method irisShaderPackInUse;

    private EquationShaderLibrary() {
    }

    public static void register() {
        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(new SimpleSynchronousResourceReloadListener() {
            @Override
            public ResourceLocation getFabricId() {
                return Manifestation.id("equation_shaders");
            }

            @Override
            public void onResourceManagerReload(ResourceManager resourceManager) {
                clearWorldCache();
            }
        });
    }

    static String formulaKey(EquationParticleConfig config) {
        boolean exprColor = "expression".equals(config.colorMode());
        return config.namedValues() + '\u0000' + config.xExpr() + '\u0000' + config.yExpr() + '\u0000' + config.zExpr() + '\u0000'
            + (exprColor ? config.colorExprR() + '\u0000' + config.colorExprG() + '\u0000' + config.colorExprB() : "");
    }

    record Formula(String values, String shape, @Nullable String color) {
    }

    static Formula formula(EquationParticleConfig config) {
        EquationEvaluator.Values values = EquationEvaluator.parseValues(config.namedValues());
        String shape = "vec3(" + EquationEvaluator.toGlsl(config.xExpr(), values) + ", "
            + EquationEvaluator.toGlsl(config.yExpr(), values) + ", "
            + EquationEvaluator.toGlsl(config.zExpr(), values) + ")";
        String color = null;
        if ("expression".equals(config.colorMode())) {
            color = "vec3(" + EquationEvaluator.toGlsl(config.colorExprR(), values) + ", "
                + EquationEvaluator.toGlsl(config.colorExprG(), values) + ", "
                + EquationEvaluator.toGlsl(config.colorExprB(), values) + ")";
        }
        return new Formula(EquationEvaluator.valuesGlsl(values), shape, color);
    }

    static int writeParameterQuads(BufferBuilder builder, EquationParticleConfig config, int maxPoints) {
        int target = Math.max(1, Math.min(config.pointCount(), maxPoints));
        int i = 0;
        if (config.useU()) {
            int tSteps = Math.max(2, (int) Math.ceil(Math.sqrt(target)));
            int uSteps = Math.max(2, (int) Math.ceil((double) target / (double) tSteps));
            outer:
            for (int ui = 0; ui < uSteps; ui++) {
                double u = lerp(config.uMin(), config.uMax(), (double) ui / (double) (uSteps - 1));
                for (int ti = 0; ti < tSteps; ti++) {
                    if (i >= target) {
                        break outer;
                    }
                    double t = lerp(config.tMin(), config.tMax(), (double) ti / (double) (tSteps - 1));
                    parameterQuad(builder, config, t, u, i, target);
                    i++;
                }
            }
        } else {
            for (; i < target; i++) {
                double t = lerp(config.tMin(), config.tMax(), target <= 1 ? 0.0 : (double) i / (double) (target - 1));
                parameterQuad(builder, config, t, 0.0, i, target);
            }
        }
        return i;
    }

    private static void parameterQuad(BufferBuilder builder, EquationParticleConfig config, double t, double u, int index, int total) {
        float r;
        float g;
        float b;
        if ("single".equals(config.colorMode())) {
            r = (float) config.fixedR();
            g = (float) config.fixedG();
            b = (float) config.fixedB();
        } else {
            double f = total <= 1 ? 0.0 : (double) index / (double) (total - 1);
            r = (float) lerp(config.gradientStartR(), config.gradientEndR(), f);
            g = (float) lerp(config.gradientStartG(), config.gradientEndG(), f);
            b = (float) lerp(config.gradientStartB(), config.gradientEndB(), f);
        }
        quad(builder, (float) t, (float) u, 0.0f, r, g, b, index);
    }

    static void quad(BufferBuilder b, float x, float y, float z, float r, float g, float bl, int index) {
        float base = index * 4.0f;
        b.vertex(x, y, z).color(r, g, bl, 1.0f).uv(base - 1.0f, -1.0f).endVertex();
        b.vertex(x, y, z).color(r, g, bl, 1.0f).uv(base - 1.0f, 1.0f).endVertex();
        b.vertex(x, y, z).color(r, g, bl, 1.0f).uv(base + 1.0f, 1.0f).endVertex();
        b.vertex(x, y, z).color(r, g, bl, 1.0f).uv(base + 1.0f, -1.0f).endVertex();
    }

    private static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    public static boolean worldGpuAvailable() {
        if (!irisLookupDone) {
            irisLookupDone = true;
            try {
                Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                irisApi = api.getMethod("getInstance").invoke(null);
                irisShaderPackInUse = api.getMethod("isShaderPackInUse");
            } catch (Throwable ignored) {
                irisApi = null;
                irisShaderPackInUse = null;
            }
        }
        if (irisApi != null && irisShaderPackInUse != null) {
            try {
                return !(Boolean) irisShaderPackInUse.invoke(irisApi);
            } catch (Throwable ignored) {
                return false;
            }
        }
        return true;
    }

    @Nullable
    static ShaderInstance worldShader(EquationParticleConfig config) {
        String key = formulaKey(config);
        Optional<ShaderInstance> cached = WORLD_CACHE.get(key);
        if (cached != null) {
            return cached.orElse(null);
        }
        ShaderInstance shader = null;
        try {
            shader = compile(Variant.WORLD, formula(config));
        } catch (Exception e) {
            Manifestation.LOGGER.warn("Manifestation: equation cloud shader failed for {}; using CPU particles", key.replace('\u0000', '|'), e);
        }
        WORLD_CACHE.put(key, Optional.ofNullable(shader));
        if (WORLD_CACHE.size() > WORLD_CACHE_SIZE) {
            Iterator<Map.Entry<String, Optional<ShaderInstance>>> it = WORLD_CACHE.entrySet().iterator();
            Map.Entry<String, Optional<ShaderInstance>> eldest = it.next();
            eldest.getValue().ifPresent(ShaderInstance::close);
            it.remove();
        }
        return shader;
    }

    static void clearWorldCache() {
        for (Optional<ShaderInstance> shader : WORLD_CACHE.values()) {
            shader.ifPresent(ShaderInstance::close);
        }
        WORLD_CACHE.clear();
    }

    static String vertexSource(Variant variant, @Nullable Formula formula) {
        String values = formula == null ? "" : indent(formula.values());
        String shapeExpr = formula == null ? null : formula.shape();
        String colorExpr = formula == null ? null : formula.color();
        StringBuilder src = new StringBuilder(1024).append("#version 150\n");
        for (String include : variant.imports) {
            src.append("#moj_import <").append(include).append(">\n");
        }
        return src.append('\n')
            .append("in vec3 Position;\n")
            .append("in vec4 Color;\n")
            .append("in vec2 UV0;\n\n")
            .append("vec3 eqShape(float t, float u, float time) {\n")
            .append(shapeExpr == null ? "" : values)
            .append("    return ").append(shapeExpr == null ? "Position" : shapeExpr).append(";\n")
            .append("}\n\n")
            .append("vec3 eqColor(float t, float u, float time, vec3 base) {\n")
            .append(colorExpr == null ? "" : values)
            .append("    return ").append(colorExpr == null ? "base" : colorExpr).append(";\n")
            .append("}\n\n")
            .append("void main() {\n")
            .append("    float time = ").append(variant == Variant.WORLD ? "EqAnim.w" : "EqParams.y").append(";\n")
            .append("    eqEmit(eqShape(Position.x, Position.y, time), eqColor(Position.x, Position.y, time, Color.rgb), UV0);\n")
            .append("}\n")
            .toString();
    }

    private static String indent(String statements) {
        if (statements.isEmpty()) {
            return "";
        }
        return "    " + statements.replace("\n", "\n    ").stripTrailing() + "\n";
    }

    private static String shaderJson(Variant variant, String name) {
        StringBuilder json = new StringBuilder(1024)
            .append("{\n")
            .append("  \"vertex\": \"").append(name).append("\",\n")
            .append("  \"fragment\": \"").append(name).append("\",\n")
            .append("  \"attributes\": [ \"Position\", \"Color\", \"UV0\" ],\n")
            .append("  \"blend\": { \"func\": \"add\", \"srcrgb\": \"srcalpha\", \"dstrgb\": \"1\" },\n")
            .append("  \"samplers\": [],\n")
            .append("  \"uniforms\": [\n")
            .append("    { \"name\": \"ModelViewMat\", \"type\": \"matrix4x4\", \"count\": 16, \"values\": [ 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1 ] },\n")
            .append("    { \"name\": \"ProjMat\", \"type\": \"matrix4x4\", \"count\": 16, \"values\": [ 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1 ] },\n")
            .append("    { \"name\": \"ColorModulator\", \"type\": \"float\", \"count\": 4, \"values\": [ 1, 1, 1, 1 ] }");
        if (variant.fog) {
            json.append(",\n    { \"name\": \"FogStart\", \"type\": \"float\", \"count\": 1, \"values\": [ 0.0 ] }")
                .append(",\n    { \"name\": \"FogEnd\", \"type\": \"float\", \"count\": 1, \"values\": [ 1.0 ] }");
        }
        for (String uniform : variant.vec4Uniforms) {
            json.append(",\n    { \"name\": \"").append(uniform).append("\", \"type\": \"float\", \"count\": 4, \"values\": [ 0, 0, 0, 1 ] }");
        }
        return json.append("\n  ]\n}\n").toString();
    }

    static ShaderInstance compile(Variant variant, @Nullable Formula formula) throws Exception {
        ResourceManager resources = Minecraft.getInstance().getResourceManager();
        Resource fragment = resources.getResourceOrThrow(new ResourceLocation("shaders/core/" + POINTS_FRAGMENT + ".fsh"));
        byte[] fragmentBytes;
        try (InputStream in = fragment.open()) {
            fragmentBytes = in.readAllBytes();
        }

        String name = GENERATED_PREFIX + NEXT_ID.incrementAndGet();
        Map<ResourceLocation, byte[]> generated = new HashMap<>();
        generated.put(new ResourceLocation("shaders/core/" + name + ".json"), shaderJson(variant, name).getBytes(StandardCharsets.UTF_8));
        generated.put(new ResourceLocation("shaders/core/" + name + ".vsh"),
            vertexSource(variant, formula).getBytes(StandardCharsets.UTF_8));
        generated.put(new ResourceLocation("shaders/core/" + name + ".fsh"), fragmentBytes);

        ResourceProvider provider = location -> {
            byte[] bytes = generated.get(location);
            if (bytes != null) {
                return Optional.of(new Resource(fragment.source(), () -> new ByteArrayInputStream(bytes)));
            }
            return resources.getResource(location);
        };

        try {
            return new ShaderInstance(provider, name, DefaultVertexFormat.POSITION_COLOR_TEX);
        } catch (Exception e) {
            Program vertex = Program.Type.VERTEX.getPrograms().get(name);
            if (vertex != null) {
                vertex.close();
            }
            Program frag = Program.Type.FRAGMENT.getPrograms().get(name);
            if (frag != null) {
                frag.close();
            }
            throw e;
        }
    }
}
