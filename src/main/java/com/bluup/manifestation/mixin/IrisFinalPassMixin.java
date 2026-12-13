package com.bluup.manifestation.mixin;

import com.bluup.manifestation.client.render.IrisCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "net.irisshaders.iris.pipeline.FinalPassRenderer", remap = false)
public class IrisFinalPassMixin {
    @Inject(method = "renderFinalPass", at = @At("TAIL"), remap = false, require = 0)
    private void manifestation$finalPassComplete(CallbackInfo ci) {
        IrisCompat.onFinalPassComplete();
    }
}
