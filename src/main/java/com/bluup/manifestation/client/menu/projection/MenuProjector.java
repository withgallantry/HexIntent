package com.bluup.manifestation.client.menu.projection;

import com.bluup.manifestation.client.menu.ui.MenuScreen;
import com.bluup.manifestation.common.ManifestationNetworking;
import com.bluup.manifestation.common.menu.MenuEntry;
import com.bluup.manifestation.common.menu.MenuEntryState;
import com.bluup.manifestation.common.menu.ProjectedMenu;
import com.bluup.manifestation.common.menu.ProjectionHost;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

public final class MenuProjector {

    private static final double FIND_RANGE = 48.0;
    private static final double KEEP_RANGE = 56.0;
    private static final double DRAW_RANGE = 40.0;
    private static final int MAX_DRAWN = 6;
    private static final int SCAN_INTERVAL = 10;
    private static final double REACH = 8.0;
    private static final double PANEL_MARGIN = 2.0;
    private static final int OFF_CANVAS = -10_000;
    private static final int FOOTER_COLOR = 0xFFD9CCF7;
    private static final int FOOTER_BACKING = 0xC0140F24;

    private static final Map<BlockPos, Projection> projections = new LinkedHashMap<>();
    @Nullable
    private static Projection hovered;
    @Nullable
    private static Projection pressed;
    @Nullable
    private static Projection typingIn;
    private static boolean typing;
    private static final Set<Integer> capturedButtons = new HashSet<>();
    private static int scanCountdown;

    private MenuProjector() {
    }

