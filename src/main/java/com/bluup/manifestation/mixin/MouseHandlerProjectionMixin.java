package com.bluup.manifestation.mixin;

import com.bluup.manifestation.client.menu.projection.MenuProjector;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public abstract class MouseHandlerProjectionMixin {

    @Inject(method = "onPress", at = @At("HEAD"), cancellable = true)
    private void manifestation$projectedMenuPress(long window, int button, int action, int mods, CallbackInfo ci) {
        if (window == Minecraft.getInstance().getWindow().getWindow()
            && MenuProjector.onMouseButton(button, action, mods)) {
            ci.cancel();
        }
    }

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void manifestation$projectedMenuScroll(long window, double xOffset, double yOffset, CallbackInfo ci) {
        if (window == Minecraft.getInstance().getWindow().getWindow() && MenuProjector.onScroll(yOffset)) {
            ci.cancel();
        }
    }
}
