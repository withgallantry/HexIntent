package com.bluup.manifestation.mixin;

import com.bluup.manifestation.client.menu.projection.MenuProjector;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class GameRendererProjectionMixin {

    @Inject(
        method = "render(FJZ)V",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GameRenderer;renderLevel(FJLcom/mojang/blaze3d/vertex/PoseStack;)V"
        )
    )
    private void manifestation$paintProjectedMenu(float partialTick, long nanoTime, boolean renderLevel, CallbackInfo ci) {
        MenuProjector.renderFrame(partialTick);
    }

    @Inject(method = "pick(F)V", at = @At("TAIL"))
    private void manifestation$aimProjectedMenu(float partialTick, CallbackInfo ci) {
        MenuProjector.afterPick(partialTick);
    }
}
