package com.bluup.manifestation.server.action

import at.petrak.hexcasting.api.casting.castables.Action
import at.petrak.hexcasting.api.casting.eval.CastingEnvironment
import at.petrak.hexcasting.api.casting.eval.env.PlayerBasedCastEnv
import at.petrak.hexcasting.api.casting.eval.OperationResult
import at.petrak.hexcasting.api.casting.eval.sideeffects.OperatorSideEffect
import at.petrak.hexcasting.api.casting.eval.vm.CastingImage
import at.petrak.hexcasting.api.casting.eval.vm.SpellContinuation
import at.petrak.hexcasting.api.casting.getList
import at.petrak.hexcasting.api.casting.mishaps.MishapInvalidIota
import at.petrak.hexcasting.api.casting.mishaps.MishapNotEnoughArgs
import at.petrak.hexcasting.api.casting.mishaps.MishapNotEnoughMedia
import at.petrak.hexcasting.common.lib.hex.HexEvalSounds
import com.bluup.manifestation.server.ManifestationConfig
import com.bluup.manifestation.server.mishap.MishapRequiresCasterWill
import com.bluup.manifestation.server.splinter.SplinterCastEnv
import com.bluup.manifestation.server.splinter.SplinterOwner
import com.bluup.manifestation.server.splinter.SplinterRuntime
import net.minecraft.server.level.ServerPlayer

object OpSaturnsGambit : Action {
    override fun operate(
        env: CastingEnvironment,
        image: CastingImage,
        continuation: SpellContinuation
    ): OperationResult {
        val stack = image.stack.toMutableList()
        if (stack.isEmpty()) {
            throw MishapNotEnoughArgs(1, 0)
        }

        val payloadIota = stack.removeAt(stack.lastIndex)
        val patternEntries = try {
            listOf(payloadIota).getList(0, 1).toList()
        } catch (_: MishapInvalidIota) {
            throw MishapInvalidIota.ofType(payloadIota, 0, "list of patterns")
        }

        val playerEnv = env as? PlayerBasedCastEnv ?: throw MishapRequiresCasterWill()
        val caster = env.castingEntity as? ServerPlayer ?: throw MishapRequiresCasterWill()
        val owner = SplinterOwner.resolve(env) ?: throw MishapRequiresCasterWill()
        val summonResult = try {
            SplinterRuntime.prepareSummon(
                env,
                owner,
                caster.position(),
                0L,
                patternEntries,
                image
            )
        } catch (e: IllegalStateException) {
            if (e.message == "too_many_splinters") {
                val configured = ManifestationConfig.splinterMaxActivePerOwner()
                val expected = if (configured < 0) {
                    "server-configured active splinter limit"
                } else {
                    "fewer than $configured active splinters"
                }
                throw MishapInvalidIota.ofType(payloadIota, 0, expected)
            }
            throw e
        }
        summonResult.record.ambitRadius = playerEnv.ambitRadius
            .coerceAtLeast(SplinterCastEnv.SPLINTER_AMBIT_RADIUS)
        summonResult.record.allowRenew = false
        summonResult.record.includeCasterRange = true

        if (summonResult.mediaCost > 0L && env.extractMedia(summonResult.mediaCost, true) > 0) {
            throw MishapNotEnoughMedia(summonResult.mediaCost)
        }

        SplinterRuntime.commitSummon(owner.server, summonResult)

        val image2 = image.withUsedOp().copy(stack = stack)
        val sideEffects = if (summonResult.mediaCost > 0L) {
            listOf(OperatorSideEffect.ConsumeMedia(summonResult.mediaCost))
        } else {
            listOf()
        }

        return OperationResult(image2, sideEffects, continuation, HexEvalSounds.NORMAL_EXECUTE)
    }
}