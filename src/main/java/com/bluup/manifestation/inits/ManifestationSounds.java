package com.bluup.manifestation.server.sound;

import com.bluup.manifestation.Manifestation;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvent;

public final class ManifestationSounds {
    public static final SoundEvent PORTAL_OPEN = event("portal.open");
    public static final SoundEvent PORTAL_AMBIENT = event("portal.ambient");
    public static final SoundEvent PORTAL_TELEPORT = event("portal.teleport");
    public static final SoundEvent PORTAL_COLLAPSE = event("portal.collapse");

    private ManifestationSounds() {
    }

    public static void register() {
        for (SoundEvent sound : new SoundEvent[] {PORTAL_OPEN, PORTAL_AMBIENT, PORTAL_TELEPORT, PORTAL_COLLAPSE}) {
            Registry.register(BuiltInRegistries.SOUND_EVENT, sound.getLocation(), sound);
        }
    }

    private static SoundEvent event(String name) {
        return SoundEvent.createVariableRangeEvent(Manifestation.id(name));
    }
}
