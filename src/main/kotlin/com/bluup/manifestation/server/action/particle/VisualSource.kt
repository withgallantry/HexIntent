package com.bluup.manifestation.server.action

import at.petrak.hexcasting.api.casting.eval.CastingEnvironment
import at.petrak.hexcasting.api.casting.eval.env.CircleCastEnv
import com.bluup.manifestation.server.mishap.MishapRequiresCasterWill
import com.bluup.manifestation.server.splinter.SplinterOwner
import com.bluup.manifestation.server.splinter.SplinterRuntime
import net.minecraft.server.level.ServerLevel
import java.util.UUID

class VisualSource(val id: UUID, val level: ServerLevel) {
    companion object {
        fun resolve(env: CastingEnvironment): VisualSource {
            val owner = SplinterOwner.resolve(env)
            if (owner != null) {
                return VisualSource(owner.id, owner.level)
            }

            if (env is CircleCastEnv) {
                val impetusPos = env.circleState().impetusPos
                val dimensionId = env.world.dimension().location().toString()
                return VisualSource(SplinterRuntime.circleOwnerId(dimensionId, impetusPos), env.world)
            }

            throw MishapRequiresCasterWill()
        }
    }
}
