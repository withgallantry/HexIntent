package com.bluup.manifestation.client.equation_synth;

import com.bluup.manifestation.client.ManifestationClientLimits;
import com.bluup.manifestation.client.menu.ui.MenuPainter;
import com.bluup.manifestation.common.ManifestationNetworking;
import com.bluup.manifestation.common.equation.EquationEvaluator;
import com.bluup.manifestation.common.equation.EquationParticleConfig;
import com.bluup.manifestation.common.equation.EquationParticleGenerator;
import com.bluup.manifestation.server.block.EquationSynthBlockEntity;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.regex.Pattern;

import static com.bluup.manifestation.client.equation_synth.SynthWidgets.P;
import static com.bluup.manifestation.client.equation_synth.SynthWidgets.a;
import static com.bluup.manifestation.client.equation_synth.SynthWidgets.opaque;

public final class EquationSynthScreen extends Screen {

    private enum Tab {
        SHAPE("shape"),
        COLOR("color"),
        MOTION("motion"),
        VALUES("values");

        final String key;

        Tab(String key) {
            this.key = key;
        }

        String label() {
            return tr("tab." + key);
        }
    }

    private enum FieldId {
        X, Y, Z, PATH_MIN, PATH_MAX, SWEEP_MIN, SWEEP_MAX, POINTS, COLOR_A, COLOR_B, EXPR_R, EXPR_G, EXPR_B,
        V0_NAME, V0_EXPR, V1_NAME, V1_EXPR, V2_NAME, V2_EXPR, V3_NAME, V3_EXPR, V4_NAME, V4_EXPR, V5_NAME, V5_EXPR;

        static FieldId valueName(int row) {
            return values()[V0_NAME.ordinal() + row * 2];
        }

        static FieldId valueExpr(int row) {
            return values()[V0_EXPR.ordinal() + row * 2];
        }
    }

    private static final long DEBOUNCE_MS = 110L;
    private static final int MAX_EXPR_CHARS = EquationParticleConfig.MAX_EXPR_CHARS;
    private static final int LABEL_W = 44;
    private static final int VALUE_ROWS = EquationEvaluator.MAX_VALUES;
    private static final int VALUE_NAME_W = 64;
    private static final String LANG = "gui.manifestation.equation_synth.";
    private static final int[] PALETTE_CHIPS = {
        0xC6A8FF, 0x9466FF, 0x46C3F5, 0x7CF5C8, 0xFFD37A, 0xFF8FA3, 0xFF5D5D, 0xFFFFFF
    };

    private static Tab lastTab = Tab.SHAPE;

    private final BlockPos blockPos;
    private final long openedAtMs = Util.getMillis();
    private long lastFrameMs = openedAtMs;
    private final EquationPreviewRenderer renderer = new EquationPreviewRenderer();

    private boolean loaded;
    private String xExpr = "(2+cos(sweep))*cos(path)";
    private String yExpr = "(2+cos(sweep))*sin(path)";
    private String zExpr = "sin(sweep)";
    private String pathMin = "0";
    private String pathMax = "6.283185307";
    private String sweepMin = "0";
    private String sweepMax = "6.283185307";
    private String pointCount = "2000";
    private boolean useSweep = true;
    private String colorMode = "gradient";
    private final double[] colorA = {0.96, 0.56, 0.64};
    private final double[] colorB = {0.88, 0.78, 0.96};
    private String exprR = "0.85";
    private String exprG = "0.55 + 0.4*sin(path)";
    private String exprB = "0.75 + 0.25*cos(sweep)";
    private final String[] valueNames = emptyRows();
    private final String[] valueExprs = emptyRows();
    private String animationPreset = "rotate";
    private double animationSpeed = 1.0;
    private double renderDensity = 0.6;
    private int durationTicks = 100;
    private Tab tab = lastTab;
    private int activeColorSlot;

    private int frameX;
    private int frameY;
    private int frameW;
    private int frameH;
    private int colX;
    private int colW;
    private int rowH;
    private int rowGap;
    private int contentY;
    private int viewX;
    private int viewY;
    private int viewW;
    private int viewH;
    private int statusY;
    private int tabsY;
    private int pageTop;
    private int pathRowY;
    private int pointsRowY;
    private int rangeMinX;
    private int rangeHalfW;
    private int colorRow1Y;

    private final EnumMap<FieldId, SynthWidgets.Field> fields = new EnumMap<>(FieldId.class);
    private final List<AbstractWidget> shapeWidgets = new ArrayList<>();
    private final List<AbstractWidget> colorWidgets = new ArrayList<>();
    private final List<AbstractWidget> gradientWidgets = new ArrayList<>();
    private final List<AbstractWidget> solidWidgets = new ArrayList<>();
    private final List<AbstractWidget> exprWidgets = new ArrayList<>();
    private final List<AbstractWidget> motionWidgets = new ArrayList<>();
    private final List<AbstractWidget> valueWidgets = new ArrayList<>();
    private int valuesTop;
    private final List<SynthWidgets.Swatch> chips = new ArrayList<>();

    private boolean previewDirty = true;
    private long dirtyAtMs;
    private EquationParticleConfig previewConfig;
    private boolean previewTimeDependent;
    private boolean previewStale;
    private int previewPoints;
    private final EnumSet<FieldId> fieldErrors = EnumSet.noneOf(FieldId.class);
    private String error = "";

    private boolean draggingView;
    private long lastViewClickMs;
    private boolean pickerOpen;
    private int pickerScroll;

    private record Look(String mode, int colorA, int colorB, String r, String g, String b) {
        static Look gradient(int start, int end) {
            return new Look("gradient", start, end, "1", "1", "1");
        }

        static Look single(int rgb) {
            return new Look("single", rgb, rgb, "1", "1", "1");
        }

        static Look expression(String r, String g, String b) {
            return new Look("expression", 0xFFFFFF, 0xFFFFFF, r, g, b);
        }
    }

    private record ShapePreset(String id, String tag, String values, String x, String y, String z,
                               String pathMin, String pathMax, String sweepMin, String sweepMax,
                               int points, String motion, Look look) {
        ShapePreset(String id, String tag, String x, String y, String z,
                    String pathMin, String pathMax, String sweepMin, String sweepMax,
                    int points, String motion, Look look) {
            this(id, tag, "", x, y, z, pathMin, pathMax, sweepMin, sweepMax, points, motion, look);
        }

        String displayName() {
            return tr("preset." + id);
        }

        String displayTag() {
            String tagName = tr("tag." + tag);
            return animated() ? tr("picker.animated", tagName) : tagName;
        }

        boolean curve() {
            return sweepMin.equals(sweepMax);
        }

        boolean animated() {
            return TIME_WORD.matcher(values + ' ' + x + ' ' + y + ' ' + z + ' ' + look.r() + ' ' + look.g() + ' ' + look.b()).find();
        }
    }

    private static final Pattern TIME_WORD = Pattern.compile("\\btime\\b");

