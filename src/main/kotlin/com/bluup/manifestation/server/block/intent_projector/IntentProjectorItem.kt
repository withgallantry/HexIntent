package com.bluup.manifestation.server.block

import at.petrak.hexcasting.api.casting.iota.Iota
import at.petrak.hexcasting.api.casting.iota.IotaType
import at.petrak.hexcasting.api.casting.iota.ListIota
import at.petrak.hexcasting.api.item.IotaHolderItem
import com.bluup.manifestation.server.KotlinNbtCompat
import net.minecraft.core.BlockPos
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.BlockItem
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.state.BlockState

class IntentProjectorItem(block: Block, properties: Properties) : BlockItem(block, properties), IotaHolderItem {

    override fun readIotaTag(stack: ItemStack): CompoundTag? {
        val tag = stack.tag ?: return null
        return if (KotlinNbtCompat.contains(tag, TAG_HEX)) KotlinNbtCompat.getCompound(tag, TAG_HEX) else null
    }

    override fun writeable(stack: ItemStack): Boolean = true

    override fun canWrite(stack: ItemStack, iota: Iota?): Boolean = iota == null || iota is ListIota

    override fun writeDatum(stack: ItemStack, iota: Iota?) {
        if (iota == null) {
            stack.removeTagKey(TAG_HEX)
        } else {
            KotlinNbtCompat.put(stack.orCreateTag, TAG_HEX, IotaType.serialize(iota))
        }
    }

    override fun appendHoverText(stack: ItemStack, level: Level?, lines: MutableList<Component>, flag: TooltipFlag) {
        super.appendHoverText(stack, level, lines, flag)
        IotaHolderItem.appendHoverText(this, stack, lines, flag)
    }

    override fun updateCustomBlockEntityTag(
        pos: BlockPos,
        level: Level,
        player: Player?,
        stack: ItemStack,
        state: BlockState
    ): Boolean {
        val updated = super.updateCustomBlockEntityTag(pos, level, player, stack, state)
        val serverLevel = level as? ServerLevel ?: return updated
        val hex = readIota(stack, serverLevel) ?: return updated
        val projector = level.getBlockEntity(pos) as? IntentProjectorBlockEntity ?: return updated
        projector.project(hex)
        return true
    }

    companion object {
        private const val TAG_HEX = "menu_hex"
    }
}
