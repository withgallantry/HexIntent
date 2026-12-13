package com.bluup.manifestation.mixin;

import com.bluup.manifestation.client.menu.projection.ProjectionCanvas;
import com.mojang.blaze3d.platform.GlStateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GlStateManager.class)
public abstract class GlStateManagerProjectionMixin {

    @Inject(method = "_blendFunc", at = @At("HEAD"), cancellable = true, remap = false)
    private static void manifestation$canvasBlend(int srcRgb, int dstRgb, CallbackInfo ci) {
        if (!ProjectionCanvas.capturing()) {
            return;
        }
        ci.cancel();
        GlStateManager._blendFuncSeparate(srcRgb, dstRgb, ProjectionCanvas.alphaSrc(dstRgb), ProjectionCanvas.alphaDst(dstRgb));
    }

    @Inject(method = "_blendFuncSeparate", at = @At("HEAD"), cancellable = true, remap = false)
    private static void manifestation$canvasBlendSeparate(int srcRgb, int dstRgb, int srcAlpha, int dstAlpha, CallbackInfo ci) {
        if (!ProjectionCanvas.capturing()) {
            return;
        }
        int wantSrc = ProjectionCanvas.alphaSrc(dstRgb);
        int wantDst = ProjectionCanvas.alphaDst(dstRgb);
        if (srcAlpha == wantSrc && dstAlpha == wantDst) {
            return;
        }
        ci.cancel();
        GlStateManager._blendFuncSeparate(srcRgb, dstRgb, wantSrc, wantDst);
    }
}