    private static final ShapePreset[] SHAPES = new ShapePreset[] {
        new ShapePreset("ward_dome", "ward",
            "band = max(0, sin(sweep*14 + time*0.25))^6",
            "2.5*sin(sweep)*cos(path)",
            "2.5*cos(sweep)",
            "2.5*sin(sweep)*sin(path)",
            "0", "6.283", "0.12", "1.571", 2200, "static",
            Look.expression(
                "0.05+0.95*band",
                "0.18+0.82*band",
                "0.45+0.55*band")),
        new ShapePreset("hex_barrier", "ward",
            "side = mod(path, pi/3) - pi/6; radius = 1.9/cos(side); edge = (abs(side)*6/pi)^8; pulse = max(0, sin(sweep*4 - time*0.2))^8",
            "radius*cos(path)",
            "sweep",
            "radius*sin(path)",
            "0", "6.283", "0", "3", 2400, "static",
            Look.expression(
                "1",
                "0.4+0.45*edge+0.3*pulse",
                "0.05+0.6*edge+0.4*pulse")),
        new ShapePreset("warding_pillars", "ward",
            "pillar = floor(path); along = mod(path, 1); rise = mod(along + time*0.02, 1); glow = sin(pi*rise)",
            "2.2*cos(pillar*pi/3)+0.12*cos(along*40+time*0.15)",
            "3.2*rise",
            "2.2*sin(pillar*pi/3)+0.12*sin(along*40+time*0.15)",
            "0", "5.999", "0", "0", 1200, "static",
            Look.expression(
                "0.55*glow",
                "0.8*glow",
                "glow")),
        new ShapePreset("shockwave", "burst",
            "ring = floor(path/(2*pi)); grow = mod(time*0.03 + ring/5, 1); radius = 0.3 + 3.2*grow; fade = 1 - grow",
            "radius*cos(path)",
            "0.6*grow*fade",
            "radius*sin(path)",
            "0", "31.4", "0", "0", 1800, "static",
            Look.expression(
                "fade",
                "0.85*fade^1.6",
                "0.6*fade^4")),
        new ShapePreset("nova_burst", "burst",
            "grow = mod(time*0.022, 1); radius = 0.2 + 3*grow; tilt = path/80; spin = path + time*0.05; fade = 1 - grow",
            "radius*sin(tilt)*cos(spin)",
            "radius*cos(tilt)",
            "radius*sin(tilt)*sin(spin)",
            "0", "251.3", "0", "0", 2400, "static",
            Look.expression(
                "fade*(0.6+0.4*sin(tilt*3))",
                "fade^1.5*0.7",
                "fade^0.7")),
        new ShapePreset("firework_bloom", "burst",
            "life = mod(time*0.015, 1); star = floor(path); along = mod(path, 1); reach = 3*sqrt(life)*(0.75 + 0.25*along); h = 1 - (2*star + 1)/40; fade = (1 - life)*(0.2 + 0.8*along)",
            "reach*sqrt(1-h^2)*cos(star*2.39996)",
            "2+reach*h-1.6*life^2",
            "reach*sqrt(1-h^2)*sin(star*2.39996)",
            "0", "39.99", "0", "0", 1600, "static",
            Look.expression(
                "fade*(0.6+0.4*sin(star))",
                "fade*(0.6+0.4*sin(star+2.1))",
                "fade*(0.6+0.4*sin(star+4.2))")),
        new ShapePreset("erupting_spikes", "burst",
            "spike = floor(path); along = mod(path, 1); rise = max(0, sin(pi*mod(time*0.025 + spike*0.37, 1))); radius = 1.2 + 1.5*mod(spike*0.618, 1) + 0.35*along*rise",
            "radius*cos(spike*0.3927)",
            "2.2*along*rise",
            "radius*sin(spike*0.3927)",
            "0", "15.999", "0", "0", 1600, "static",
            Look.expression(
                "0.35+0.65*along",
                "0.15+0.45*along^2",
                "0.05+0.25*along^4")),
        new ShapePreset("lightning_strike", "strike",
            "seg = floor(path*5); f = mod(path*5, 1); bolt = floor(time/8); flash = 1 - mod(time, 8)/8",
            "1.1*((mod(sin(seg*12.99+bolt*7.1)*437.6,1)-0.5)*(1-f)+(mod(sin((seg+1)*12.99+bolt*7.1)*437.6,1)-0.5)*f)",
            "6-path",
            "1.1*((mod(sin(seg*12.99+bolt*3.7)*437.6,1)-0.5)*(1-f)+(mod(sin((seg+1)*12.99+bolt*3.7)*437.6,1)-0.5)*f)",
            "0", "6", "0", "0", 700, "static",
            Look.expression(
                "0.2+0.8*flash",
                "0.3+0.7*flash",
                "0.6+0.4*flash")),
        new ShapePreset("meteor_shower", "strike",
            "rock = floor(path); tail = mod(path, 1); fall = 1 - mod(time*0.03 + rock*0.618, 1)",
            "3*sin(rock*12.9)+2*fall+0.3*tail",
            "6*fall+0.9*tail",
            "3*sin(rock*7.7)",
            "0", "23.99", "0", "0", 1200, "static",
            Look.expression(
                "(1-tail)",
                "0.75*(1-tail)^2",
                "0.45*(1-tail)^4")),
        new ShapePreset("judgement_beam", "strike",
            "drop = mod(time*0.035 + floor(path/(2*pi))/6, 1); radius = 0.35 + 0.5*drop; spin = path + time*0.1",
            "radius*cos(spin)",
            "6*(1-drop)",
            "radius*sin(spin)",
            "0", "37.69", "0", "0", 1500, "static",
            Look.expression(
                "1",
                "0.75+0.25*drop",
                "0.25+0.6*(1-drop)")),
        new ShapePreset("spiral_bolt", "strike",
            "along = mod(path, 6); twist = along*4 - time*0.5 + pi*floor(path/6); pulse = max(0, cos((along - time*0.25)*1.4))^6",
            "along",
            "1+0.3*cos(twist)",
            "0.3*sin(twist)",
            "0", "11.99", "0", "0", 1200, "static",
            Look.expression(
                "0.3+0.7*pulse",
                "0.5+0.5*pulse",
                "1")),
        new ShapePreset("rift_portal", "portal",
            "arm = floor(path); p = mod(mod(path, 1) - time*0.01, 1); angle = arm*1.0472 + 3.5*(1 - p) + time*0.03 + 0.3*sin(path*137)",
            "1.4*p*cos(angle)",
            "1.6+2*p*sin(angle)",
            "0.1*sin(path*91)",
            "0", "5.999", "0", "0", 2000, "static",
            Look.expression(
                "0.45+0.55*p",
                "0.1+0.4*(1-p)^3",
                "1-0.35*p")),
        new ShapePreset("maelstrom", "portal",
            "sink = mod(sweep + time*0.012, 1); radius = 0.25 + 2.5*(1 - sink)^1.3; glow = sin(pi*sink)*(1 - 0.7*sink)",
            "radius*cos(path+6*sink)",
            "-1.6*sink",
            "radius*sin(path+6*sink)",
            "0", "6.283", "0", "1", 2200, "static",
            Look.expression(
                "(0.15+0.6*sink)*glow",
                "(0.3+0.5*sink)*glow",
                "glow")),
        new ShapePreset("armillary", "portal",
            "ring = floor(path/(2*pi)); radius = 2 - 0.18*ring; spin = time*0.02*(ring + 1) + ring; tilt = ring*0.6",
            "radius*(cos(path)*cos(spin)-sin(path)*sin(tilt)*sin(spin))",
            "1.6+radius*sin(path)*cos(tilt)",
            "radius*(cos(path)*sin(spin)+sin(path)*sin(tilt)*cos(spin))",
            "0", "25.13", "0", "0", 1600, "static",
            Look.gradient(0xFFC35A, 0x8F6BFF)),
        new ShapePreset("healing_spiral", "aura",
            "strand = floor(path); rise = mod(mod(path, 1) + time*0.012, 1); radius = 1.1*(1 - 0.4*rise); angle = strand*2.0944 + rise*9; glow = sin(pi*rise)",
            "radius*cos(angle)",
            "2.6*rise",
            "radius*sin(angle)",
            "0", "2.999", "0", "0", 900, "static",
            Look.expression(
                "0.35*glow",
                "glow",
                "0.55*glow")),
        new ShapePreset("flame_aura", "aura",
            "rise = mod(sweep + time*0.025, 1); radius = 1.2*(1 - 0.6*rise); flicker = path + 0.2*sin(rise*6 + time*0.1); fade = 1 - rise",
            "radius*cos(flicker)",
            "2.2*rise*(0.6+0.4*sin(path*5+time*0.1))",
            "radius*sin(flicker)",
            "0", "6.283", "0", "1", 2000, "static",
            Look.expression(
                "fade^0.5",
                "0.75*fade^1.5",
                "0.3*fade^4")),
        new ShapePreset("orbiting_wisps", "aura",
            "wisp = floor(path); tail = mod(path, 1); angle = time*0.06 + wisp*1.0472 - tail*1.2",
            "1.8*cos(angle)",
            "1.2+0.8*sin(angle+wisp*1.3)",
            "1.8*sin(angle)",
            "0", "5.999", "0", "0", 900, "static",
            Look.expression(
                "0.55*(1-tail)^2",
                "0.85*(1-tail)^2",
                "(1-tail)^1.5")),
        new ShapePreset("starlit_crown", "aura",
            "star = floor(path); s = mod(path, 1)*2*pi; size = 0.28*(0.55 + 0.45*sin(time*0.15 + star*1.9)); angle = star*0.7854 + time*0.01",
            "(1+size*cos(s)^3)*cos(angle)",
            "2.3+size*sin(s)^3",
            "(1+size*cos(s)^3)*sin(angle)",
            "0", "7.999", "0", "0", 1000, "static",
            Look.gradient(0xFFF1B0, 0xFFB347)),
        new ShapePreset("heartbeat", "aura",
            "beat = 0.22*exp(-mod(time, 24)*0.35) + 0.14*exp(-mod(time - 7, 24)*0.35); size = 0.1*(1 + beat)",
            "size*16*sin(path)^3",
            "1.6+size*(13*cos(path)-5*cos(2*path)-2*cos(3*path)-cos(4*path))",
            "0",
            "0", "6.283", "0", "0", 600, "static",
            Look.expression(
                "0.8+0.8*beat",
                "0.2+1.8*beat",
                "0.35+1.2*beat")),
        new ShapePreset("blink_column", "aura",
            "rise = mod(sweep + time*0.03, 1); fade = 1 - rise; blink = max(0, sin(sweep*20 - time*0.4))^4",
            "0.6*cos(path)",
            "2.4*rise",
            "0.6*sin(path)",
            "0", "6.283", "0", "1", 1400, "static",
            Look.expression(
                "fade*(0.3+0.7*blink)",
                "fade*(0.6+0.4*blink)",
                "fade")),
        new ShapePreset("hexagram_circle", "ritual",
            "ring = floor(path/(2*pi)); circle = (3 + 0.12*sin(path*30))*max(0, 1 - ring); triangle = min(1, ring)*1.3/cos(mod(path + ring*pi/3 + time*0.02, 2*pi/3) - pi/3); radius = circle + triangle",
            "radius*cos(path)",
            "0.05",
            "radius*sin(path)",
            "0", "18.84", "0", "0", 1800, "static",
            Look.gradient(0xB98CFF, 0xFFD36B)),
        new ShapePreset("nested_sigils", "ritual",
            "ring = floor(path/(2*pi)); sides = 3 + ring; dir = 2*mod(ring, 2) - 1; radius = (2.6 - 0.5*ring)*cos(pi/sides)/cos(mod(path + time*0.03*dir, 2*pi/sides) - pi/sides)",
            "radius*cos(path)",
            "0.05",
            "radius*sin(path)",
            "0", "25.13", "0", "0", 2000, "static",
            Look.gradient(0x6BE4FF, 0xD17BFF)),
        new ShapePreset("orrery", "ritual",
            "ring = floor(path/(2*pi)); planet = 0.15 + 0.85*max(0, cos(path - time*0.12/(ring + 1)))^40",
            "(0.8+0.6*ring)*cos(path)",
            "1+0.12*ring*sin(path+ring)",
            "(0.8+0.6*ring)*sin(path)",
            "0", "25.13", "0", "0", 2000, "static",
            Look.expression(
                "planet",
                "0.6*planet+0.1",
                "0.35+0.65*planet")),
        new ShapePreset("chrono_dial", "ritual",
            "hand = min(1, floor(path)); along = mod(path, 1); radius = (1 - hand)*(2 + 0.18*max(0, cos(along*24*pi))^30) + hand*1.8*along; angle = (1 - hand)*along*2*pi + hand*(pi/2 - floor(time/20)*pi/30)",
            "radius*cos(angle)",
            "1.8+radius*sin(angle)",
            "0",
            "0", "1.999", "0", "0", 900, "static",
            Look.gradient(0xFFE3A0, 0x7FD8FF)),
        new ShapePreset("snowfall", "weather",
            "3*sin(path*37+sweep*11)+0.2*sin(time*0.05+path*9)",
            "4-mod(time*0.03+sweep*7.3+path*3.7,4)",
            "3*cos(path*19+sweep*41)",
            "0", "1", "0", "1", 1200, "static",
            Look.single(0xDDF2FF)),
        new ShapePreset("aurora_curtain", "weather",
            "shimmer = 0.35 + 0.65*max(0, sin(path*3 - time*0.1))^2",
            "path",
            "2+sweep*2.2",
            "0.6*sin(path*0.8+time*0.03)+0.3*sin(path*2.1-time*0.05)",
            "-4", "4", "0", "1", 2400, "static",
            Look.expression(
                "(0.15+0.6*sweep)*shimmer",
                "(0.9-0.6*sweep)*shimmer",
                "(0.45+0.4*sweep)*shimmer")),
        new ShapePreset("ring", "shape",
            "2*cos(path)",
            "0",
            "2*sin(path)",
            "0", "6.283", "0", "0", 300, "rotate",
            Look.gradient(0xF58FA3, 0xE0C7F5)),
        new ShapePreset("helix", "shape",
            "cos(path)",
            "path/6",
            "sin(path)",
            "0", "18.85", "0", "0", 500, "rotate",
            Look.gradient(0x7FD8FF, 0xB98CFF)),
        new ShapePreset("sphere", "shape",
            "1.5*sin(sweep)*cos(path)",
            "1.5*cos(sweep)",
            "1.5*sin(sweep)*sin(path)",
            "0", "6.283", "0", "3.1416", 1600, "rotate",
            Look.gradient(0x8FB8FF, 0xF5C7FF)),
        new ShapePreset("torus", "shape",
            "(2+0.5*cos(sweep))*cos(path)",
            "0.5*sin(sweep)",
            "(2+0.5*cos(sweep))*sin(path)",
            "0", "6.283", "0", "6.283", 2000, "spin_bob",
            Look.gradient(0xFF9A6B, 0xFFE08A)),
        new ShapePreset("mobius_strip", "shape",
            "(2+sweep*cos(path/2))*cos(path)",
            "sweep*sin(path/2)",
            "(2+sweep*cos(path/2))*sin(path)",
            "0", "6.283", "-0.5", "0.5", 1600, "rotate",
            Look.gradient(0x6BFFC8, 0x6B9BFF)),
        new ShapePreset("trefoil_knot", "shape",
            "0.7*(sin(path)+2*sin(2*path))",
            "-0.7*sin(3*path)",
            "0.7*(cos(path)-2*cos(2*path))",
            "0", "6.283", "0", "0", 700, "rotate",
            Look.gradient(0xFF7BD5, 0x7BC8FF)),
        new ShapePreset("astral_blossom", "shape",
            "(1+0.6*sin(path*7)*sin(sweep))*sin(sweep)*cos(path)",
            "cos(sweep)+0.2*cos(path*7)",
            "(1+0.6*sin(path*7)*sin(sweep))*sin(sweep)*sin(path)",
            "0", "6.283", "0", "3.1416", 2000, "rotate",
            Look.gradient(0xFF9AE0, 0x9AE6FF)),
        new ShapePreset("arcane_sigil_ring", "shape",
            "(2+0.25*sin(path*8)+0.15*cos(path*13))*cos(path)",
            "0.15*sin(path*16)",
            "(2+0.25*sin(path*8)+0.15*cos(path*13))*sin(path)",
            "0", "6.283", "0", "0", 800, "rotate",
            Look.gradient(0xC38BFF, 0xFFD36B))
    };

