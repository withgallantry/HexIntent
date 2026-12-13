package com.bluup.manifestation.server

import at.petrak.hexcasting.api.HexAPI
import at.petrak.hexcasting.api.casting.PatternShapeMatch
import at.petrak.hexcasting.api.casting.mishaps.MishapDisallowedSpell
import at.petrak.hexcasting.api.mod.HexConfig
import com.bluup.manifestation.server.block.IntentProjectorBlockEntity
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.phys.Vec3

class ProjectedMenuCastEnv(
    caster: ServerPlayer,
    private val projectorPos: BlockPos
) : MenuCastEnv(caster, InteractionHand.MAIN_HAND) {

    private val projectorCenter: Vec3 = Vec3.atCenterOf(projectorPos)

    private fun projector(): IntentProjectorBlockEntity? =
        world.getBlockEntity(projectorPos) as? IntentProjectorBlockEntity

    override fun extractMediaEnvironment(cost: Long, simulate: Boolean): Long {
        val projector = projector() ?: return cost
        return projector.payMedia(cost, simulate)
    }

    override fun canOvercast(): Boolean = false

    override fun isVecInRangeEnvironment(vec: Vec3): Boolean {
        val height = caster.bbHeight.toDouble()
        if (vec.distanceToSqr(caster.position()) <= height * height) {
            return true
        }
        val sentinel = HexAPI.instance().getSentinel(caster)
        if (sentinel != null
            && sentinel.extendsRange()
            && caster.level().dimension() == sentinel.dimension()
            && vec.distanceToSqr(sentinel.position()) <= GREAT_SENTINEL_RANGE_SQ
        ) {
            return true
        }
        return vec.distanceToSqr(projectorCenter) <= AMBIT_SQ
    }

    override fun precheckAction(match: PatternShapeMatch) {
        super.precheckAction(match)
        val key = actionKey(match)
        if (key != null && !HexConfig.server().isActionAllowedInCircles(key)) {
            throw MishapDisallowedSpell("disallowed_circle", key)
        }
    }

    override fun mishapSprayPos(): Vec3 = projectorCenter

    companion object {
        const val AMBIT = 16.0
        private const val RANGE_EPSILON = 1.0e-11
        private const val AMBIT_SQ = AMBIT * AMBIT + RANGE_EPSILON
        private const val GREAT_SENTINEL_RANGE_SQ = 16.0 * 16.0 + RANGE_EPSILON
    }
}
