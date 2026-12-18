package com.bluup.manifestation.server

import at.petrak.hexcasting.api.casting.eval.sideeffects.OperatorSideEffect
import at.petrak.hexcasting.api.casting.eval.vm.CastingImage
import at.petrak.hexcasting.api.casting.eval.vm.CastingVM
import at.petrak.hexcasting.api.casting.eval.vm.FrameEvaluate
import at.petrak.hexcasting.api.casting.eval.vm.SpellContinuation
import at.petrak.hexcasting.api.casting.iota.Iota
import at.petrak.hexcasting.api.casting.iota.IotaType
import at.petrak.hexcasting.api.casting.iota.ListIota
import at.petrak.hexcasting.api.casting.mishaps.Mishap
import at.petrak.hexcasting.api.casting.mishaps.MishapEvalTooMuch
import at.petrak.hexcasting.api.casting.mishaps.MishapInvalidIota
import at.petrak.hexcasting.api.casting.mishaps.MishapStackSize
import at.petrak.hexcasting.api.casting.mishaps.MishapUnenlightened
import at.petrak.hexcasting.api.mod.HexConfig
import com.bluup.manifestation.common.menu.MenuPayload
import com.bluup.manifestation.server.mishap.MishapMenuHexFailed
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.phys.Vec3

object MenuHexReader {

    sealed interface Reading

    class Menu(val payload: MenuPayload, val image: CompoundTag) : Reading

    class NoMenu(val mishap: Mishap, val message: Component?) : Reading

    private var server: MinecraftServer? = null

    private var stepsLeft = 0
    private var stepsTick = -1

    fun register() {
        ServerLifecycleEvents.SERVER_STARTING.register(ServerLifecycleEvents.ServerStarting { started ->
            server = started
            stepsTick = -1
        })
        ServerLifecycleEvents.SERVER_STOPPED.register(ServerLifecycleEvents.ServerStopped { _ ->
            server = null
        })
    }

    fun read(hex: Iota, world: ServerLevel, inRange: (Vec3) -> Boolean, pay: (Long, Boolean) -> Long): Reading {
        val server = server
        if (hex !is ListIota || server == null || !server.isSameThread) {
            return NoMenu(notAMenu(hex), null)
        }
        if (stepsTick != server.tickCount) {
            stepsTick = server.tickCount
            stepsLeft = HexConfig.server().maxOpCount()
        }

        val env = MenuReadingEnv(world, inRange, pay)
        val vm = CastingVM(CastingImage(), env)
        var continuation: SpellContinuation = SpellContinuation.Done.pushFrame(FrameEvaluate(hex.list, false))
        while (continuation is SpellContinuation.NotDone) {
            if (stepsLeft <= 0) {
                return failed(env, MishapEvalTooMuch())
            }
            stepsLeft--

            env.quoting = vm.image.parenCount > 0
            val result = continuation.frame.evaluate(continuation.next, world, vm)
            if (result.sideEffects.any { it is OperatorSideEffect.AttemptSpell }) {
                return noMenu(env, MishapMenuHexFailed(Component.translatable(SPELL_REFUSED)))
            }
            for (effect in result.sideEffects) {
                when (effect) {
                    is OperatorSideEffect.DoMishap -> return failed(env, effect.mishap, effect.errorCtx)
                    is OperatorSideEffect.ConsumeMedia -> env.extractMedia(effect.amount, false)
                    else -> {}
                }
            }
            result.newData?.let { vm.image = it }
            if (IotaType.isTooLargeToSerialize(vm.image.stack)) {
                return failed(env, MishapStackSize())
            }
            env.opened?.let { return it }
            continuation = result.continuation
        }
        return noMenu(env, notAMenu(hex))
    }

    fun notAMenu(iota: Iota): Mishap = MishapInvalidIota.of(iota, 0, "manifestation.menu")

    private fun noMenu(env: MenuReadingEnv, mishap: Mishap): NoMenu =
        NoMenu(mishap, mishap.errorMessageWithName(env, Mishap.Context(null, null)))

    private fun failed(
        env: MenuReadingEnv,
        mishap: Mishap,
        context: Mishap.Context = Mishap.Context(null, null)
    ): NoMenu {
        val reason = if (mishap is MishapUnenlightened) {
            Component.translatable(
                "hexcasting.mishap.manifestation.menu_hex_failed.unenlightened",
                context.name ?: Component.empty()
            )
        } else {
            mishap.errorMessageWithName(env, context)
        }
        return noMenu(env, MishapMenuHexFailed(reason))
    }

    private const val SPELL_REFUSED = "hexcasting.mishap.manifestation.menu_hex_failed.spell"
}