    public EquationSynthScreen(BlockPos blockPos) {
        super(Component.translatable("block.manifestation.equation_synth"));
        this.blockPos = blockPos;
    }

    @Override
    protected void init() {
        if (!loaded) {
            loaded = true;
            loadFromSynth();
        }
        fields.clear();
        shapeWidgets.clear();
        colorWidgets.clear();
        gradientWidgets.clear();
        solidWidgets.clear();
        exprWidgets.clear();
        motionWidgets.clear();
        valueWidgets.clear();
        chips.clear();

        computeLayout();
        buildTabs();
        buildShapeTab();
        buildColorTab();
        buildMotionTab();
        buildValuesTab();
        buildFooter();

        applyVisibility();
        applyFieldErrorFlags();
        if (fields.get(FieldId.X).visible) {
            setInitialFocus(fields.get(FieldId.X));
        }
        markDirty(true);
    }

    private void computeLayout() {
        int pad = 10;
        frameW = Math.min(this.width - 16, 860);
        frameH = Math.min(this.height - 16, 430);
        frameX = (this.width - frameW) / 2;
        frameY = (this.height - frameH) / 2;
        boolean compact = frameH < 320;
        rowH = compact ? 16 : 18;
        rowGap = compact ? 4 : 6;

        int leftW = Mth.clamp(Math.round(frameW * 0.40f), 236, 330);
        colX = frameX + pad;
        colW = leftW - pad - 4;
        viewX = frameX + leftW + 4;
        viewY = frameY + pad;
        viewW = Math.max(60, frameX + frameW - pad - viewX);
        viewH = frameH - pad * 2;

        tabsY = frameY + pad + 15;
        pageTop = tabsY + rowH + 2;
        contentY = pageTop + rowGap + 4;
        int buttonsY = frameY + frameH - pad - (rowH + 2);
        statusY = buttonsY - 13;
    }

    private void buildTabs() {
        int x = colX + 2;
        int textW = 0;
        for (Tab t : Tab.values()) {
            textW += this.font.width(t.label());
        }
        int gaps = 3 * (Tab.values().length - 1);
        int pad = Mth.clamp((colW - 4 - textW - gaps) / Tab.values().length, 10, 26);
        for (Tab t : Tab.values()) {
            int w = this.font.width(t.label()) + pad;
            addRenderableWidget(new SynthWidgets.TabButton(x, tabsY, w, pageTop - tabsY, pageTop,
                Component.literal(t.label()), () -> tab == t, b -> selectTab(t)));
            x += w + 3;
        }
    }

    private void buildShapeTab() {
        int y = contentY;
        int helpW = rowH + 2;
        shapeWidgets.add(addRenderableWidget(new SynthWidgets.SynthButton(colX, y, colW - helpW - 4, rowH,
            trc("presets_button"), false, b -> openPicker())));
        SynthWidgets.SynthButton help = new SynthWidgets.SynthButton(colX + colW - helpW, y, helpW, rowH,
            Component.literal("?"), false, b -> { });
        help.setTooltip(Tooltip.create(trc("help")));
        help.setTooltipDelay(0);
        shapeWidgets.add(addRenderableWidget(help));

        y += rowH + rowGap;
        shapeWidgets.add(exprField(FieldId.X, colX, y, colW, "x =", xExpr, v -> xExpr = v));
        y += rowH + rowGap;
        shapeWidgets.add(exprField(FieldId.Y, colX, y, colW, "y =", yExpr, v -> yExpr = v));
        y += rowH + rowGap;
        shapeWidgets.add(exprField(FieldId.Z, colX, y, colW, "z =", zExpr, v -> zExpr = v));

        y += rowH + rowGap + 4;
        rangeMinX = colX + LABEL_W;
        rangeHalfW = (colW - LABEL_W - 14) / 2;
        int maxX = rangeMinX + rangeHalfW + 14;
        int maxW = colX + colW - maxX;
        pathRowY = y;
        shapeWidgets.add(numberField(FieldId.PATH_MIN, rangeMinX, y, rangeHalfW, pathMin, v -> pathMin = v));
        shapeWidgets.add(numberField(FieldId.PATH_MAX, maxX, y, maxW, pathMax, v -> pathMax = v));

        y += rowH + rowGap;
        SynthWidgets.ToggleChip sweepToggle = new SynthWidgets.ToggleChip(colX, y, LABEL_W - 6, rowH,
            trc("sweep"), () -> useSweep, b -> {
                useSweep = !useSweep;
                syncSweep();
                markDirty(false);
            });
        sweepToggle.setTooltip(Tooltip.create(trc("sweep.tooltip")));
        shapeWidgets.add(addRenderableWidget(sweepToggle));
        shapeWidgets.add(numberField(FieldId.SWEEP_MIN, rangeMinX, y, rangeHalfW, sweepMin, v -> sweepMin = v));
        shapeWidgets.add(numberField(FieldId.SWEEP_MAX, maxX, y, maxW, sweepMax, v -> sweepMax = v));
        syncSweep();

        y += rowH + rowGap;
        pointsRowY = y;
        SynthWidgets.Field points = numberField(FieldId.POINTS, rangeMinX, y, rangeHalfW, pointCount, v -> pointCount = v);
        points.setFilter(s -> s.length() <= 5 && s.chars().allMatch(Character::isDigit));
        shapeWidgets.add(points);
    }

