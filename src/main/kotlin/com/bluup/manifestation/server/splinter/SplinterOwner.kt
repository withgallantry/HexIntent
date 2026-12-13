package com.bluup.manifestation.server.splinter

import at.petrak.hexcasting.api.casting.eval.CastingEnvironment
import net.minecraft.core.BlockPos
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import java.util.UUID

class SplinterOwner(
    val id: UUID,
    val level: ServerLevel,
    val player: ServerPlayer?
) {
    val server: MinecraftServer
        get() = level.server

    val dimensionId: String
        get() = level.dimension().location().toString()

    companion object {
        fun of(player: ServerPlayer): SplinterOwner = SplinterOwner(player.uuid, player.serverLevel(), player)

        fun circle(level: ServerLevel, blockPos: BlockPos): SplinterOwner = SplinterOwner(
            SplinterRuntime.circleOwnerId(level.dimension().location().toString(), blockPos),
            level,
            null
        )

        fun resolve(env: CastingEnvironment): SplinterOwner? {
            if (env is SplinterEnvironment) {
                return env.splinterOwner
            }
            val player = env.castingEntity as? ServerPlayer ?: return null
            return of(player)
        }
    }
}
