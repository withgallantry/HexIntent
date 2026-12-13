package com.bluup.manifestation.server.block

import at.petrak.hexcasting.api.addldata.ADIotaHolder
import at.petrak.hexcasting.api.casting.iota.Iota
import at.petrak.hexcasting.api.utils.extractMedia
import at.petrak.hexcasting.common.lib.HexItems
import com.bluup.manifestation.common.menu.ProjectedMenu
import com.bluup.manifestation.common.menu.ProjectionHost
import com.bluup.manifestation.server.KotlinNbtCompat
import com.bluup.manifestation.server.MenuHexReader
import net.minecraft.core.BlockPos
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.Packet
import net.minecraft.network.protocol.game.ClientGamePacketListener
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.state.BlockState

class IntentProjectorBlockEntity(
    pos: BlockPos,
    state: BlockState
) : BlockEntity(ManifestationBlocks.INTENT_PROJECTOR_BLOCK_ENTITY, pos, state), ProjectionHost, ADIotaHolder {

    private var projection: ProjectedMenu? = null

    private var media: Long = 0L

    private var revision: Int = 0

    override fun projection(): ProjectedMenu? = projection

    override fun revision(): Int = revision

    override fun projectionCaption(gameTime: Long): Component? = null

    fun media(): Long = media

    fun hasInfiniteMedia(): Boolean = media < 0

    fun insertMedia(stack: ItemStack): Long {
        if (media < 0 || stack.isEmpty) {
            return 0L
        }
        if (stack.item == HexItems.CREATIVE_UNLOCKER) {
            media = -1L
            stack.shrink(1)
            markUpdated()
            return 1L
        }
        val taken = extractMedia(stack, MAX_MEDIA - media, true, false)
        if (taken > 0L) {
            media = (media + taken).coerceAtMost(MAX_MEDIA)
            markUpdated()
        }
        return taken
    }

    fun acceptsMedia(stack: ItemStack): Boolean {
        if (media < 0 || stack.isEmpty) {
            return false
        }
        return stack.item == HexItems.CREATIVE_UNLOCKER || extractMedia(stack, MAX_MEDIA - media, true, true) > 0L
    }

    fun payMedia(cost: Long, simulate: Boolean): Long {
        if (media < 0) {
            return 0L
        }
        val taken = minOf(cost, media)
        if (!simulate && taken > 0L) {
            media -= taken
            markUpdated()
        }
        return cost - taken
    }

    fun install(menu: MenuHexReader.Menu) {
        projection = ProjectedMenu.create(menu.payload, menu.image)
        updateLit()
        markUpdated()
    }

    override fun writeable(): Boolean = true

    override fun readIotaTag(): CompoundTag? = null

    override fun writeIota(iota: Iota?, simulate: Boolean): Boolean {
        if (iota == null) {
            if (!simulate) {
                clearProjection()
            }
            return true
        }
        when (val reading = MenuHexReader.read(iota)) {
            is MenuHexReader.NoMenu -> {
                if (simulate) {
                    throw reading.mishap
                }
                return false
            }
            is MenuHexReader.Menu -> if (!simulate) {
                install(reading)
                level?.playSound(
                    null, worldPosition, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 1.0f, 1.5f
                )
            }
        }
        return true
    }

    private fun clearProjection() {
        if (projection != null) {
            projection = null
            updateLit()
            markUpdated()
        }
    }

    private fun updateLit() {
        val level = level ?: return
        val lit = projection != null
        if (blockState.hasProperty(IntentProjectorBlock.LIT) && blockState.getValue(IntentProjectorBlock.LIT) != lit) {
            level.setBlock(worldPosition, blockState.setValue(IntentProjectorBlock.LIT, lit), Block.UPDATE_CLIENTS)
        }
    }

    override fun load(tag: CompoundTag) {
        super.load(tag)
        projection = ProjectedMenu.load(tag)
        media = KotlinNbtCompat.getLong(tag, TAG_MEDIA)
        revision++
    }

    override fun saveAdditional(tag: CompoundTag) {
        super.saveAdditional(tag)
        projection?.save(tag)
        KotlinNbtCompat.putLong(tag, TAG_MEDIA, media)
    }

    override fun getUpdateTag(): CompoundTag {
        val tag = CompoundTag()
        KotlinNbtCompat.putBoolean(tag, TAG_SYNC, true)
        projection?.saveView(tag)
        KotlinNbtCompat.putLong(tag, TAG_MEDIA, media)
        return tag
    }

    override fun getUpdatePacket(): Packet<ClientGamePacketListener> {
        return ClientboundBlockEntityDataPacket.create(this)
    }

    private fun markUpdated() {
        setChanged()
        level?.sendBlockUpdated(worldPosition, blockState, blockState, 3)
    }

    companion object {
        private const val TAG_SYNC = "synced"
        private const val TAG_MEDIA = "media"

        const val MAX_MEDIA: Long = 9_000_000_000_000_000_000L
    }
}