    private void buildColorTab() {
        int y = contentY;
        String[] modes = {"single", "gradient", "expression"};
        int segW = (colW - 8) / 3;
        for (int i = 0; i < modes.length; i++) {
            String mode = modes[i];
            int x = colX + i * (segW + 4);
            int w = i == modes.length - 1 ? colX + colW - x : segW;
            colorWidgets.add(addRenderableWidget(new SynthWidgets.ToggleChip(x, y, w, rowH, trc("color_mode." + mode),
                () -> colorMode.equals(mode), b -> {
                    colorMode = mode;
                    if (!"gradient".equals(mode)) {
                        activeColorSlot = 0;
                    }
                    applyVisibility();
                    markDirty(false);
                })));
        }

        y += rowH + rowGap + 4;
        colorRow1Y = y;
        int swatchX = colX + LABEL_W;
        int hexX = swatchX + rowH + 6;
        int hexW = Math.min(92, colX + colW - hexX);

        SynthWidgets.Swatch swatchA = new SynthWidgets.Swatch(swatchX, y, rowH, rowH, () -> rgb(colorA),
            () -> "gradient".equals(colorMode) && activeColorSlot == 0, trc("start_colour"), b -> activeColorSlot = 0);
        SynthWidgets.Field hexA = hexField(FieldId.COLOR_A, hexX, y, hexW, colorA, 0);
        solidWidgets.add(addRenderableWidget(swatchA));
        solidWidgets.add(hexA);
        gradientWidgets.add(swatchA);
        gradientWidgets.add(hexA);

        int y2 = y + rowH + rowGap;
        SynthWidgets.Swatch swatchB = new SynthWidgets.Swatch(swatchX, y2, rowH, rowH, () -> rgb(colorB),
            () -> activeColorSlot == 1, trc("end_colour"), b -> activeColorSlot = 1);
        gradientWidgets.add(addRenderableWidget(swatchB));
        gradientWidgets.add(hexField(FieldId.COLOR_B, hexX, y2, hexW, colorB, 1));

        int chipSize = rowH - 4;
        for (int i = 0; i < PALETTE_CHIPS.length; i++) {
            int rgb = PALETTE_CHIPS[i];
            SynthWidgets.Swatch chip = new SynthWidgets.Swatch(colX + LABEL_W + i * (chipSize + 5), 0, chipSize, chipSize,
                () -> rgb, () -> false, Component.literal(String.format(Locale.ROOT, "#%06X", rgb)), b -> applyChip(rgb));
            chips.add(addRenderableWidget(chip));
        }

        int ey = y;
        exprWidgets.add(exprField(FieldId.EXPR_R, colX, ey, colW, "r =", exprR, v -> exprR = v));
        ey += rowH + rowGap;
        exprWidgets.add(exprField(FieldId.EXPR_G, colX, ey, colW, "g =", exprG, v -> exprG = v));
        ey += rowH + rowGap;
        exprWidgets.add(exprField(FieldId.EXPR_B, colX, ey, colW, "b =", exprB, v -> exprB = v));
    }

    private void buildMotionTab() {
        int y = contentY;
        int chipW = (colW - 8) / 3;
        for (int i = 0; i < EquationPreviewRenderer.PRESETS.length; i++) {
            String preset = EquationPreviewRenderer.PRESETS[i];
            int col = i % 3;
            int row = i / 3;
            int x = colX + col * (chipW + 4);
            int w = col == 2 ? colX + colW - x : chipW;
            motionWidgets.add(addRenderableWidget(new SynthWidgets.ToggleChip(x, y + row * (rowH + rowGap), w, rowH,
                trc("motion." + preset), () -> animationPreset.equals(preset), b -> {
                    animationPreset = preset;
                    markDirty(false);
                })));
        }

        y += 2 * (rowH + rowGap) + 4;
        motionWidgets.add(addRenderableWidget(new SynthWidgets.Slider(colX, y, colW, rowH, tr("speed"), 0.1, 4.0, animationSpeed,
            v -> String.format(Locale.ROOT, "%.2fx", v), v -> animationSpeed = v)));
        y += rowH + rowGap;
        SynthWidgets.Slider density = new SynthWidgets.Slider(colX, y, colW, rowH, tr("density"), 0.1, 1.0, renderDensity,
            v -> Math.round(v * 100.0) + "%", v -> renderDensity = v);
        density.setTooltip(Tooltip.create(trc("density.tooltip")));
        motionWidgets.add(addRenderableWidget(density));
        y += rowH + rowGap;
        SynthWidgets.Slider duration = new SynthWidgets.Slider(colX, y, colW, rowH, tr("duration"), 1.0, 60.0, durationTicks / 20.0,
            v -> tr("seconds", Math.round(v)), v -> durationTicks = (int) Math.round(v) * 20);
        duration.setTooltip(Tooltip.create(trc("duration.tooltip")));
        motionWidgets.add(addRenderableWidget(duration));
    }

    private void buildValuesTab() {
        valuesTop = contentY + 2 * 11 + 2;
        int y = valuesTop;
        int exprX = colX + VALUE_NAME_W + 4;
        for (int i = 0; i < VALUE_ROWS; i++) {
            int row = i;
            SynthWidgets.Field name = new SynthWidgets.Field(colX, y, VALUE_NAME_W, rowH, "", trc("value_name.narration", i + 1));
            name.setMaxLength(EquationEvaluator.MAX_VALUE_NAME_CHARS);
            name.setFilter(v -> v.chars().allMatch(c -> c < 128 && (Character.isLetterOrDigit(c) || c == '_')));
            name.setValue(valueNames[i]);
            name.setResponder(v -> {
                valueNames[row] = v;
                markDirty(false);
            });
            fields.put(FieldId.valueName(i), name);
            valueWidgets.add(addRenderableWidget(name));

            SynthWidgets.Field expr = new SynthWidgets.Field(exprX, y, colX + colW - exprX, rowH, "=", trc("value.narration", i + 1));
            expr.setMaxLength(MAX_EXPR_CHARS);
            expr.setFilter(v -> v.indexOf(';') < 0 && v.indexOf('=') < 0);
            expr.setValue(valueExprs[i]);
            expr.moveCursorToStart();
            expr.setResponder(v -> {
                valueExprs[row] = v;
                markDirty(false);
            });
            fields.put(FieldId.valueExpr(i), expr);
            valueWidgets.add(addRenderableWidget(expr));
            y += rowH + rowGap;
        }
    }

    private static String[] emptyRows() {
        String[] rows = new String[VALUE_ROWS];
        java.util.Arrays.fill(rows, "");
        return rows;
    }

    private void setValueRows(String source, boolean updateFields) {
        List<String> entries = EquationEvaluator.splitValueEntries(source);
        for (int i = 0; i < VALUE_ROWS; i++) {
            String name = "";
            String expr = "";
            if (i < entries.size()) {
                String entry = entries.get(i);
                int eq = entry.indexOf('=');
                name = eq < 0 ? "" : entry.substring(0, eq).trim();
                expr = (eq < 0 ? entry : entry.substring(eq + 1)).trim();
            }
            if (updateFields) {
                fields.get(FieldId.valueName(i)).setValue(name);
                fields.get(FieldId.valueExpr(i)).setValue(expr);
            }
            valueNames[i] = name;
            valueExprs[i] = expr;
        }
    }

