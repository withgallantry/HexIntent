package com.bluup.manifestation.mixin;

import at.petrak.hexcasting.api.casting.circles.BlockEntityAbstractImpetus;
import at.petrak.hexcasting.api.casting.circles.CircleExecutionState;
import com.bluup.manifestation.server.block.CircleProjectorBlockEntity;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BlockEntityAbstractImpetus.class)
public abstract class ImpetusCircleProjectorHoldMixin {

    @Unique
    private static final int MANIFESTATION$HOLD_RECHECK_TICKS = 4;

    @Inject(method = "tickExecution", at = @At("HEAD"), cancellable = true, remap = false)
    private void manifestation$holdForCircleProjector(CallbackInfo ci) {
        BlockEntityAbstractImpetus self = (BlockEntityAbstractImpetus) (Object) this;
        if (!(self.getLevel() instanceof ServerLevel level)) {
            return;
        }
        CircleExecutionState state = self.getExecutionState();
        if (state == null || state.currentPos == null) {
            return;
        }
        if (!CircleProjectorBlockEntity.holdsWave(level, state.currentPos, self.getBlockPos())) {
            return;
        }
        level.scheduleTick(self.getBlockPos(), self.getBlockState().getBlock(), MANIFESTATION$HOLD_RECHECK_TICKS);
        ci.cancel();
    }
}
