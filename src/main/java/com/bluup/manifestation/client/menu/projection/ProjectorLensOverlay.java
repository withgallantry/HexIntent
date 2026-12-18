package com.bluup.manifestation.client.menu.projection;

import at.petrak.hexcasting.api.client.ScryingLensOverlayRegistry;
import at.petrak.hexcasting.api.misc.MediaConstants;
import at.petrak.hexcasting.common.items.magic.ItemCreativeUnlocker;
import at.petrak.hexcasting.common.lib.HexItems;
import com.bluup.manifestation.server.block.CircleProjectorBlockEntity;
import com.bluup.manifestation.server.block.IntentProjectorBlockEntity;
import com.bluup.manifestation.server.block.ManifestationBlocks;
import com.mojang.datafixers.util.Pair;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.text.DecimalFormat;

public final class ProjectorLensOverlay {

    private static final DecimalFormat DUST_AMOUNT = new DecimalFormat("###,###.##");

    public static void register() {
        ScryingLensOverlayRegistry.addDisplayer(
            ManifestationBlocks.INTENT_PROJECTOR_BLOCK,
            (lines, state, pos, observer, world, hitFace) -> {
                if (!(world.getBlockEntity(pos) instanceof IntentProjectorBlockEntity projector)) {
                    return;
                }
                Component media = projector.hasInfiniteMedia()
                    ? ItemCreativeUnlocker.infiniteMedia(world)
                    : Component.translatable(
                        "hexcasting.tooltip.media",
                        DUST_AMOUNT.format(projector.media() / (double) MediaConstants.DUST_UNIT)
                    );
                lines.add(new Pair<>(new ItemStack(HexItems.AMETHYST_DUST), media));
                Component mishap = projector.mishap();
                if (mishap != null) {
                    lines.add(new Pair<>(new ItemStack(Items.BARRIER), mishap.copy().withStyle(ChatFormatting.RED)));
                }
            }
        );

        ScryingLensOverlayRegistry.addDisplayer(
            ManifestationBlocks.CIRCLE_PROJECTOR_BLOCK,
            (lines, state, pos, observer, world, hitFace) -> {
                if (!(world.getBlockEntity(pos) instanceof CircleProjectorBlockEntity projector)) {
                    return;
                }
        
           
                lines.add(new Pair<>(
                    ItemStack.EMPTY,
                    projector.projectionCaption(world.getGameTime()).copy().withStyle(ChatFormatting.GOLD)
                ));
            }
        );
    }

    private ProjectorLensOverlay() {
    }
}
