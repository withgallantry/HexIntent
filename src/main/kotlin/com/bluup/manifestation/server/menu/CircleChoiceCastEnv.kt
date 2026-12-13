package com.bluup.manifestation.server

import at.petrak.hexcasting.api.HexAPI
import at.petrak.hexcasting.api.casting.circles.CircleExecutionState
import at.petrak.hexcasting.api.casting.eval.env.CircleCastEnv
import at.petrak.hexcasting.common.lib.HexAttributes
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.phys.Vec3

class CircleChoiceCastEnv(
    world: ServerLevel,
    state: CircleExecutionState,
    private val chooser: ServerPlayer?
) : CircleCastEnv(world, state) {

    override fun getCastingEntity(): LivingEntity? = chooser

    @Deprecated("Deprecated in Java")
    override fun getCaster(): ServerPlayer? = chooser

    override fun isEnlightened(): Boolean = CircleCastEnv(world, execState).isEnlightened

    override fun isVecInRangeEnvironment(vec: Vec3): Boolean {
        if (chooser != null) {
            val height = chooser.bbHeight.toDouble()
            if (vec.distanceToSqr(chooser.position()) <= height * height) {
                return true
            }
            val sentinel = HexAPI.instance().getSentinel(chooser)
            val radius = chooser.getAttributeValue(HexAttributes.SENTINEL_RADIUS)
            if (sentinel != null
                && sentinel.extendsRange()
                && chooser.level().dimension() == sentinel.dimension()
                && vec.distanceToSqr(sentinel.position()) <= radius * radius + RANGE_EPSILON
            ) {
                return true
            }
        }
        return execState.bounds.contains(vec)
    }

    private companion object {
        const val RANGE_EPSILON = 1.0e-11
    }
}
