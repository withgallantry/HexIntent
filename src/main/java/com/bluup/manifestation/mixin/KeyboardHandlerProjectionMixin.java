package com.bluup.manifestation.mixin;

import com.bluup.manifestation.client.menu.projection.MenuProjector;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
public abstract class KeyboardHandlerProjectionMixin {

    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void manifestation$projectedMenuKey(long window, int key, int scanCode, int action, int mods, CallbackInfo ci) {
        if (window == Minecraft.getInstance().getWindow().getWindow()
            && MenuProjector.onKey(key, scanCode, action, mods)) {
            ci.cancel();
        }
    }

    @Inject(method = "charTyped", at = @At("HEAD"), cancellable = true)
    private void manifestation$projectedMenuChar(long window, int codePoint, int mods, CallbackInfo ci) {
        if (window == Minecraft.getInstance().getWindow().getWindow() && MenuProjector.onChar(codePoint, mods)) {
            ci.cancel();
        }
    }
}