    public static void register() {
        ProjectionCanvas.register();
        ClientTickEvents.END_CLIENT_TICK.register(MenuProjector::tick);
        WorldRenderEvents.START.register(context -> {
            ProjectionCanvas.clearDeferred();
            ProjectionSparks.clearDeferred();
        });
        WorldRenderEvents.AFTER_TRANSLUCENT.register(MenuProjector::renderWorld);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(MenuProjector::clear));
    }

    private static void tick(Minecraft mc) {
        tickProjections(mc);
        ProjectionSparks.tick(mc);
        syncTyping();
    }

    private static void tickProjections(Minecraft mc) {
        ClientLevel level = mc.level;
        LocalPlayer player = mc.player;
        if (level == null || player == null) {
            clear();
            return;
        }
        Vec3 eye = player.getEyePosition();

        Iterator<Projection> known = projections.values().iterator();
        while (known.hasNext()) {
            Projection projection = known.next();
            BlockEntity host = level.dimension().equals(projection.dimension)
                ? level.getBlockEntity(projection.geometry.pos()) : null;
            ProjectedMenu menu = host instanceof ProjectionHost found ? found.projection() : null;
            if (menu == null
                || !menu.id().equals(projection.menuId)
                || facingOf(host.getBlockState()) != projection.geometry.facing()
                || eye.distanceToSqr(projection.geometry.center()) > KEEP_RANGE * KEEP_RANGE) {
                known.remove();
                discard(projection);
                scanCountdown = 0;
                continue;
            }
            ProjectionHost source = (ProjectionHost) host;
            projection.sendEdits();
            if (source.revision() != projection.revision) {
                projection.revision = source.revision();
                projection.sync(menu);
            }
            projection.caption = source.projectionCaption(level.getGameTime());
            projection.screen.tick();
        }

        if (--scanCountdown <= 0) {
            scanCountdown = SCAN_INTERVAL;
            forEachBlockEntityNear(level, eye, FIND_RANGE, blockEntity -> {
                if (!(blockEntity instanceof ProjectionHost host)) {
                    return;
                }
                ProjectedMenu menu = host.projection();
                if (menu == null || projections.containsKey(blockEntity.getBlockPos())) {
                    return;
                }
                if (eye.distanceToSqr(ProjectionGeometry.centerOf(blockEntity.getBlockPos())) <= FIND_RANGE * FIND_RANGE) {
                    projections.put(blockEntity.getBlockPos().immutable(), open(mc, level, blockEntity, host, menu));
                }
            });
        }
    }

    private static Projection open(
        Minecraft mc,
        ClientLevel level,
        BlockEntity blockEntity,
        ProjectionHost host,
        ProjectedMenu menu
    ) {
        Projection projection = new Projection(
            level.dimension(),
            ProjectionGeometry.of(blockEntity.getBlockPos(), facingOf(blockEntity.getBlockState()))
        );
        projection.menuId = menu.id();
        projection.entries = menu.payload().entries();
        projection.revision = host.revision();
        projection.caption = host.projectionCaption(level.getGameTime());
        MenuScreen screen = new MenuScreen(menu.payload(), InteractionHand.MAIN_HAND, projection);
        projection.screen = screen;
        screen.init(mc, ProjectionCanvas.SIZE, ProjectionCanvas.SIZE);
        projection.begin(menu);
        return projection;
    }

    public static void receiveState(BlockPos pos, UUID menuId, boolean answer, Map<Integer, MenuEntryState> states) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !(level.getBlockEntity(pos) instanceof ProjectionHost host)) {
            return;
        }
        ProjectedMenu menu = host.projection();
        if (menu == null || !menu.id().equals(menuId)) {
            return;
        }
        states.forEach(menu::setState);

        Projection projection = projections.get(pos);
        if (projection == null || !menuId.equals(projection.menuId)) {
            return;
        }
        if (answer) {
            projection.answered(states.keySet());
        }
        projection.sync(menu);
    }

    private static void clear() {
        for (Projection projection : projections.values()) {
            discard(projection);
        }
        projections.clear();
    }

    private static void discard(Projection projection) {
        if (hovered == projection) {
            hovered = null;
        }
        if (pressed == projection) {
            pressed = null;
        }
        if (typingIn == projection) {
            typingIn = null;
        }
        projection.screen.removed();
        projection.canvas.close();
    }

    private static void forEachBlockEntityNear(ClientLevel level, Vec3 eye, double range, Consumer<BlockEntity> action) {
        int reach = Mth.ceil(range + ProjectionGeometry.SIZE);
        int minChunkX = SectionPos.blockToSectionCoord(Mth.floor(eye.x) - reach);
        int maxChunkX = SectionPos.blockToSectionCoord(Mth.floor(eye.x) + reach);
        int minChunkZ = SectionPos.blockToSectionCoord(Mth.floor(eye.z) - reach);
        int maxChunkZ = SectionPos.blockToSectionCoord(Mth.floor(eye.z) + reach);
        for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
            for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
                LevelChunk chunk = level.getChunkSource().getChunk(chunkX, chunkZ, false);
                if (chunk == null) {
                    continue;
                }
                for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
                    action.accept(blockEntity);
                }
            }
        }
    }

    private static Direction facingOf(BlockState state) {
        return state.hasProperty(HorizontalDirectionalBlock.FACING)
            ? state.getValue(HorizontalDirectionalBlock.FACING)
            : Direction.NORTH;
    }

    private static void syncTyping() {
        Minecraft mc = Minecraft.getInstance();
        Projection focused = null;
        for (Projection projection : projections.values()) {
            if (!projection.screen.isTextInputFocused()) {
                continue;
            }
            if (mc.screen != null || focused != null) {
                projection.screen.releaseInputFocus();
                continue;
            }
            focused = projection;
        }
        typingIn = focused;

        boolean now = focused != null;
        if (now == typing) {
            return;
        }
        typing = now;
        if (now || mc.screen != null) {
            KeyMapping.releaseAll();
        } else {
            KeyMapping.setAll();
        }
    }

    public static void afterPick(float partialTick) {
        hovered = null;
        if (projections.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Entity camera = mc.getCameraEntity();
        if (camera == null || mc.level == null) {
            for (Projection projection : projections.values()) {
                projection.clearAim();
            }
            return;
        }

        Vec3 eye = camera.getEyePosition(partialTick);
        Vec3 look = camera.getViewVector(partialTick);
        Projection best = null;
        ProjectionGeometry.Hit bestHit = null;
        for (Projection projection : projections.values()) {
            ProjectionGeometry.Hit hit = projection.selected && mc.level.dimension().equals(projection.dimension)
                ? projection.geometry.intersect(eye, look, REACH, ProjectionCanvas.SIZE)
                : null;
            if (hit == null) {
                projection.clearAim();
                continue;
            }
            projection.canvasX = hit.x();
            projection.canvasY = hit.y();
            projection.hovered = false;
            boolean onPanel = projection.screen.panelBounds().contains(hit.x(), hit.y(), PANEL_MARGIN);
            if (onPanel && (bestHit == null || hit.distance() < bestHit.distance())) {
                best = projection;
                bestHit = hit;
            }
        }
        if (best == null || blockInFront(mc.level, camera, eye, bestHit.point())) {
            return;
        }

        best.hovered = true;
        best.lastPoint = bestHit.point();
        hovered = best;
        if (mc.hitResult instanceof EntityHitResult entity
            && entity.getLocation().distanceToSqr(eye) < bestHit.distance() * bestHit.distance()) {
            return;
        }
        mc.hitResult = BlockHitResult.miss(
            bestHit.point(),
            Direction.getNearest(look.x, look.y, look.z),
            BlockPos.containing(bestHit.point())
        );
        mc.crosshairPickEntity = null;
    }

    private static boolean blockInFront(ClientLevel level, Entity camera, Vec3 eye, Vec3 point) {
        return level.clip(new ClipContext(
            eye, point, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, camera
        )).getType() != HitResult.Type.MISS;
    }

    public static boolean capturesUse() {
        Projection target = hovered;
        return target != null && target.hovered;
    }

    public static void renderFrame(float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || projections.isEmpty()) {
            return;
        }

        Projection held = pressed;
        if (held != null) {
            boolean aimed = !Double.isNaN(held.canvasX);
            if (held.leftDown && aimed && (held.canvasX != held.dragX || held.canvasY != held.dragY)) {
                boolean hadPrevious = !Double.isNaN(held.dragX);
                held.screen.mouseDragged(
                    held.canvasX,
                    held.canvasY,
                    0,
                    hadPrevious ? held.canvasX - held.dragX : 0.0,
                    hadPrevious ? held.canvasY - held.dragY : 0.0
                );
            }
            held.dragX = held.canvasX;
            held.dragY = held.canvasY;
        }

        Entity camera = mc.getCameraEntity();
        Vec3 eye = camera != null ? camera.getEyePosition(partialTick) : mc.gameRenderer.getMainCamera().getPosition();
        List<Projection> nearby = new ArrayList<>();
        for (Projection projection : projections.values()) {
            projection.selected = false;
            if (!mc.level.dimension().equals(projection.dimension)) {
                continue;
            }
            projection.distanceSq = eye.distanceToSqr(projection.geometry.center());
            if (projection.distanceSq <= DRAW_RANGE * DRAW_RANGE) {
                nearby.add(projection);
            }
        }
        nearby.sort(Comparator.comparingDouble(projection -> projection.distanceSq));
        for (int i = 0; i < nearby.size() && i < MAX_DRAWN; i++) {
            nearby.get(i).selected = true;
        }

        for (Projection projection : projections.values()) {
            if (!projection.selected) {
                projection.canvas.close();
                continue;
            }
            if (!projection.visible && projection.canvas.painted()) {
                continue;
            }
            boolean pointing = !Double.isNaN(projection.canvasX) && (projection.hovered || projection.leftDown);
            int mouseX = pointing ? Mth.floor(projection.canvasX) : OFF_CANVAS;
            int mouseY = pointing ? Mth.floor(projection.canvasY) : OFF_CANVAS;
            projection.canvas.paint(projection.screen, mouseX, mouseY, partialTick, projection::paintFooter);
        }
    }

    private static void renderWorld(WorldRenderContext context) {
        renderPanels(context);
        ProjectionSparks.draw(context.matrixStack(), context.camera(), context.tickDelta());
    }

    private static void renderPanels(WorldRenderContext context) {
        ClientLevel level = context.world();
        if (level == null || projections.isEmpty()) {
            return;
        }
        Frustum frustum = context.frustum();
        List<Projection> shown = new ArrayList<>();
        for (Projection projection : projections.values()) {
            if (!projection.selected || !level.dimension().equals(projection.dimension)) {
                continue;
            }
            projection.visible = frustum == null || frustum.isVisible(projection.geometry.bounds());
            if (projection.visible && projection.canvas.painted()) {
                shown.add(projection);
            }
        }
        shown.sort(Comparator.comparingDouble((Projection projection) -> projection.distanceSq).reversed());
        for (Projection projection : shown) {
            projection.canvas.draw(context.matrixStack(), context.camera(), projection.geometry);
        }
    }

    public static boolean onMouseButton(int button, int action, int mods) {
        Minecraft mc = Minecraft.getInstance();
        if (action == GLFW.GLFW_RELEASE) {
            if (!capturedButtons.remove(button)) {
                return false;
            }
            Projection held = pressed;
            if (held != null && mc.options.keyUse.matchesMouse(button)) {
                pressed = null;
                if (held.leftDown) {
                    held.leftDown = false;
                    boolean aimed = !Double.isNaN(held.canvasX);
                    held.screen.mouseReleased(aimed ? held.canvasX : OFF_CANVAS, aimed ? held.canvasY : OFF_CANVAS, 0);
                }
            }
            syncTyping();
            return true;
        }

        if (projections.isEmpty() || action != GLFW.GLFW_PRESS || mc.screen != null
            || mc.getOverlay() != null || !mc.mouseHandler.isMouseGrabbed()) {
            return false;
        }
        boolean attack = mc.options.keyAttack.matchesMouse(button);
        boolean use = mc.options.keyUse.matchesMouse(button);
        if (!attack && !use) {
            return false;
        }

        Projection target = hovered;
        if (!use || target == null || !target.hovered) {
            Projection field = typingIn;
            if (field == null) {
                return false;
            }
            field.screen.releaseInputFocus();
            capturedButtons.add(button);
            syncTyping();
            return true;
        }

        capturedButtons.add(button);
        target.leftDown = true;
        target.dragX = target.canvasX;
        target.dragY = target.canvasY;
        pressed = target;
        target.dispatched = false;
        if (!target.screen.mouseClicked(target.canvasX, target.canvasY, 0)) {
            target.screen.releaseInputFocus();
        } else if (!target.dispatched) {
            ProjectionSparks.touch(target.geometry, target.touchPoint());
        }
        for (Projection other : projections.values()) {
            if (other != target) {
                other.screen.releaseInputFocus();
            }
        }
        syncTyping();
        return true;
    }

    public static boolean onScroll(double amount) {
        Minecraft mc = Minecraft.getInstance();
        Projection target = hovered;
        if (target == null || !target.hovered || mc.screen != null || mc.getOverlay() != null) {
            return false;
        }
        double delta = (mc.options.discreteMouseScroll().get() ? Math.signum(amount) : amount)
            * mc.options.mouseWheelSensitivity().get();
        target.screen.mouseScrolled(target.canvasX, target.canvasY, delta);
        return true;
    }

    public static boolean onKey(int key, int scanCode, int action, int mods) {
        Projection field = typingIn;
        if (field == null || !typing) {
            return false;
        }
        if (key >= GLFW.GLFW_KEY_F1 && key <= GLFW.GLFW_KEY_F25) {
            return false;
        }
        if (action == GLFW.GLFW_RELEASE) {
            field.screen.keyReleased(key, scanCode, mods);
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE || key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            field.screen.releaseInputFocus();
        } else {
            field.screen.keyPressed(key, scanCode, mods);
        }
        syncTyping();
        return true;
    }

    public static boolean onChar(int codePoint, int mods) {
        Projection field = typingIn;
        if (field == null || !typing) {
            return false;
        }
        if (Character.charCount(codePoint) == 1) {
            field.screen.charTyped((char) codePoint, mods);
        } else {
            for (char c : Character.toChars(codePoint)) {
                field.screen.charTyped(c, mods);
            }
        }
        return true;
    }

    private static final class Projection implements MenuScreen.Host {
        final ResourceKey<Level> dimension;
        final ProjectionGeometry geometry;
        final ProjectionCanvas canvas = new ProjectionCanvas();
        MenuScreen screen;

        UUID menuId;
        List<MenuEntry> entries;
        int revision;

        private MenuEntryState[] synced;
        private final Map<Integer, MenuEntryState> held = new HashMap<>();
        private int[] unanswered;

        @Nullable
        Component caption;

        double canvasX = Double.NaN;
        double canvasY = Double.NaN;
        double dragX = Double.NaN;
        double dragY = Double.NaN;
        boolean hovered;
        boolean leftDown;
        boolean dispatched;
        boolean selected;
        boolean visible = true;
        double distanceSq;
        @Nullable
        Vec3 lastPoint;

        Projection(ResourceKey<Level> dimension, ProjectionGeometry geometry) {
            this.dimension = dimension;
            this.geometry = geometry;
        }

        void clearAim() {
            canvasX = Double.NaN;
            canvasY = Double.NaN;
            hovered = false;
        }

        void begin(ProjectedMenu menu) {
            synced = new MenuEntryState[entries.size()];
            unanswered = new int[entries.size()];
            for (int i = 0; i < synced.length; i++) {
                synced[i] = MenuEntryState.initial(entries.get(i));
            }
            held.putAll(screen.inputStates());
            sync(menu);
        }

        void sync(ProjectedMenu menu) {
            sendEdits();
            Map<Integer, MenuEntryState> changed = new LinkedHashMap<>();
            for (int i = 0; i < synced.length && i < menu.size(); i++) {
                MenuEntryState now = menu.state(i);
                if (unanswered[i] == 0 && !ProjectedMenu.sameState(synced[i], now)) {
                    synced[i] = now;
                    changed.put(i, now);
                }
            }
            if (changed.isEmpty()) {
                return;
            }
            screen.applyStateUpdates(changed);
            Map<Integer, MenuEntryState> inputs = screen.inputStates();
            for (int index : changed.keySet()) {
                MenuEntryState input = inputs.get(index);
                if (input != null) {
                    held.put(index, input);
                }
            }
        }

        void sendEdits() {
            Map<Integer, MenuEntryState> edits = new LinkedHashMap<>();
            for (Map.Entry<Integer, MenuEntryState> input : screen.inputStates().entrySet()) {
                if (!sameInput(held.get(input.getKey()), input.getValue())) {
                    edits.put(input.getKey(), input.getValue());
                }
            }
            if (edits.isEmpty()) {
                return;
            }
            FriendlyByteBuf buf = PacketByteBufs.create();
            buf.writeBlockPos(geometry.pos());
            buf.writeUUID(menuId);
            buf.writeVarInt(edits.size());
            edits.forEach((index, state) -> {
                held.put(index, state);
                synced[index] = state.sanitizedFor(entries.get(index));
                unanswered[index]++;
                buf.writeVarInt(index);
                state.write(buf);
            });
            ClientPlayNetworking.send(ManifestationNetworking.PROJECTOR_EDIT_C2S, buf);
        }

        void answered(Set<Integer> indices) {
            for (int index : indices) {
                if (index >= 0 && index < unanswered.length && unanswered[index] > 0) {
                    unanswered[index]--;
                }
            }
        }

        private static boolean sameInput(@Nullable MenuEntryState a, MenuEntryState b) {
            if (a == null) {
                return false;
            }
            if (a.kind() == MenuEntry.Kind.SLIDER && b.kind() == MenuEntry.Kind.SLIDER) {
                double scale = Math.max(1.0, Math.max(Math.abs(a.number()), Math.abs(b.number())));
                return Math.abs(a.number() - b.number()) <= scale * 1.0e-9;
            }
            return ProjectedMenu.sameState(a, b);
        }

        void paintFooter(GuiGraphics graphics) {
            Component text = caption;
            if (text == null) {
                return;
            }
            Font font = Minecraft.getInstance().font;
            MenuScreen.PanelBounds panel = screen.panelBounds();
            int width = font.width(text);
            int y = panel.y() + panel.h() + 4;
            if (y + font.lineHeight > ProjectionCanvas.SIZE) {
                y = Math.max(0, panel.y() - font.lineHeight - 3);
            }
            int x = panel.x() + (panel.w() - width) / 2;
            graphics.fill(x - 4, y - 2, x + width + 4, y + font.lineHeight + 1, FOOTER_BACKING);
            graphics.drawString(font, text, x, y, FOOTER_COLOR, false);
        }

        Vec3 touchPoint() {
            Vec3 point = lastPoint;
            return point != null ? point : geometry.center();
        }

        @Override
        public void dispatch(MenuScreen menu, int entryIndex, List<Integer> inputOrder) {
            dispatched = true;
            ProjectionSparks.cast(geometry, touchPoint());
            sendEdits();
            FriendlyByteBuf buf = PacketByteBufs.create();
            buf.writeBlockPos(geometry.pos());
            buf.writeUUID(menuId);
            buf.writeVarInt(entryIndex);
            buf.writeVarInt(inputOrder.size());
            for (int index : inputOrder) {
                buf.writeVarInt(index);
            }
            ClientPlayNetworking.send(ManifestationNetworking.PROJECTOR_ACTION_C2S, buf);
        }
    }
}
