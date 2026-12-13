package com.bluup.manifestation.client.render;

import com.bluup.manifestation.server.block.CorridorPortalBlockEntity;
import com.bluup.manifestation.server.sound.ManifestationSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;

import java.util.HashMap;
import java.util.Map;

public final class CorridorPortalHum extends AbstractTickableSoundInstance {
    private static final double START_DISTANCE_SQ = 24.0 * 24.0;
    private static final double KEEP_DISTANCE_SQ = 32.0 * 32.0;
    private static final long RETRY_TICKS = 40L;
    private static final float FADE_IN_PER_TICK = 0.04f;
    private static final float FADE_OUT_PER_TICK = 0.1f;
    private static final Map<BlockPos, CorridorPortalHum> ACTIVE = new HashMap<>();

    private final CorridorPortalBlockEntity portal;
    private final Level level;
    private final BlockPos key;
    private final long startedAt;
    private float fade;

    private CorridorPortalHum(CorridorPortalBlockEntity portal, Level level, double x, double y, double z) {
        super(ManifestationSounds.PORTAL_AMBIENT, SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
        this.portal = portal;
        this.level = level;
        this.key = portal.getBlockPos().immutable();
        this.startedAt = level.getGameTime();
        this.looping = true;
        this.delay = 0;
        this.volume = 0.0f;
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public static void ensure(CorridorPortalBlockEntity portal, double x, double y, double z) {
        Level level = portal.getLevel();
        Minecraft mc = Minecraft.getInstance();
        if (level == null || mc.player == null) {
            return;
        }

        CorridorPortalHum hum = ACTIVE.get(portal.getBlockPos());
        if (hum != null) {
            if (hum.portal == portal && !hum.isStopped() && mc.getSoundManager().isActive(hum)) {
                hum.x = x;
                hum.y = y;
                hum.z = z;
                return;
            }
            if (hum.portal == portal && level.getGameTime() - hum.startedAt < RETRY_TICKS) {
                return;
            }
            hum.stop();
            ACTIVE.remove(hum.key);
        }

        if (mc.player.distanceToSqr(x, y, z) > START_DISTANCE_SQ) {
            return;
        }
        hum = new CorridorPortalHum(portal, level, x, y, z);
        ACTIVE.put(hum.key, hum);
        mc.getSoundManager().play(hum);
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }

    @Override
    public void tick() {
        Minecraft mc = Minecraft.getInstance();
        boolean gone = portal.isRemoved()
            || mc.level != level
            || mc.player == null
            || mc.player.distanceToSqr(x, y, z) > KEEP_DISTANCE_SQ;
        float target = gone ? 0.0f : portal.renderEnvelope(0.0f);
        fade += Mth.clamp(target - fade, -FADE_OUT_PER_TICK, FADE_IN_PER_TICK);
        volume = Math.max(fade, 0.0f);

        if (gone && fade <= 0.0f) {
            ACTIVE.remove(key, this);
            stop();
        }
    }
}
