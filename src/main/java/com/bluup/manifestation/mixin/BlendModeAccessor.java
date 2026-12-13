package com.bluup.manifestation.mixin;

import com.mojang.blaze3d.shaders.BlendMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(BlendMode.class)
public interface BlendModeAccessor {
    @Accessor("lastApplied")
    static BlendMode manifestation$getLastApplied() {
        throw new AssertionError("mixin accessor not applied");
    }

    @Accessor("lastApplied")
    static void manifestation$setLastApplied(BlendMode mode) {
        throw new AssertionError("mixin accessor not applied");
    }
}
