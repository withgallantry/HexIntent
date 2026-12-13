package com.bluup.manifestation.server.block

import at.petrak.hexcasting.api.casting.circles.BlockEntityAbstractImpetus
import com.bluup.manifestation.common.menu.ProjectedMenu
import com.bluup.manifestation.common.menu.ProjectionHost
import com.bluup.manifestation.server.KotlinNbtCompat
import com.bluup.manifestation.server.projector.CircleChoice
import net.minecraft.core.BlockPos
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.NbtUtils
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.Packet
import net.minecraft.network.protocol.game.ClientGamePacketListener
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.state.BlockState

class CircleProjectorBlockEntity(
    pos: BlockPos,
    state: BlockState
) : BlockEntity(ManifestationBlocks.CIRCLE_PROJECTOR_BLOCK_ENTITY, pos, state), ProjectionHost {

    private var projection: ProjectedMenu? = null
    private var waitingImpetus: BlockPos? = null
    private var deadline: Long = 0L
    private var choice: CircleChoice? = null

    private var revision: Int = 0

    override fun projection(): ProjectedMenu? = projection

    override fun revision(): Int = revision

    override fun projectionCaption(gameTime: Long): Component {
        val seconds = ((deadline - gameTime).coerceAtLeast(0L) + 19L) / 20L
        val time = String.format("%d:%02d", seconds / 60L, seconds % 60L)
        return Component.translatable("gui.manifestation.circle_projector.awaiting", time)
    }

    fun isWaiting(): Boolean = waitingImpetus != null

    fun isWaitingFor(impetusPos: BlockPos): Boolean = waitingImpetus == impetusPos

    fun hasChoice(): Boolean = choice != null

    fun deadline(): Long = deadline

    fun secondsLeft(gameTime: Long): Long = ((deadline - gameTime).coerceAtLeast(0L) + 19L) / 20L

    fun beginWait(menu: ProjectedMenu, impetusPos: BlockPos, deadline: Long) {
        projection = menu
        waitingImpetus = impetusPos.immutable()
        this.deadline = deadline
        choice = null
        markUpdated()
    }

    fun choose(chosen: CircleChoice): Boolean {
        if (projection !== chosen.menu() || waitingImpetus == null || choice != null) {
            return false
        }
        choice = chosen
        projection = null
        markUpdated()
        return true
    }

    fun finishWait(): CircleChoice? {
        val out = choice
        projection = null
        waitingImpetus = null
        deadline = 0L
        choice = null
        markUpdated()
        return out
    }

    fun tickServer(level: ServerLevel) {
        val impetusPos = waitingImpetus ?: return
        if (level.gameTime % CHECK_INTERVAL != 0L) {
            return
        }
        if (projection != null && level.gameTime >= deadline) {
            projection = null
            markUpdated()
        }
        if (!level.isLoaded(impetusPos)) {
            return
        }
        val execution = (level.getBlockEntity(impetusPos) as? BlockEntityAbstractImpetus)?.executionState
        if (execution == null || execution.currentPos != worldPosition) {
            finishWait()
        }
    }

    override fun load(tag: CompoundTag) {
        super.load(tag)
        projection = ProjectedMenu.load(tag)
        waitingImpetus = if (KotlinNbtCompat.contains(tag, TAG_IMPETUS)) {
            NbtUtils.readBlockPos(KotlinNbtCompat.getCompound(tag, TAG_IMPETUS))
        } else {
            null
        }
        deadline = KotlinNbtCompat.getLong(tag, TAG_DEADLINE)
        choice = if (KotlinNbtCompat.contains(tag, TAG_CHOICE)) {
            CircleChoice.load(KotlinNbtCompat.getCompound(tag, TAG_CHOICE))
        } else {
            null
        }
        revision++
    }

    override fun saveAdditional(tag: CompoundTag) {
        super.saveAdditional(tag)
        projection?.save(tag)
        writeWait(tag)
        choice?.let { KotlinNbtCompat.put(tag, TAG_CHOICE, it.save()) }
    }

    override fun getUpdateTag(): CompoundTag {
        val tag = CompoundTag()
        KotlinNbtCompat.putBoolean(tag, TAG_SYNC, true)
        projection?.saveView(tag)
        writeWait(tag)
        return tag
    }

    override fun getUpdatePacket(): Packet<ClientGamePacketListener> {
        return ClientboundBlockEntityDataPacket.create(this)
    }

    private fun writeWait(tag: CompoundTag) {
        val impetusPos = waitingImpetus ?: return
        KotlinNbtCompat.put(tag, TAG_IMPETUS, NbtUtils.writeBlockPos(impetusPos))
        KotlinNbtCompat.putLong(tag, TAG_DEADLINE, deadline)
    }

    private fun markUpdated() {
        setChanged()
        level?.sendBlockUpdated(worldPosition, blockState, blockState, 3)
    }

    companion object {
        private const val TAG_IMPETUS = "waiting_impetus"
        private const val TAG_DEADLINE = "deadline"
        private const val TAG_CHOICE = "choice"
        private const val TAG_SYNC = "synced"
        private const val CHECK_INTERVAL = 20L

        @JvmStatic
        fun holdsWave(level: Level, pos: BlockPos, impetusPos: BlockPos): Boolean {
            val projector = level.getBlockEntity(pos) as? CircleProjectorBlockEntity ?: return false
            return projector.isWaitingFor(impetusPos)
                && !projector.hasChoice()
                && level.gameTime < projector.deadline
        }
    }
}