    private String namedValuesSource(List<Integer> rowOfEntry) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < VALUE_ROWS; i++) {
            String name = valueNames[i].trim();
            String expr = valueExprs[i].trim();
            if (name.isEmpty() && expr.isEmpty()) {
                continue;
            }
            if (out.length() > 0) {
                out.append("; ");
            }
            out.append(name).append(" = ").append(expr);
            if (rowOfEntry != null) {
                rowOfEntry.add(i);
            }
        }
        return out.toString();
    }

    private void buildFooter() {
        int buttonsY = statusY + 13;
        int writeW = Math.round((colW - 6) * 0.62f);
        addRenderableWidget(new SynthWidgets.SynthButton(colX, buttonsY, writeW, rowH + 2,
            trc("write"), true, b -> writeToFocus()));
        addRenderableWidget(new SynthWidgets.SynthButton(colX + writeW + 6, buttonsY, colW - writeW - 6, rowH + 2,
            trc("close"), false, b -> onClose()));
    }

    private SynthWidgets.Field exprField(FieldId id, int x, int y, int w, String prefix, String value, Consumer<String> sink) {
        SynthWidgets.Field field = new SynthWidgets.Field(x, y, w, rowH, prefix, Component.literal(prefix));
        field.setMaxLength(MAX_EXPR_CHARS);
        field.setValue(value);
        field.moveCursorToStart();
        field.setResponder(v -> {
            sink.accept(v);
            markDirty(false);
        });
        fields.put(id, field);
        addRenderableWidget(field);
        return field;
    }

    private SynthWidgets.Field numberField(FieldId id, int x, int y, int w, String value, Consumer<String> sink) {
        SynthWidgets.Field field = new SynthWidgets.Field(x, y, w, rowH, "", Component.literal(id.name()));
        field.setMaxLength(24);
        field.setValue(value);
        field.moveCursorToStart();
        field.setResponder(v -> {
            sink.accept(v);
            markDirty(false);
        });
        fields.put(id, field);
        addRenderableWidget(field);
        return field;
    }

    private SynthWidgets.Field hexField(FieldId id, int x, int y, int w, double[] target, int slot) {
        SynthWidgets.Field field = new SynthWidgets.Field(x, y, w, rowH, "#", trc("hex_colour"));
        field.setMaxLength(6);
        field.setFilter(s -> s.length() <= 6 && s.chars().allMatch(c -> Character.digit(c, 16) >= 0));
        field.setValue(toHex(target));
        field.setResponder(v -> {
            activeColorSlot = slot;
            if (v.length() == 6) {
                int rgb = Integer.parseInt(v, 16);
                target[0] = ((rgb >> 16) & 0xFF) / 255.0;
                target[1] = ((rgb >> 8) & 0xFF) / 255.0;
                target[2] = (rgb & 0xFF) / 255.0;
                field.error = false;
                markDirty(false);
            } else {
                field.error = true;
            }
        });
        fields.put(id, field);
        addRenderableWidget(field);
        return field;
    }

    private void loadFromSynth() {
        if (this.minecraft == null || this.minecraft.level == null) {
            return;
        }
        if (!(this.minecraft.level.getBlockEntity(this.blockPos) instanceof EquationSynthBlockEntity synth)) {
            return;
        }
        if (!synth.hasFocus()) {
            tab = Tab.SHAPE;
            return;
        }
        EquationParticleConfig cfg = synth.getPreviewEquation();
        if (cfg != null) {
            xExpr = cfg.xExpr();
            yExpr = cfg.yExpr();
            zExpr = cfg.zExpr();
            pathMin = formatNumber(cfg.tMin());
            pathMax = formatNumber(cfg.tMax());
            sweepMin = formatNumber(cfg.uMin());
            sweepMax = formatNumber(cfg.uMax());
            pointCount = Integer.toString(cfg.pointCount());
            useSweep = cfg.useU();
            colorMode = cfg.colorMode();
            if ("single".equals(colorMode)) {
                colorA[0] = cfg.fixedR();
                colorA[1] = cfg.fixedG();
                colorA[2] = cfg.fixedB();
            } else {
                colorA[0] = cfg.gradientStartR();
                colorA[1] = cfg.gradientStartG();
                colorA[2] = cfg.gradientStartB();
            }
            colorB[0] = cfg.gradientEndR();
            colorB[1] = cfg.gradientEndG();
            colorB[2] = cfg.gradientEndB();
            exprR = cfg.colorExprR();
            exprG = cfg.colorExprG();
            exprB = cfg.colorExprB();
            setValueRows(cfg.namedValues(), false);
        }
        animationPreset = synth.getAnimationPreset();
        animationSpeed = synth.getAnimationSpeed();
        renderDensity = synth.getRenderDensity();
        durationTicks = synth.getCloudDurationTicks();
    }

    private void selectTab(Tab next) {
        tab = next;
        lastTab = next;
        applyVisibility();
    }

    private void applyVisibility() {
        boolean shape = tab == Tab.SHAPE;
        boolean color = tab == Tab.COLOR;
        boolean motion = tab == Tab.MOTION;
        boolean valuesTab = tab == Tab.VALUES;
        boolean single = color && "single".equals(colorMode);
        boolean gradient = color && "gradient".equals(colorMode);
        boolean expression = color && "expression".equals(colorMode);

        shapeWidgets.forEach(w -> setVisible(w, shape));
        colorWidgets.forEach(w -> setVisible(w, color));
        motionWidgets.forEach(w -> setVisible(w, motion));
        valueWidgets.forEach(w -> setVisible(w, valuesTab));
        exprWidgets.forEach(w -> setVisible(w, expression));
        gradientWidgets.forEach(w -> setVisible(w, false));
        solidWidgets.forEach(w -> setVisible(w, false));
        if (gradient) {
            gradientWidgets.forEach(w -> setVisible(w, true));
        } else if (single) {
            solidWidgets.forEach(w -> setVisible(w, true));
        }

        int chipRow = single ? 1 : 3;
        int chipY = colorRow1Y + chipRow * (rowH + rowGap) + 2;
        for (SynthWidgets.Swatch chip : chips) {
            chip.setY(chipY);
            setVisible(chip, single || gradient);
        }
        if (getFocused() instanceof AbstractWidget focused && !focused.visible) {
            setFocused(null);
        }
    }

    private static void setVisible(AbstractWidget widget, boolean visible) {
        widget.visible = visible;
        widget.active = visible;
    }

    private void syncSweep() {
        for (FieldId id : new FieldId[] {FieldId.SWEEP_MIN, FieldId.SWEEP_MAX}) {
            SynthWidgets.Field f = fields.get(id);
            if (f != null) {
                f.setEditable(useSweep);
            }
        }
    }

    private void applyChip(int rgb) {
        int slot = "gradient".equals(colorMode) ? activeColorSlot : 0;
        SynthWidgets.Field target = fields.get(slot == 0 ? FieldId.COLOR_A : FieldId.COLOR_B);
        if (target != null) {
            target.setValue(String.format(Locale.ROOT, "%06X", rgb));
        }
    }

    private void applyPreset(ShapePreset preset) {
        useSweep = !preset.curve();
        syncSweep();
        fields.get(FieldId.X).setValue(preset.x());
        fields.get(FieldId.Y).setValue(preset.y());
        fields.get(FieldId.Z).setValue(preset.z());
        fields.get(FieldId.PATH_MIN).setValue(preset.pathMin());
        fields.get(FieldId.PATH_MAX).setValue(preset.pathMax());
        fields.get(FieldId.SWEEP_MIN).setValue(preset.sweepMin());
        fields.get(FieldId.SWEEP_MAX).setValue(preset.sweepMax());
        fields.get(FieldId.POINTS).setValue(Integer.toString(preset.points()));
        setValueRows(preset.values(), true);

        Look look = preset.look();
        colorMode = look.mode();
        if ("expression".equals(look.mode())) {
            fields.get(FieldId.EXPR_R).setValue(look.r());
            fields.get(FieldId.EXPR_G).setValue(look.g());
            fields.get(FieldId.EXPR_B).setValue(look.b());
        } else {
            fields.get(FieldId.COLOR_A).setValue(String.format(Locale.ROOT, "%06X", look.colorA()));
            fields.get(FieldId.COLOR_B).setValue(String.format(Locale.ROOT, "%06X", look.colorB()));
        }
        activeColorSlot = 0;
        animationPreset = preset.motion();
        applyVisibility();

        for (FieldId id : FieldId.values()) {
            SynthWidgets.Field f = fields.get(id);
            if (f != null) {
                f.moveCursorToStart();
            }
        }
        markDirty(true);
    }

    private void markDirty(boolean immediate) {
        previewDirty = true;
        dirtyAtMs = immediate ? 0L : Util.getMillis();
    }


    private float ticksSinceOpen() {
        return (Util.getMillis() - openedAtMs) / 50.0f;
    }

    private void rebuildPreview() {
        fieldErrors.clear();
        String error = null;
        double vPathMin = number(FieldId.PATH_MIN, pathMin, 0.0);
        double vPathMax = number(FieldId.PATH_MAX, pathMax, Math.PI * 2.0);
        double vSweepMin = number(FieldId.SWEEP_MIN, sweepMin, 0.0);
        double vSweepMax = number(FieldId.SWEEP_MAX, sweepMax, Math.PI * 2.0);
        int vPoints = (int) number(FieldId.POINTS, pointCount, 2000);
        if (!fieldErrors.isEmpty()) {
            error = tr("error.not_a_number");
        } else if (vPoints < EquationParticleConfig.MIN_POINTS || vPoints > EquationParticleConfig.MAX_POINTS) {
            fieldErrors.add(FieldId.POINTS);
            error = describe("invalid_point_count");
        }

        EquationParticleConfig config = buildConfig(vPathMin, vPathMax, vSweepMin, vSweepMax, vPoints).normalized();
        double time = ticksSinceOpen();
        if (error == null) {
            error = checkExpressions(config, time);
        }
        if (error != null) {
            fail(error);
            return;
        }

        List<EquationParticleGenerator.GeneratedPoint> points;
        try {
            points = EquationParticleGenerator.generate(config,
                ManifestationClientLimits.MAX_EQUATION_POINTS_RENDER,
                ManifestationClientLimits.MAX_EQUATION_EVAL_BUDGET_RENDER,
                time);
        } catch (IllegalArgumentException ex) {
            fail(tr("error.shape", describe(ex.getMessage())));
            return;
        }

        boolean timeDependent = EquationParticleGenerator.usesTime(config);
        renderer.setShape(config, points, computeFit(config, points, timeDependent, time, animationPreset));
        previewConfig = config;
        previewTimeDependent = timeDependent;
        previewStale = false;
        previewPoints = points.size();
        this.error = "";
        applyFieldErrorFlags();
    }

    private void fail(String message) {
        error = message;
        previewStale = renderer.hasGeometry();
        applyFieldErrorFlags();
    }

    private void applyFieldErrorFlags() {
        for (var entry : fields.entrySet()) {
            if (entry.getKey() == FieldId.COLOR_A || entry.getKey() == FieldId.COLOR_B) {
                continue;
            }
            entry.getValue().error = fieldErrors.contains(entry.getKey());
        }
    }

    private double number(FieldId id, String raw, double fallback) {
        String s = raw == null ? "" : raw.trim();
        if (s.isEmpty()) {
            return fallback;
        }
        try {
            double v = Double.parseDouble(s);
            if (Double.isFinite(v)) {
                return v;
            }
        } catch (NumberFormatException ignored) {
        }
        fieldErrors.add(id);
        return fallback;
    }

    private EquationParticleConfig buildConfig(double vPathMin, double vPathMax, double vSweepMin, double vSweepMax, int vPoints) {
        return new EquationParticleConfig(
            xExpr, yExpr, zExpr,
            vPathMin, vPathMax, vSweepMin, vSweepMax,
            useSweep, vPoints, colorMode,
            colorA[0], colorA[1], colorA[2],
            colorA[0], colorA[1], colorA[2],
            colorB[0], colorB[1], colorB[2],
            exprR, exprG, exprB,
            namedValuesSource(null)
        );
    }

    private String checkExpressions(EquationParticleConfig config, double time) {
        List<Integer> rowOfEntry = new ArrayList<>();
        namedValuesSource(rowOfEntry);
        EquationEvaluator.Values values;
        try {
            values = EquationEvaluator.parseValues(config.namedValues());
        } catch (EquationEvaluator.ValueException ex) {
            int row = ex.index < rowOfEntry.size() ? rowOfEntry.get(ex.index) : VALUE_ROWS - 1;
            String code = ex.getMessage() == null ? "" : ex.getMessage();
            boolean nameProblem = code.startsWith("value_") && !code.equals("value_missing_equals");
            fieldErrors.add(nameProblem ? FieldId.valueName(row) : FieldId.valueExpr(row));
            return ex.name.isEmpty()
                ? tr("error.value_row", row + 1, describe(code))
                : tr("error.value_named", ex.name, describe(code));
        }
        String first = null;
        List<Object[]> checks = new ArrayList<>();
        checks.add(new Object[] {FieldId.X, "field.x", config.xExpr()});
        checks.add(new Object[] {FieldId.Y, "field.y", config.yExpr()});
        checks.add(new Object[] {FieldId.Z, "field.z", config.zExpr()});
        if ("expression".equals(config.colorMode())) {
            checks.add(new Object[] {FieldId.EXPR_R, "field.red", config.colorExprR()});
            checks.add(new Object[] {FieldId.EXPR_G, "field.green", config.colorExprG()});
            checks.add(new Object[] {FieldId.EXPR_B, "field.blue", config.colorExprB()});
        }
        double u = config.useU() ? config.uMin() : 0.0;
        for (Object[] check : checks) {
            try {
                EquationEvaluator.compile((String) check[2], values).eval(config.tMin(), u, time);
            } catch (IllegalArgumentException ex) {
                fieldErrors.add((FieldId) check[0]);
                if (first == null) {
                    first = tr("error.field", tr((String) check[1]), describe(ex.getMessage()));
                }
            }
        }
        return first;
    }

    private static EquationPreviewRenderer.Fit computeFit(
        EquationParticleConfig config,
        List<EquationParticleGenerator.GeneratedPoint> points,
        boolean timeDependent,
        double time,
        String preset
    ) {
        List<Vec3> all = new ArrayList<>(points.size() * (timeDependent ? 2 : 1));
        for (EquationParticleGenerator.GeneratedPoint p : points) {
            all.add(p.offset());
        }
        if (timeDependent) {
            for (double dt : new double[] {10.0, 25.0, 50.0, 100.0}) {
                try {
                    for (EquationParticleGenerator.GeneratedPoint p : EquationParticleGenerator.generate(config, 600,
                        ManifestationClientLimits.MAX_EQUATION_EVAL_BUDGET_RENDER, time + dt)) {
                        all.add(p.offset());
                    }
                } catch (IllegalArgumentException ignored) {
                }
            }
        }

        double minX = Double.POSITIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY;
        double minZ = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY;
        double maxY = Double.NEGATIVE_INFINITY;
        double maxZ = Double.NEGATIVE_INFINITY;
        for (Vec3 p : all) {
            minX = Math.min(minX, p.x);
            minY = Math.min(minY, p.y);
            minZ = Math.min(minZ, p.z);
            maxX = Math.max(maxX, p.x);
            maxY = Math.max(maxY, p.y);
            maxZ = Math.max(maxZ, p.z);
        }

        boolean rotating = "rotate".equals(preset) || "spin_bob".equals(preset) || "orbit".equals(preset);
        double cx = rotating ? 0.0 : (minX + maxX) * 0.5;
        double cy = (minY + maxY) * 0.5;
        double cz = rotating ? 0.0 : (minZ + maxZ) * 0.5;
        double radius = 0.0;
        for (Vec3 p : all) {
            double dx = p.x - cx;
            double dy = p.y - cy;
            double dz = p.z - cz;
            radius = Math.max(radius, Math.sqrt(dx * dx + dy * dy + dz * dz));
        }
        switch (preset) {
            case "bob", "spin_bob", "orbit" -> radius += 0.08;
            case "pulse" -> radius = radius * 1.18 + Math.sqrt(cx * cx + cy * cy + cz * cz) * 0.18;
            default -> { }
        }
        return new EquationPreviewRenderer.Fit(
            (float) cx, (float) cy, (float) cz,
            (float) Math.max(0.05, radius * 1.04),
            maxX - minX, maxY - minY, maxZ - minZ
        );
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        long now = Util.getMillis();
        SynthWidgets.frameDelta = Mth.clamp((now - lastFrameMs) / 1000.0f, 0.0f, 0.1f);
        lastFrameMs = now;
        float seconds = (now - openedAtMs) / 1000.0f;
        MenuPainter.setTime(seconds);

        if (previewDirty && now - dirtyAtMs >= DEBOUNCE_MS) {
            previewDirty = false;
            rebuildPreview();
        }

        float appear = easeOut(Mth.clamp(seconds / 0.35f, 0.0f, 1.0f));
        renderBackground(g);
        float sigilRadius = Math.min(Math.max(frameW, frameH) * 0.5f + 30.0f, Math.min(this.width, this.height) * 0.5f - 4.0f);
        MenuPainter.sigil(g, this.width / 2.0f, this.height / 2.0f, sigilRadius, appear, 1.0f, P);
        drawFrame(g, seconds, appear);
        drawHeader(g);
        drawViewport(g, seconds);
        SynthWidgets.drawPage(g, colX - 5, pageTop, colW + 10, statusY - 5 - pageTop);
        drawTabDecorations(g);

        int mx = pickerOpen ? -10000 : mouseX;
        int my = pickerOpen ? -10000 : mouseY;
        super.render(g, mx, my, partialTick);
        drawError(g);

        if (pickerOpen) {
            drawPicker(g, mouseX, mouseY);
        }
    }

    private void drawFrame(GuiGraphics g, float seconds, float appear) {
        float breath = 0.5f + 0.5f * Mth.sin(seconds * 1.6f);
        float dissolve = 1.0f - appear;
        MenuPainter.box(frameX, frameY + 2, frameW, frameH)
            .radius(7.0f)
            .fill(a(0x000000, 0.35f))
            .glow(a(0x000000, 0.38f), 14.0f)
            .dissolve(dissolve)
            .draw(g);
        MenuPainter.box(frameX, frameY, frameW, frameH)
            .radius(6.0f)
            .fill(a(P.ink(), 0.94f), a(P.inkDeep(), 0.96f))
            .border(a(P.accentSoft(), 0.95f))
            .glow(a(P.glow(), 0.12f + 0.05f * breath), 8.0f)
            .aether(0.09f)
            .innerLight(0.06f)
            .topHighlight(0.9f)
            .glint(0.45f)
            .dissolve(dissolve)
            .draw(g);
        float gem = Mth.clamp((appear - 0.6f) / 0.4f, 0.0f, 1.0f);
        if (gem > 0.0f) {
            int color = a(P.accent(), gem);
            int glow = a(P.glow(), 0.6f * gem);
            MenuPainter.diamond(g, frameX + 6, frameY + 6, 4.0f, color, glow, 4.0f);
            MenuPainter.diamond(g, frameX + frameW - 6, frameY + 6, 4.0f, color, glow, 4.0f);
            MenuPainter.diamond(g, frameX + 6, frameY + frameH - 6, 4.0f, color, glow, 4.0f);
            MenuPainter.diamond(g, frameX + frameW - 6, frameY + frameH - 6, 4.0f, color, glow, 4.0f);
        }
    }

    private void drawHeader(GuiGraphics g) {
        int titleY = frameY + 10;
        MenuPainter.diamond(g, colX + 3.5f, titleY + 3.5f, 4.0f, opaque(P.accent()), a(P.glow(), 0.7f), 4.0f);
        g.drawString(this.font, this.title, colX + 11, titleY, opaque(P.textBright()), false);
    }

    private void drawViewport(GuiGraphics g, float seconds) {
        float ticks = ticksSinceOpen();
        renderer.renderBackdrop(g, viewX, viewY, viewW, viewH, seconds, P);
        renderer.renderPoints(g, viewX, viewY, viewW, viewH, ticks, ticks, (float) animationSpeed, animationPreset,
            previewStale ? 0.3f : 1.0f);
        MenuPainter.box(viewX, viewY, viewW, viewH)
            .radius(4.0f)
            .border(a(P.accentSoft(), 0.85f))
            .glow(a(P.glow(), 0.10f), 6.0f)
            .draw(g);

        int tx = viewX + 8;
        int ty = viewY + 7;
        g.drawString(this.font, tr("preview.title"), tx, ty, opaque(P.accent()), false);
        if (renderer.hasGeometry()) {
            EquationPreviewRenderer.Fit fit = renderer.fit();
            String info = tr("preview.info", String.format(Locale.ROOT, "%,d", previewPoints),
                oneDecimal(fit.sizeX()), oneDecimal(fit.sizeY()), oneDecimal(fit.sizeZ()));
            g.drawString(this.font, SynthWidgets.fit(info, viewW - 16), tx, ty + 11, opaque(P.textMuted()), false);
        }

        if (renderer.usingCpuFallback() && renderer.hasGeometry()) {
            drawBadge(g, viewX + viewW - 8, ty - 2, tr("preview.cpu_fallback"), 0xFFB86B);
        }

        if (previewStale) {
            String msg = tr("preview.stale");
            int w = this.font.width(msg);
            int cx = viewX + viewW / 2;
            MenuPainter.box(cx - w / 2 - 8, viewY + 30, w + 16, 14).radius(7.0f)
                .fill(a(0x3A0F1A, 0.9f)).border(a(SynthWidgets.ERROR, 0.8f)).draw(g);
            g.drawString(this.font, msg, cx - w / 2, viewY + 33, opaque(SynthWidgets.ERROR), false);
        } else if (!renderer.hasGeometry()) {
            String msg = error.isEmpty() ? tr("preview.loading") : tr("preview.fix");
            SynthWidgets.drawCentered(g, Component.literal(msg), viewX + viewW / 2, viewY + viewH / 2 - 4, viewW - 20, opaque(P.textMuted()));
        }

        float[] axes = renderer.gizmoAxes(13.0f);
        float gx = viewX + 22.0f;
        float gy = viewY + viewH - 22.0f;
        String[] names = {"X", "Y", "Z"};
        int[] colors = {0xFF6070, 0x70FF88, 0x70A0FF};
        for (int i = 0; i < 3; i++) {
            float ex = gx + axes[i * 2] * 1.45f;
            float ey = gy + axes[i * 2 + 1] * 1.45f;
            g.drawString(this.font, names[i], Math.round(ex) - 2, Math.round(ey) - 4, opaque(colors[i]), false);
        }

        String hint = viewW > 260 ? tr("preview.controls") : tr("preview.controls.short");
        int hw = this.font.width(hint);
        g.drawString(this.font, hint, viewX + viewW - 8 - hw, viewY + viewH - 13, a(P.textMuted(), 0.8f), false);
    }

    private int drawBadge(GuiGraphics g, int right, int y, String text, int rgb) {
        int w = this.font.width(text) + 10;
        int x = right - w;
        MenuPainter.box(x, y, w, 12).radius(6.0f)
            .fill(a(rgb, 0.16f)).border(a(rgb, 0.7f)).glow(a(rgb, 0.2f), 4.0f).draw(g);
        g.drawString(this.font, text, x + 5, y + 2, opaque(rgb), false);
        return x - 4;
    }

    private void drawTabDecorations(GuiGraphics g) {
        int muted = opaque(P.textMuted());
        int textOff = (rowH - 8) / 2;
        switch (tab) {
            case SHAPE -> {
                g.drawString(this.font, tr("label.path"), colX + 2, pathRowY + textOff, muted, false);
                drawRangeArrow(g, pathRowY);
                drawRangeArrow(g, pathRowY + rowH + rowGap);
                g.drawString(this.font, tr("label.points"), colX + 2, pointsRowY + textOff, muted, false);
                int maxShown = ManifestationClientLimits.MAX_EQUATION_POINTS_RENDER;
                int requested = (int) parseOr(pointCount, 0);
                String maxText = String.format(Locale.ROOT, "%,d", maxShown);
                String hint = requested > maxShown ? tr("label.only_drawn", maxText) : tr("label.max_drawn", maxText);
                int hintX = rangeMinX + rangeHalfW + 14;
                g.drawString(this.font, SynthWidgets.fit(hint, colX + colW - hintX), hintX, pointsRowY + textOff,
                    requested > maxShown ? opaque(0xFFB86B) : a(P.textMuted(), 0.75f), false);
            }
            case COLOR -> {
                boolean single = "single".equals(colorMode);
                boolean gradient = "gradient".equals(colorMode);
                if (single || gradient) {
                    g.drawString(this.font, tr(single ? "label.color" : "label.start"), colX + 2, colorRow1Y + textOff, muted, false);
                    int chipRow = single ? 1 : 3;
                    g.drawString(this.font, tr("label.palette"), colX + 2, colorRow1Y + chipRow * (rowH + rowGap) + textOff, muted, false);
                }
                if (gradient) {
                    int row2 = colorRow1Y + rowH + rowGap;
                    g.drawString(this.font, tr("label.end"), colX + 2, row2 + textOff, muted, false);
                    drawGradientBar(g, colX + LABEL_W, row2 + rowH + rowGap + (rowH - 8) / 2, colW - LABEL_W, 8);
                }
                if ("expression".equals(colorMode)) {
                    int y = colorRow1Y + 3 * (rowH + rowGap);
                    g.drawString(this.font, SynthWidgets.fit(tr("color.expression_hint"), colW), colX + 2, y, muted, false);
                }
            }
            case VALUES -> {
                g.drawString(this.font, SynthWidgets.fit(tr("values.intro.1"), colW), colX + 2, contentY, muted, false);
                g.drawString(this.font, SynthWidgets.fit(tr("values.intro.2"), colW), colX + 2, contentY + 11, muted, false);
                int y = valuesTop + VALUE_ROWS * (rowH + rowGap) + 2;
                if (y + 10 < statusY) {
                    g.drawString(this.font, SynthWidgets.fit(tr("values.order_hint"), colW),
                        colX + 2, y, a(P.textMuted(), 0.8f), false);
                }
            }
            case MOTION -> {
                int y = contentY + 2 * (rowH + rowGap) + 4 + 3 * (rowH + rowGap) + 2;
                if (y + 10 < statusY) {
                    g.drawString(this.font, SynthWidgets.fit(tr("motion.hint"), colW),
                        colX + 2, y, a(P.textMuted(), 0.8f), false);
                }
            }
        }
    }

    private void drawRangeArrow(GuiGraphics g, int rowY) {
        int x = rangeMinX + rangeHalfW + 7;
        int y = rowY + rowH / 2;
        MenuPainter.diamond(g, x, y, 3.0f, a(P.accentSoft(), 0.9f), 0, 0.0f);
    }

    private void drawGradientBar(GuiGraphics g, int x, int y, int w, int h) {
        int segments = 32;
        for (int i = 0; i < segments; i++) {
            double f = i / (double) (segments - 1);
            int rgb = rgb(new double[] {
                Mth.lerp(f, colorA[0], colorB[0]),
                Mth.lerp(f, colorA[1], colorB[1]),
                Mth.lerp(f, colorA[2], colorB[2])
            });
            int x0 = x + (w * i) / segments;
            int x1 = x + (w * (i + 1)) / segments;
            g.fill(x0, y, x1, y + h, opaque(rgb));
        }
        MenuPainter.box(x, y, w, h).radius(2.0f).border(a(P.accentSoft(), 0.8f)).draw(g);
    }

    private void drawError(GuiGraphics g) {
        if (error.isEmpty()) {
            return;
        }
        int color = SynthWidgets.ERROR;
        MenuPainter.diamond(g, colX + 3.5f, statusY + 3.5f, 3.5f, opaque(color), a(color, 0.6f), 4.0f);
        g.drawString(this.font, SynthWidgets.fit(error, colW - 12), colX + 11, statusY, opaque(color), false);
    }

    private int pickerW() {
        return Math.min(320, this.width - 40);
    }

    private int pickerH() {
        return Math.min(340, this.height - 40);
    }

    private int pickerVisibleRows() {
        return Math.max(1, (pickerH() - 38) / 16);
    }

    private void openPicker() {
        pickerOpen = true;
        pickerScroll = Mth.clamp(pickerScroll, 0, Math.max(0, SHAPES.length - pickerVisibleRows()));
        setFocused(null);
    }

    private int pickerRowAt(double mouseX, double mouseY) {
        int px = (this.width - pickerW()) / 2;
        int py = (this.height - pickerH()) / 2;
        int listTop = py + 28;
        if (mouseX < px + 8 || mouseX > px + pickerW() - 14 || mouseY < listTop) {
            return -1;
        }
        int row = (int) ((mouseY - listTop) / 16);
        if (row >= pickerVisibleRows()) {
            return -1;
        }
        int index = pickerScroll + row;
        return index < SHAPES.length ? index : -1;
    }

    private void drawPicker(GuiGraphics g, int mouseX, int mouseY) {
        g.pose().pushPose();
        g.pose().translate(0.0f, 0.0f, 200.0f);
        g.fill(0, 0, this.width, this.height, 0x99000000);
        int pw = pickerW();
        int ph = pickerH();
        int px = (this.width - pw) / 2;
        int py = (this.height - ph) / 2;
        MenuPainter.box(px, py, pw, ph)
            .radius(6.0f)
            .fill(a(P.ink(), 0.97f), a(P.inkDeep(), 0.98f))
            .border(a(P.accentSoft(), 0.95f))
            .glow(a(P.glow(), 0.2f), 10.0f)
            .aether(0.08f)
            .topHighlight(0.9f)
            .draw(g);
        g.drawString(this.font, tr("picker.title"), px + 12, py + 10, opaque(P.textBright()), false);
        String esc = tr("picker.close_hint");
        g.drawString(this.font, esc, px + pw - 12 - this.font.width(esc), py + 10, opaque(P.textMuted()), false);
        MenuPainter.box(px + 10, py + 22, pw - 20, 1).fill(a(P.accentSoft(), 0.9f)).fade(0.3f, 0.3f).draw(g);

        int listTop = py + 28;
        int visible = pickerVisibleRows();
        int hovered = pickerRowAt(mouseX, mouseY);
        for (int row = 0; row < visible; row++) {
            int index = pickerScroll + row;
            if (index >= SHAPES.length) {
                break;
            }
            ShapePreset preset = SHAPES[index];
            int ry = listTop + row * 16;
            boolean hot = index == hovered;
            if (hot) {
                MenuPainter.box(px + 8, ry, pw - 22, 15)
                    .radius(3.0f)
                    .fill(a(P.actionHi(), 0.9f), a(P.action(), 0.9f))
                    .border(opaque(P.accent()))
                    .glow(a(P.glow(), 0.3f), 5.0f)
                    .draw(g);
            }
            MenuPainter.diamond(g, px + 16, ry + 7.5f, 3.0f, hot ? opaque(P.accent()) : a(P.accentSoft(), 0.8f), 0, 0.0f);
            g.drawString(this.font, preset.displayName(), px + 24, ry + 4, hot ? opaque(P.textBright()) : opaque(P.text()), false);
            String kind = preset.displayTag();
            g.drawString(this.font, kind, px + pw - 20 - this.font.width(kind), ry + 4, a(P.textMuted(), hot ? 1.0f : 0.7f), false);
        }

        if (SHAPES.length > visible) {
            int railX = px + pw - 10;
            int railH = visible * 16;
            MenuPainter.box(railX, listTop, 2, railH).radius(1.0f).fill(a(P.accentSoft(), 0.3f)).draw(g);
            int thumbH = Math.max(12, railH * visible / SHAPES.length);
            int thumbY = listTop + (railH - thumbH) * pickerScroll / Math.max(1, SHAPES.length - visible);
            MenuPainter.box(railX, thumbY, 2, thumbH).radius(1.0f).fill(opaque(P.accent())).glow(a(P.glow(), 0.4f), 3.0f).draw(g);
        }
        g.pose().popPose();
    }

    private boolean inViewport(double x, double y) {
        return x >= viewX && x < viewX + viewW && y >= viewY && y < viewY + viewH;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (pickerOpen) {
            int index = pickerRowAt(mouseX, mouseY);
            int px = (this.width - pickerW()) / 2;
            int py = (this.height - pickerH()) / 2;
            boolean outside = mouseX < px || mouseX > px + pickerW() || mouseY < py || mouseY > py + pickerH();
            if (index >= 0 && button == 0) {
                pickerOpen = false;
                applyPreset(SHAPES[index]);
            } else if (outside) {
                pickerOpen = false;
            }
            return true;
        }
        if (button == 0 && inViewport(mouseX, mouseY)) {
            long now = Util.getMillis();
            if (now - lastViewClickMs < 300L) {
                renderer.resetCamera();
            }
            lastViewClickMs = now;
            draggingView = true;
            setFocused(null);
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (draggingView) {
            renderer.yaw += (float) dragX * 0.012f;
            renderer.pitch = Mth.clamp(renderer.pitch + (float) dragY * 0.012f, -1.45f, 1.45f);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (draggingView && button == 0) {
            draggingView = false;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        if (pickerOpen) {
            int maxScroll = Math.max(0, SHAPES.length - pickerVisibleRows());
            pickerScroll = Mth.clamp(pickerScroll - (int) Math.signum(amount), 0, maxScroll);
            return true;
        }
        if (inViewport(mouseX, mouseY)) {
            renderer.zoom = Mth.clamp(renderer.zoom * (float) Math.pow(1.12, amount), 0.35f, 4.0f);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, amount);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (pickerOpen) {
            if (keyCode == 256) {
                pickerOpen = false;
            }
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        return !pickerOpen && super.charTyped(codePoint, modifiers);
    }

    @Override
    public void tick() {
        fields.values().forEach(EditBox::tick);
        if (renderer.usingCpuFallback() && previewTimeDependent && previewConfig != null && !previewStale) {
            try {
                renderer.uploadPositions(EquationParticleGenerator.generate(previewConfig,
                    ManifestationClientLimits.MAX_EQUATION_POINTS_RENDER,
                    ManifestationClientLimits.MAX_EQUATION_EVAL_BUDGET_RENDER,
                    ticksSinceOpen()));
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    @Override
    public void removed() {
        renderer.close();
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private void writeToFocus() {
        fieldErrors.clear();
        double vPathMin = number(FieldId.PATH_MIN, pathMin, 0.0);
        double vPathMax = number(FieldId.PATH_MAX, pathMax, Math.PI * 2.0);
        double vSweepMin = number(FieldId.SWEEP_MIN, sweepMin, 0.0);
        double vSweepMax = number(FieldId.SWEEP_MAX, sweepMax, Math.PI * 2.0);
        int vPoints = (int) number(FieldId.POINTS, pointCount, 2000);
        if (!fieldErrors.isEmpty()) {
            fail(tr("error.write_not_a_number"));
            return;
        }

        EquationParticleConfig config;
        try {
            EquationParticleConfig raw = buildConfig(vPathMin, vPathMax, vSweepMin, vSweepMax, vPoints);
            raw.validateStrict();
            config = raw.normalized();
            String error = checkExpressions(config, 0.0);
            if (error != null) {
                fail(tr("error.write", error));
                return;
            }
        } catch (IllegalArgumentException ex) {
            fail(tr("error.write", describe(ex.getMessage())));
            return;
        }

        var buf = PacketByteBufs.create();
        buf.writeBlockPos(blockPos);
        buf.writeNbt(config.serializeToNbt());
        buf.writeUtf(animationPreset, 32);
        buf.writeDouble(animationSpeed);
        buf.writeDouble(renderDensity);
        buf.writeVarInt(durationTicks);
        ClientPlayNetworking.send(ManifestationNetworking.WRITE_EQUATION_PARTICLE_C2S, buf);
        this.error = "";
    }

    static String describe(String code) {
        if (code == null || code.isBlank()) {
            return tr("error.code.unknown");
        }
        int idx = code.indexOf("_at_");
        String base = idx >= 0 ? code.substring(0, idx) : code;
        for (String prefix : new String[] {"bad_char_", "unknown_name_", "unknown_function_", "expected_symbol_"}) {
            if (base.startsWith(prefix)) {
                return tr("error.code." + prefix.substring(0, prefix.length() - 1), base.substring(prefix.length()));
            }
        }
        return switch (base) {
            case "no_valid_points", "budget_exhausted" -> tr("error.code.no_points");
            case "invalid_point_count" -> tr("error.code.invalid_point_count", EquationParticleConfig.MIN_POINTS,
                String.format(Locale.ROOT, "%,d", EquationParticleConfig.MAX_POINTS));
            case "equation_too_long", "color_expression_too_long" -> tr("error.code.equation_too_long");
            default -> I18n.exists(LANG + "error.code." + base) ? tr("error.code." + base) : base.replace('_', ' ');
        };
    }

    private static String tr(String key, Object... args) {
        return I18n.get(LANG + key, args);
    }

    private static Component trc(String key, Object... args) {
        return Component.translatable(LANG + key, args);
    }

    private static String oneDecimal(double value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }

    private static double parseOr(String raw, double fallback) {
        try {
            return Double.parseDouble(raw.trim());
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }

    private static String formatNumber(double value) {
        if (value == Math.rint(value) && Math.abs(value) < 1.0e9) {
            return Long.toString((long) value);
        }
        return Double.toString(value);
    }

    private static int rgb(double[] c) {
        int r = (int) Math.round(Mth.clamp(c[0], 0.0, 1.0) * 255.0);
        int gr = (int) Math.round(Mth.clamp(c[1], 0.0, 1.0) * 255.0);
        int b = (int) Math.round(Mth.clamp(c[2], 0.0, 1.0) * 255.0);
        return (r << 16) | (gr << 8) | b;
    }

    private static String toHex(double[] c) {
        return String.format(Locale.ROOT, "%06X", rgb(c));
    }

    private static float easeOut(float t) {
        float inv = 1.0f - t;
        return 1.0f - inv * inv * inv;
    }
}
