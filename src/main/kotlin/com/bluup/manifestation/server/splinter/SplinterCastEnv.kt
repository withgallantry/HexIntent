package com.bluup.manifestation.server.splinter

import at.petrak.hexcasting.api.HexAPI
import at.petrak.hexcasting.api.casting.ParticleSpray
import at.petrak.hexcasting.api.casting.PatternShapeMatch
import at.petrak.hexcasting.api.casting.circles.BlockEntityAbstractImpetus
import at.petrak.hexcasting.api.casting.eval.CastResult
import at.petrak.hexcasting.api.casting.eval.CastingEnvironment
import at.petrak.hexcasting.api.casting.eval.MishapEnvironment
import at.petrak.hexcasting.api.casting.eval.env.PlayerBasedCastEnv
import at.petrak.hexcasting.api.casting.eval.sideeffects.OperatorSideEffect
import at.petrak.hexcasting.api.casting.mishaps.MishapDisallowedSpell
import at.petrak.hexcasting.api.mod.HexConfig
import at.petrak.hexcasting.api.pigment.FrozenPigment
import at.petrak.hexcasting.xplat.IXplatAbstractions
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.item.ItemStack
import net.minecraft.world.phys.Vec3
import java.util.UUID
import java.util.function.Predicate

interface SplinterEnvironment {
    val splinterOrigin: Vec3
    val sourceSplinterId: UUID
    val splinterOwner: SplinterOwner
}

class SplinterCastEnv(
    caster: ServerPlayer,
    private val hand: InteractionHand,
    override val splinterOrigin: Vec3,
    override val sourceSplinterId: UUID,
    private val ambitRadius: Double = SPLINTER_AMBIT_RADIUS,
    private val includeCasterRange: Boolean = false
) : PlayerBasedCastEnv(caster, hand), SplinterEnvironment {

    override val splinterOwner: SplinterOwner = SplinterOwner.of(caster)

    override fun getMishapEnvironment(): MishapEnvironment = NoopMishapEnvironment(world, caster)

    override fun extractMediaEnvironment(cost: Long, simulate: Boolean): Long {
        if (caster.isCreative) {
            return 0L
        }
        return extractMediaFromInventory(cost, canOvercast(), simulate)
    }

    override fun getCastingHand(): InteractionHand = hand

    override fun getPigment(): FrozenPigment = IXplatAbstractions.INSTANCE.getPigment(caster)

    override fun isVecInRangeEnvironment(vec: Vec3): Boolean {
        if (isInSplinterAmbit(vec, splinterOrigin, ambitRadius)) {
            return true
        }

        return includeCasterRange && super.isVecInRangeEnvironment(vec)
    }

    override fun mishapSprayPos(): Vec3 = splinterOrigin

    companion object {
        const val SPLINTER_AMBIT_RADIUS = 16.0
    }
}

class CircleSplinterCastEnv(
    world: ServerLevel,
    private val hand: InteractionHand,
    override val splinterOrigin: Vec3,
    override val sourceSplinterId: UUID,
    ownerId: UUID,
    private val impetusPos: BlockPos,
    private val ambitRadius: Double = SplinterCastEnv.SPLINTER_AMBIT_RADIUS
) : CastingEnvironment(world), SplinterEnvironment {

    override val splinterOwner: SplinterOwner = SplinterOwner(ownerId, world, null)

    private fun impetus(): BlockEntityAbstractImpetus? =
        world.getBlockEntity(impetusPos) as? BlockEntityAbstractImpetus

    private fun circleActivator(): ServerPlayer? = impetus()?.executionState?.getCaster(world)

    override fun getCastingEntity(): LivingEntity? = null

    override fun getMishapEnvironment(): MishapEnvironment = NoopMishapEnvironment(world, null)

    override fun precheckAction(match: PatternShapeMatch) {
        super.precheckAction(match)

        val key = actionKey(match)
        if (key != null && !HexConfig.server().isActionAllowedInCircles(key)) {
            throw MishapDisallowedSpell("disallowed_circle", key)
        }
    }

    override fun postExecution(result: CastResult) {
        super.postExecution(result)

        val impetus = impetus()
        val center = Vec3.atCenterOf(impetusPos)
        for (sideEffect in result.sideEffects) {
            if (sideEffect !is OperatorSideEffect.DoMishap) {
                continue
            }
            val msg = sideEffect.mishap.errorMessageWithName(this, sideEffect.errorCtx) ?: continue
            impetus?.postMishap(msg)
            for (player in world.players()) {
                if (player.position().distanceToSqr(center) <= MISHAP_MESSAGE_RADIUS_SQ) {
                    player.sendSystemMessage(msg)
                }
            }
        }
    }

    override fun mishapSprayPos(): Vec3 = splinterOrigin

    override fun isEnlightened(): Boolean {
        val activator = circleActivator() ?: return true
        val adv = world.server.advancements.getAdvancement(ENLIGHTENMENT_ADVANCEMENT) ?: return false
        return activator.advancements.getOrStartProgress(adv).isDone
    }

    override fun extractMediaEnvironment(cost: Long, simulate: Boolean): Long {
        val impetus = impetus() ?: return cost
        val mediaAvailable = impetus.media
        if (mediaAvailable < 0) {
            return 0L
        }

        val mediaToTake = kotlin.math.min(cost, mediaAvailable)
        if (!simulate) {
            impetus.setMedia(mediaAvailable - mediaToTake)
        }
        return cost - mediaToTake
    }

    override fun isVecInRangeEnvironment(vec: Vec3): Boolean {
        if (isInSplinterAmbit(vec, splinterOrigin, ambitRadius)) {
            return true
        }

        return impetus()?.executionState?.bounds?.contains(vec) == true
    }

    override fun hasEditPermissionsAtEnvironment(pos: BlockPos): Boolean = true

    override fun getCastingHand(): InteractionHand = hand

    override fun getUsableStacks(mode: CastingEnvironment.StackDiscoveryMode): List<ItemStack> = listOf()

    override fun getPrimaryStacks(): List<CastingEnvironment.HeldItemInfo> = listOf()

    override fun replaceItem(stackOk: Predicate<ItemStack>, replaceWith: ItemStack, hand: InteractionHand?): Boolean =
        false

    override fun getPigment(): FrozenPigment = impetus()?.pigment ?: FrozenPigment.DEFAULT.get()

    override fun setPigment(pigment: FrozenPigment?): FrozenPigment? = impetus()?.setPigment(pigment)

    override fun produceParticles(particles: ParticleSpray, pigment: FrozenPigment) {
        particles.sprayParticles(world, pigment)
    }

    override fun printMessage(message: Component) {
        impetus()?.postPrint(message)
    }

    private companion object {
        const val MISHAP_MESSAGE_RADIUS_SQ = 32.0 * 32.0
        val ENLIGHTENMENT_ADVANCEMENT: ResourceLocation = HexAPI.modLoc("enlightenment")
    }
}

private const val RANGE_EPSILON = 1.0e-11

private fun isInSplinterAmbit(vec: Vec3, origin: Vec3, radius: Double): Boolean =
    vec.distanceToSqr(origin) <= (radius * radius) + RANGE_EPSILON

private class NoopMishapEnvironment(world: ServerLevel, player: ServerPlayer?) : MishapEnvironment(world, player) {
    override fun yeetHeldItemsTowards(targetPos: Vec3) {}

    override fun dropHeldItems() {}

    override fun drown() {}

    override fun damage(healthProportion: Float) {}

    override fun removeXp(amount: Int) {}

    override fun blind(ticks: Int) {}
}
