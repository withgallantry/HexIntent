package com.bluup.manifestation.mixin;

import com.bluup.manifestation.client.menu.projection.MenuProjector;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class MinecraftProjectionMixin {

    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void manifestation$projectedMenuUse(CallbackInfo ci) {
        if (MenuProjector.capturesUse()) {
            ci.cancel();
        }
    }
}
