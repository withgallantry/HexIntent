package com.bluup.manifestation.mixin;

import at.petrak.hexcasting.api.casting.castables.SpellAction;
import at.petrak.hexcasting.api.casting.eval.CastingEnvironment;
import at.petrak.hexcasting.api.casting.iota.Iota;
import at.petrak.hexcasting.api.casting.iota.ListIota;
import at.petrak.hexcasting.common.casting.actions.rw.OpWrite;
import com.bluup.manifestation.server.MenuHexReader;
import com.bluup.manifestation.server.block.IntentProjectorItem;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(OpWrite.class)
public abstract class OpWriteProjectorMixin {

    @Inject(
        method = "execute",
        at = @At(value = "CONSTANT", args = "stringValue=iota.readonly"),
        remap = false,
        require = 0
    )
    private void manifestation$explainRefusedMenu(
        List<? extends Iota> args,
        CastingEnvironment env,
        CallbackInfoReturnable<SpellAction.Result> cir,
        @Local ItemStack stack
    ) {
        if (stack.getItem() instanceof IntentProjectorItem && !(args.get(0) instanceof ListIota)) {
            throw MenuHexReader.INSTANCE.notAMenu(args.get(0));
        }
    }
}
