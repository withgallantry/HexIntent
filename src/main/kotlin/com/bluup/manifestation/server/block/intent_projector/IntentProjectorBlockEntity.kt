package com.bluup.manifestation.server.block

import at.petrak.hexcasting.api.addldata.ADIotaHolder
import at.petrak.hexcasting.api.casting.iota.Iota
import at.petrak.hexcasting.api.casting.iota.ListIota
import at.petrak.hexcasting.api.utils.extractMedia
import at.petrak.hexcasting.common.lib.HexItems
import at.petrak.hexcasting.common.lib.HexSounds
import com.bluup.manifestation.common.menu.ProjectedMenu
import com.bluup.manifestation.common.menu.ProjectionHost
import com.bluup.manifestation.server.KotlinNbtCompat
import com.bluup.manifestation.server.MenuHexReader
import com.bluup.manifestation.server.ProjectedMenuCastEnv
import net.minecraft.core.BlockPos
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.Packet
import net.minecraft.network.protocol.game.ClientGamePacketListener
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket
import net.minecraft.server.level.ServerLevel
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.Vec3

class IntentProjectorBlockEntity(
    pos: BlockPos,
    state: BlockState
) : BlockEntity(ManifestationBlocks.INTENT_PROJECTOR_BLOCK_ENTITY, pos, state), ProjectionHost, ADIotaHolder {

    private var projection: ProjectedMenu? = null

    private var media: Long = 0L

    private var revision: Int = 0

    private var mishap: Component? = null

    override fun projection(): ProjectedMenu? = projection

    override fun revision(): Int = revision

    override fun projectionCaption(gameTime: Long): Component? = null

    fun media(): Long = media

    fun mishap(): Component? = mishap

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

    fun project(hex: Iota) {
        val level = level as? ServerLevel ?: return
        when (val reading = MenuHexReader.read(hex, level, ::inAmbit, ::payMedia)) {
            is MenuHexReader.Menu -> {
                mishap = null
                projection = ProjectedMenu.create(reading.payload, reading.image)
                level.playSound(null, worldPosition, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 1.0f, 1.5f)
            }
            is MenuHexReader.NoMenu -> {
                mishap = reading.message
                projection = null
                level.playSound(null, worldPosition, HexSounds.SPELL_CIRCLE_FAIL, SoundSource.BLOCKS, 1.0f, 1.0f)
            }
        }
        updateLit()
        markUpdated()
    }

    private fun inAmbit(vec: Vec3): Boolean =
        vec.distanceToSqr(Vec3.atCenterOf(worldPosition)) <= ProjectedMenuCastEnv.AMBIT_SQ

    override fun writeable(): Boolean = true

    override fun readIotaTag(): CompoundTag? = null

    override fun writeIota(iota: Iota?, simulate: Boolean): Boolean {
        if (iota != null && iota !is ListIota) {
            if (simulate) {
                throw MenuHexReader.notAMenu(iota)
            }
            return false
        }
        if (!simulate) {
            if (iota == null) clearProjection() else project(iota)
        }
        return true
    }

    private fun clearProjection() {
        if (projection != null || mishap != null) {
            projection = null
            mishap = null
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
        mishap = if (KotlinNbtCompat.contains(tag, TAG_MISHAP)) {
            Component.Serializer.fromJson(KotlinNbtCompat.getString(tag, TAG_MISHAP))
        } else {
            null
        }
        revision++
    }

    override fun saveAdditional(tag: CompoundTag) {
        super.saveAdditional(tag)
        projection?.save(tag)
        KotlinNbtCompat.putLong(tag, TAG_MEDIA, media)
        saveMishap(tag)
    }

    override fun getUpdateTag(): CompoundTag {
        val tag = CompoundTag()
        KotlinNbtCompat.putBoolean(tag, TAG_SYNC, true)
        projection?.saveView(tag)
        KotlinNbtCompat.putLong(tag, TAG_MEDIA, media)
        saveMishap(tag)
        return tag
    }

    private fun saveMishap(tag: CompoundTag) {
        mishap?.let { KotlinNbtCompat.putString(tag, TAG_MISHAP, Component.Serializer.toJson(it)) }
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
        private const val TAG_MISHAP = "mishap"

        const val MAX_MEDIA: Long = 9_000_000_000_000_000_000L
    }
}
