package com.bluup.manifestation.server

import at.petrak.hexcasting.api.casting.ParticleSpray
import at.petrak.hexcasting.api.casting.eval.CastingEnvironment
import at.petrak.hexcasting.api.casting.eval.MishapEnvironment
import at.petrak.hexcasting.api.casting.eval.OperationResult
import at.petrak.hexcasting.api.casting.eval.vm.CastingImage
import at.petrak.hexcasting.api.casting.eval.vm.SpellContinuation
import at.petrak.hexcasting.api.pigment.FrozenPigment
import at.petrak.hexcasting.common.lib.hex.HexEvalSounds
import com.bluup.manifestation.common.menu.MenuPayload
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.item.ItemStack
import net.minecraft.world.phys.Vec3
import java.util.function.Predicate


class MenuReadingEnv(
    world: ServerLevel,
    private val inRange: (Vec3) -> Boolean,
    private val pay: (Long, Boolean) -> Long
) : CastingEnvironment(world) {

    var opened: MenuHexReader.Menu? = null
        private set

    var quoting: Boolean = false

    fun open(payload: MenuPayload, image: CastingImage): OperationResult {
        opened = MenuHexReader.Menu(payload, image.withOverriddenUsedOps(0).serializeToNbt())
        return OperationResult(image, listOf(), SpellContinuation.Done, HexEvalSounds.NORMAL_EXECUTE)
    }

    override fun getCastingEntity(): LivingEntity? = null

    override fun isEnlightened(): Boolean = quoting

    override fun extractMedia(cost: Long, simulate: Boolean): Long = pay(cost, simulate)

    override fun isVecInRange(vec: Vec3): Boolean = inRange(vec)

    override fun extractMediaEnvironment(cost: Long, simulate: Boolean): Long = pay(cost, simulate)

    override fun isVecInRangeEnvironment(vec: Vec3): Boolean = inRange(vec)

    override fun hasEditPermissionsAtEnvironment(pos: BlockPos): Boolean = false

    override fun getCastingHand(): InteractionHand = InteractionHand.MAIN_HAND

    override fun getUsableStacks(mode: StackDiscoveryMode): List<ItemStack> = listOf()

    override fun getPrimaryStacks(): List<HeldItemInfo> = listOf()

    override fun replaceItem(stackOk: Predicate<ItemStack>, replaceWith: ItemStack, hand: InteractionHand?): Boolean =
        false

    override fun getPigment(): FrozenPigment = FrozenPigment.DEFAULT.get()

    override fun setPigment(pigment: FrozenPigment?): FrozenPigment? = null

    override fun produceParticles(particles: ParticleSpray, pigment: FrozenPigment) {}

    override fun printMessage(message: Component) {}

    override fun mishapSprayPos(): Vec3 = Vec3.ZERO

    override fun getMishapEnvironment(): MishapEnvironment = object : MishapEnvironment(world, null) {
        override fun yeetHeldItemsTowards(targetPos: Vec3) {}

        override fun dropHeldItems() {}

        override fun drown() {}

        override fun damage(healthProportion: Float) {}

        override fun removeXp(amount: Int) {}

        override fun blind(ticks: Int) {}
    }
}
